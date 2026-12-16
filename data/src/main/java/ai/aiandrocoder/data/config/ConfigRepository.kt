package ai.aiandrocoder.data.config

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ai.aiandrocoder.core.CoreInfo
import ai.aiandrocoder.core.config.AppConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.configDataStore by preferencesDataStore(name = "app_config")

/**
 * Persists the versioned [AppConfig] as JSON in DataStore. The stored JSON
 * never contains secrets, only secret-store references, so it stays safe to
 * export and back up.
 */
class ConfigRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val configKey = stringPreferencesKey("app_config_json")

    val config: Flow<AppConfig> = context.configDataStore.data.map { prefs ->
        decode(prefs[configKey])
    }

    suspend fun current(): AppConfig = config.first()

    suspend fun save(config: AppConfig) {
        context.configDataStore.edit { prefs ->
            prefs[configKey] = json.encodeToString(config.copy(schemaVersion = CoreInfo.CONFIG_SCHEMA_VERSION))
        }
    }

    suspend fun update(transform: (AppConfig) -> AppConfig): AppConfig {
        val updated = transform(current())
        save(updated)
        return updated
    }

    internal fun decode(stored: String?): AppConfig {
        if (stored.isNullOrBlank()) return AppConfig()
        val parsed = runCatching { json.decodeFromString<AppConfig>(stored) }.getOrElse { return AppConfig() }
        return migrate(parsed)
    }

    /** Schema migrations land here; v1 is current, so this only re-stamps. */
    internal fun migrate(config: AppConfig): AppConfig =
        if (config.schemaVersion == CoreInfo.CONFIG_SCHEMA_VERSION) config
        else config.copy(schemaVersion = CoreInfo.CONFIG_SCHEMA_VERSION)
}
