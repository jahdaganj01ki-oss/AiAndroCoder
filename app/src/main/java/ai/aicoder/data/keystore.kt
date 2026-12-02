package ai.aicoder.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import ai.aicoder.core.AppLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * API-key storage backed by the Android Keystore. A hardware-supported AES key
 * (when available) encrypts the whole key map; only the ciphertext is written to
 * app-private storage. Keys are never logged and never leave the device.
 */
@OptIn(ExperimentalEncodingApi::class)
class KeyStore(private val context: Context) {

    private val keyAlias = "aicoder_api_keys"
    private val keyFile by lazy { java.io.File(context.filesDir, "keys.enc") }
    private val prefs = context.getSharedPreferences("keystore_meta", Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun loadMap(): MutableMap<String, String> {
        if (!keyFile.exists()) return mutableMapOf()
        return try {
            val raw = keyFile.readText()
            if (raw.isBlank()) return mutableMapOf()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val bytes = Base64.decode(raw)
            val iv = bytes.copyOfRange(0, 12)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
            val text = plain.decodeToString()
            parseMap(text)
        } catch (t: Throwable) {
            AppLog.e("Failed to decrypt key store; treating as empty", t)
            mutableMapOf()
        }
    }

    private fun parseMap(text: String): MutableMap<String, String> {
        // Minimal line-based format: base64(accountId)=base64(apiKey) per line.
        val map = mutableMapOf<String, String>()
        text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val k = Base64.decode(line.substring(0, idx)).decodeToString()
                val v = Base64.decode(line.substring(idx + 1)).decodeToString()
                map[k] = v
            }
        }
        return map
    }

    private fun serializeMap(map: Map<String, String>): String = buildString {
        map.forEach { (k, v) ->
            append(Base64.encode(k.encodeToByteArray()))
            append('=')
            append(Base64.encode(v.encodeToByteArray()))
            append('\n')
        }
    }

    private fun saveMap(map: Map<String, String>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(serializeMap(map).encodeToByteArray())
        val out = iv + cipherText
        keyFile.writeText(Base64.encode(out))
    }

    fun putKey(accountId: String, apiKey: String) {
        val map = loadMap()
        map[accountId] = apiKey
        saveMap(map)
    }

    fun getKey(accountId: String): String? = loadMap()[accountId]

    fun hasKey(accountId: String): Boolean = loadMap().containsKey(accountId)

    fun removeKey(accountId: String) {
        val map = loadMap()
        if (map.remove(accountId) != null) saveMap(map)
    }

    fun accountIds(): Set<String> = loadMap().keys
}