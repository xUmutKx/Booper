package app.booper.engine

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted backup files: AES-256-GCM in blocks, the key made from the password with PBKDF2.
 * Layout: magic, salt (16), nonce start (8), then blocks of [length, sealed bytes]; the last block is marked, so a cut-off file is noticed.
 */
object Vault {
    private val MAGIC = "BOOPERB1".toByteArray()
    private const val BLOCK = 1 shl 20
    private const val TAG = 16

    fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
    fun key(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 210_000, 256)).encoded

    fun isVault(i: InputStream): Boolean { val b = ByteArray(MAGIC.size); return readFull(i, b) == b.size && b.contentEquals(MAGIC) }

    private fun readFull(i: InputStream, b: ByteArray): Int { var n = 0; while (n < b.size) { val k = i.read(b, n, b.size - n); if (k < 0) break; n += k }; return n }

    private fun cipher(mode: Int, key: ByteArray, start: ByteArray, block: Int, last: Boolean): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, ByteBuffer.allocate(12).put(start).putInt(block).array()))
        updateAAD(byteArrayOf(if (last) 1 else 0))
    }

    /** What is written to the result ends up sealed in [out]; closing it writes the last block. */
    fun seal(out: OutputStream, key: ByteArray, salt: ByteArray): OutputStream {
        val start = random(8)
        out.write(MAGIC); out.write(salt); out.write(start)
        return object : OutputStream() {
            private val buf = ByteArray(BLOCK); private var n = 0; private var block = 0; private var closed = false
            private fun flushBlock(last: Boolean) {
                val sealed = cipher(Cipher.ENCRYPT_MODE, key, start, block++, last).doFinal(buf, 0, n)
                out.write(ByteBuffer.allocate(4).putInt(sealed.size).array()); out.write(sealed); n = 0
            }
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                var o = off; var left = len
                while (left > 0) {
                    if (n == BLOCK) flushBlock(false)
                    val k = minOf(left, BLOCK - n); System.arraycopy(b, o, buf, n, k); n += k; o += k; left -= k
                }
            }
            override fun close() { if (closed) return; closed = true; flushBlock(true); out.close() }
        }
    }

    /** Opens a sealed file completely into [out]; throws when the password is wrong or the file is damaged. */
    fun open(i: InputStream, password: String, out: OutputStream) {
        if (!isVault(i)) throw IOException("Not an encrypted backup")
        val d = DataInputStream(i)
        val salt = ByteArray(16).also { d.readFully(it) }; val start = ByteArray(8).also { d.readFully(it) }
        val key = key(password, salt)
        var block = 0
        while (true) {
            val len = try { d.readInt() } catch (e: EOFException) { throw IOException("The backup file is incomplete") }
            if (len < TAG || len > BLOCK + TAG) throw IOException("The backup file is damaged")
            val sealed = ByteArray(len).also { try { d.readFully(it) } catch (e: EOFException) { throw IOException("The backup file is incomplete") } }
            fun plain(last: Boolean) = runCatching { cipher(Cipher.DECRYPT_MODE, key, start, block, last).doFinal(sealed) }.getOrNull()
            val mid = plain(false)
            if (mid != null) { out.write(mid); block++; continue }
            val end = plain(true) ?: throw IOException(if (block == 0) "Wrong password" else "The backup file is damaged")
            out.write(end); return
        }
    }
}
