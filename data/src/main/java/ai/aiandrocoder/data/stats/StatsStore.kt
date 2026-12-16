package ai.aiandrocoder.data.stats

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ai.aiandrocoder.core.routing.AccountState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.statsDataStore by preferencesDataStore(name = "account_stats")

interface AccountStatsStore {
    val states: Flow<Map<String, AccountState>>
    suspend fun current(): Map<String, AccountState>
    suspend fun save(states: Map<String, AccountState>)
}

/** Persists per-account runtime states (counters, cooldown, circuit breaker). */
class StatsStore(private val context: Context) : AccountStatsStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val statesKey = stringPreferencesKey("account_states_json")

    override val states: Flow<Map<String, AccountState>> = context.statsDataStore.data.map { prefs ->
        decode(prefs[statesKey])
    }

    override suspend fun current(): Map<String, AccountState> = states.first()

    override suspend fun save(states: Map<String, AccountState>) {
        context.statsDataStore.edit { prefs ->
            prefs[statesKey] = json.encodeToString(states)
        }
    }

    internal fun decode(stored: String?): Map<String, AccountState> {
        if (stored.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, AccountState>>(stored) }
            .getOrElse { emptyMap() }
    }
}
