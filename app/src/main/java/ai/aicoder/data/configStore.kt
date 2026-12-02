package ai.aicoder.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ai.aicoder.core.AgentConfig
import ai.aicoder.core.AppConfig
import ai.aicoder.core.AppLog
import ai.aicoder.core.RoutingConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

private val Context.configDataStore: DataStore<Preferences> by preferencesDataStore(name = "aicoder_config")

/**
 * Persists the [AppConfig] as a private JSON document in DataStore. Applies
 * schema migrations on load. New fields fall back to their defaults via
 * lenient decoding.
 */
class ConfigStore(context: Context) {

    private val dataStore = context.configDataStore
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val key = stringPreferencesKey("config_json")

    val configFlow: Flow<AppConfig> = dataStore.data.map { prefs ->
        val raw = prefs[key]
        if (raw.isNullOrBlank()) AppConfig() else decodeAndMigrate(raw)
    }

    suspend fun current(): AppConfig = configFlow.first()

    suspend fun save(config: AppConfig) {
        dataStore.edit { it[key] = json.encodeToString(AppConfig.serializer(), config) }
    }

    suspend fun update(transform: (AppConfig) -> AppConfig) {
        save(transform(current()))
    }

    private fun decodeAndMigrate(raw: String): AppConfig {
        return try {
            val element = json.parseToJsonElement(raw)
            val fromVersion = (element as? JsonObject)
                ?.get("schemaVersion")
                ?.jsonPrimitive?.content?.toIntOrNull()
                ?: AppConfig.CURRENT_SCHEMA_VERSION
            val migrated = ConfigMigration.migrate(element, fromVersion)
            json.decodeFromJsonElement(AppConfig.serializer(), migrated)
        } catch (t: Throwable) {
            AppLog.e("Config decode failed; using defaults", t)
            AppConfig()
        }
    }
}

/** Version-to-version migration of the raw config JSON tree. */
object ConfigMigration {

    /** Returns a JsonObject upgraded to the current schema version. */
    fun migrate(element: kotlinx.serialization.json.JsonElement, fromVersion: Int): kotlinx.serialization.json.JsonElement {
        var current = element
        var version = fromVersion
        while (version < AppConfig.CURRENT_SCHEMA_VERSION) {
            current = when (version) {
                // v0 -> v1: introduce agent defaults / routing defaults (missing -> defaults).
                0 -> current
                else -> current
            }
            version++
        }
        return current
    }
}