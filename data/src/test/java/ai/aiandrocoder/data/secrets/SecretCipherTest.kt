package ai.aiandrocoder.data.secrets

import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class SecretCipherTest {

    private fun aesKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `encrypt decrypt round trip restores the secret`() {
        val key = aesKey()
        val stored = SecretCipher.encrypt(key, "test-key-123")
        assertEquals("test-key-123", SecretCipher.decrypt(key, stored))
    }

    @Test
    fun `ciphertext does not contain the plaintext`() {
        val stored = SecretCipher.encrypt(aesKey(), "test-key-123")
        assertFalse(stored.contains("test-key-123"))
    }

    @Test
    fun `same plaintext encrypts differently each time`() {
        val key = aesKey()
        val first = SecretCipher.encrypt(key, "test-key-123")
        val second = SecretCipher.encrypt(key, "test-key-123")
        assertFalse(first == second)
        assertEquals("test-key-123", SecretCipher.decrypt(key, second))
    }

    @Test
    fun `decrypt with wrong key fails`() {
        val stored = SecretCipher.encrypt(aesKey(), "test-key-123")
        assertThrows(Exception::class.java) { SecretCipher.decrypt(aesKey(), stored) }
    }
}
