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
    fun seal(key: ByteArray, b: ByteArray): ByteArray { val n = Vault.random(12); return MARK + n + cipher(Cipher.ENCRYPT_MODE, key, n).doFinal(b) }
    fun open(key: ByteArray, b: ByteArray): ByteArray = cipher(Cipher.DECRYPT_MODE, key, b.copyOfRange(4, 16)).doFinal(b, 16, b.size - 16)
}
