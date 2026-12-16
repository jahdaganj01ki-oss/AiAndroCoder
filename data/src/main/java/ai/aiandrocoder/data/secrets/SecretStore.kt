package ai.aiandrocoder.data.secrets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.flow.first

/** Stores secrets (API keys, tokens) encrypted; configs only hold references. */
interface SecretStore {
    suspend fun put(ref: String, secret: String)
    suspend fun get(ref: String): String?
    suspend fun remove(ref: String)
    /** Synchronous read from the in-memory cache, for the sync ApiKeyProvider. */
    fun getCached(ref: String): String?
    suspend fun loadCache()
}

private val Context.secretDataStore by preferencesDataStore(name = "secrets")

/**
 * Android Keystore-backed [SecretStore]: the AES key never leaves the
 * Keystore, ciphertexts live in a dedicated DataStore. A memory cache is
 * loaded at startup so synchronous key lookups stay fast.
 */
class KeystoreSecretStore(private val context: Context) : SecretStore {

    private val cache = mutableMapOf<String, String>()

    override suspend fun loadCache() {
        val prefs = context.secretDataStore.data.first()
        prefs.asMap().forEach { (key, value) ->
            val stored = value as? String ?: return@forEach
            runCatching { SecretCipher.decrypt(key(), stored) }
                .onSuccess { cache[key.name] = it }
        }
    }

    override suspend fun put(ref: String, secret: String) {
        cache[ref] = secret
        context.secretDataStore.edit { prefs ->
            prefs[stringPreferencesKey(ref)] = SecretCipher.encrypt(key(), secret)
        }
    }

    override suspend fun get(ref: String): String? {
        cache[ref]?.let { return it }
        val stored = context.secretDataStore.data.first()[stringPreferencesKey(ref)] ?: return null
        return runCatching { SecretCipher.decrypt(key(), stored) }
            .onSuccess { cache[ref] = it }
            .getOrNull()
    }

    override suspend fun remove(ref: String) {
        cache.remove(ref)
        context.secretDataStore.edit { prefs -> prefs.remove(stringPreferencesKey(ref)) }
    }

    override fun getCached(ref: String): String? = cache[ref]

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "aiandrocoder_secrets_key"
    }
}
