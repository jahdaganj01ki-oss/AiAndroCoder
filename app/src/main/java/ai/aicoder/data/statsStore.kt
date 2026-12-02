package ai.aicoder.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.statsDataStore: DataStore<Preferences> by preferencesDataStore(name = "aicoder_stats")

/** Persistent per-account usage + health record. */
@Serializable
data class AccountStats(
    val requests: Long = 0,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
    val cost: Double = 0.0,
    val disabled: Boolean = false,
    val cooldownUntilMillis: Long = 0,
    val lastUsedMillis: Long = 0,
)

/** Persists [AccountStats] keyed by account id (cost/quota + health/cooldown). */
class StatsStore(context: Context) {

    private val dataStore = context.statsDataStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val key = stringPreferencesKey("stats_json")

    val statsFlow: Flow<Map<String, AccountStats>> = dataStore.data.map { prefs ->
        val raw = prefs[key] ?: return@map "{}"
        try {
            json.decodeFromString<Map<String, AccountStats>>(raw)
        } catch (t: Throwable) {
            emptyMap()
        }
    }

    suspend fun all(): Map<String, AccountStats> = statsFlow.first()

    suspend fun get(accountId: String): AccountStats = all()[accountId] ?: AccountStats()

    suspend fun update(accountId: String, transform: (AccountStats) -> AccountStats) {
        val current = all().toMutableMap()
        current[accountId] = transform(current[accountId] ?: AccountStats())
        save(current)
    }

    suspend fun recordUsage(accountId: String, prompt: Int, completion: Int, cost: Double) {
        update(accountId) {
            it.copy(
                requests = it.requests + 1,
                promptTokens = it.promptTokens + prompt,
                completionTokens = it.completionTokens + completion,
                cost = it.cost + cost,
                lastUsedMillis = System.currentTimeMillis(),
            )
        }
    }

    suspend fun setCooldown(accountId: String, untilMillis: Long) {
        update(accountId) { it.copy(cooldownUntilMillis = untilMillis) }
    }

    suspend fun setDisabled(accountId: String, disabled: Boolean) {
        update(accountId) { it.copy(disabled = disabled) }
    }

    suspend fun clear() {
        save(emptyMap())
    }

    private suspend fun save(map: Map<String, AccountStats>) {
        dataStore.edit { it[key] = json.encodeToString(map) }
    }
}