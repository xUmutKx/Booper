package app.booper.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Messages, chat list, sessions and passwords are stored encrypted. The key for them is random and itself locked with a key
 * made inside the phone's secure hardware, which nothing can read out: files copied off the phone are useless without this phone.
 */
object Safe {
    private const val NAME = "booper-store"
    @Volatile private var key: ByteArray? = null
    /** The key could not be opened this time: what is stored must not be written over. */
    val locked: Boolean get() = key == null

    fun init(c: Context) {
        if (key != null) return
        val sp = c.getSharedPreferences("booper", 0)
        val f = File(c.noBackupFilesDir, "store.key")
        for (i in 0 until 4) {
            val k = runCatching { if (f.exists()) unlock(f.readBytes()) else fresh(f) }.onFailure { android.util.Log.w("Booper", "store key", it) }.getOrNull()
            if (k != null) { key = k; runCatching { adopt(c) }; if (sp.getInt("keyLost", 0) != 0) sp.edit().putInt("keyLost", 0).apply(); return }
            Thread.sleep(150L * (i + 1))
        }
        // the secure hardware sometimes fails for a moment; only when it fails at five starts in a row is the key given up
        val n = sp.getInt("keyLost", 0) + 1
        if (n < 5) { sp.edit().putInt("keyLost", n).commit(); return }
        listOf(File(c.filesDir, "store"), File(c.filesDir, "core")).forEach { d ->
            d.listFiles()?.filter { it.isFile && isSealed(it) }?.forEach { it.renameTo(File(d, it.name + ".lost")) }
        }
        f.delete()
        runCatching { key = fresh(f); sp.edit().putInt("keyLost", 0).commit() }
    }

    /** The key for the Go core, which keeps its own files. */
    fun coreKey(): ByteArray? = key

    private fun master(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(NAME, null) as? SecretKey)?.let { return it }
        fun make(strong: Boolean) = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
                .apply { if (strong && android.os.Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }.build())
        }.generateKey()
        // a separate security chip where the phone has one, otherwise the protected part of the processor
        return runCatching { make(true) }.getOrElse { make(false) }
    }

    private fun unlock(b: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12)
    }

    private fun fresh(f: File): ByteArray {
        val k = Vault.random(32)
        val b = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, master()); iv + doFinal(k) }
        val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeBytes(b)
        // only used once it is known that it can be opened again
        check(unlock(tmp.readBytes()).contentEquals(k) && tmp.renameTo(f))
        return k
    }

    fun isSealed(f: File) = runCatching { f.inputStream().use { i -> val b = ByteArray(4); i.read(b) == 4 && SafeBox.isSealed(b) } }.getOrDefault(false)

    fun seal(b: ByteArray): ByteArray = SafeBox.seal(key ?: error("locked"), b)
    /** Content of a stored file; files from before the encryption come back as they are. */
    fun open(b: ByteArray): ByteArray = if (SafeBox.isSealed(b)) SafeBox.open(key ?: error("locked"), b) else b

    fun write(f: File, text: String) = write(f, text.toByteArray())
    fun write(f: File, b: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(seal(b)); check(tmp.renameTo(f))
    }
    fun read(f: File): String = String(open(f.readBytes()))

    // ---- single settings (passwords, drafts)
    private const val MARK = "enc1:"
    private val inText = Regex("enc1:[A-Za-z0-9+/=]+")
    fun lock(s: String): String = if (s.isEmpty() || locked) s else MARK + Base64.encodeToString(seal(s.toByteArray()), Base64.NO_WRAP)
    fun unlock(s: String): String = if (!s.startsWith(MARK)) s else runCatching { String(open(Base64.decode(s.substring(MARK.length), Base64.NO_WRAP))) }.getOrDefault("")

    /** Passwords, drafts and reaction texts from before the encryption (or from a backup) are locked now. */
    private fun adopt(c: Context) {
        val sp = c.getSharedPreferences("booper", 0); val e = sp.edit(); var any = false
        for (k in listOf("mailPass", "redditSecret", "redditPass", "redditRefresh", "abKey")) {
            val v = sp.getString(k, "").orEmpty()
            if (v.isNotEmpty() && !v.startsWith(MARK)) { e.putString(k, lock(v)); any = true }
        }
        if (any) e.apply()
        for ((name, parts) in listOf("drafts" to 2, "reactions" to 3)) {
            val p = c.getSharedPreferences(name, 0); val x = p.edit(); var some = false
            p.all.forEach { (k, v) ->
                val l = (v as? String)?.split('\u0001', limit = parts)?.takeIf { it.size == parts && !it.last().startsWith(MARK) } ?: return@forEach
                x.putString(k, (l.dropLast(1) + lock(l.last())).joinToString("\u0001")); some = true
            }
            if (some) x.apply()
        }
    }

    /** For a backup: the file as another phone can read it, whose key is a different one. */
    fun portable(f: File): ByteArray? {
        if (f.name.endsWith(".xml") && f.parentFile?.name == "shared_prefs") {
            val t = f.readText()
            return if (MARK !in t) null else inText.replace(t) { m ->
                unlock(m.value).filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
            }.toByteArray()
        }
        return if (isSealed(f)) open(f.readBytes()) else null
    }
}
