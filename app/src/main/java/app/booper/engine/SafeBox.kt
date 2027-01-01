package app.booper.engine

import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The form of an encrypted file, the same in the Go core: mark, nonce (12), AES-256-GCM of the content. */
object SafeBox {
    private val MARK = "BPS1".toByteArray()
    fun isSealed(b: ByteArray) = b.size >= 4 && (0 until 4).all { b[it] == MARK[it] }
    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); updateAAD(MARK)
    }
    fun seal(key: ByteArray, b: ByteArray): ByteArray {
        val n = Vault.random(12); val c = cipher(Cipher.ENCRYPT_MODE, key, n)
        // made in its place: a large file is not held once more only to put the mark before it
        val out = ByteArray(16 + c.getOutputSize(b.size))
        MARK.copyInto(out); n.copyInto(out, 4)
        val len = 16 + c.doFinal(b, 0, b.size, out, 16)
        return if (len == out.size) out else out.copyOf(len)
    }
    fun open(key: ByteArray, b: ByteArray): ByteArray = cipher(Cipher.DECRYPT_MODE, key, b.copyOfRange(4, 16)).doFinal(b, 16, b.size - 16)
}
