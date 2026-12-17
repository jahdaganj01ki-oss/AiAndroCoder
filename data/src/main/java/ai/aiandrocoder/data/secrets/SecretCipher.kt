package ai.aiandrocoder.data.secrets

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM encryption for API keys and tokens. Pure javax.crypto code so it
 * can be unit-tested on the JVM; the Android Keystore only supplies the key.
 * Stored format: Base64(12-byte IV || ciphertext+tag).
 */
object SecretCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH_BITS = 128

    fun encrypt(key: SecretKey, plaintext: String): String {
        // AndroidKeyStore GCM keys require randomized encryption: the cipher
        // must generate the IV itself; a caller-provided IV throws
        // InvalidAlgorithmParameterException on device (JVM keys allow it,
        // which is why unit tests alone cannot catch this).
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + ciphertext)
    }

    fun decrypt(key: SecretKey, stored: String): String {
        val bytes = Base64.getDecoder().decode(stored)
        require(bytes.size > IV_LENGTH) { "Stored secret is too short" }
        val iv = bytes.copyOfRange(0, IV_LENGTH)
        val ciphertext = bytes.copyOfRange(IV_LENGTH, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}
