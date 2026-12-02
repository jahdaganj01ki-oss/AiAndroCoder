package ai.aicoder

import android.content.Context
import ai.aicoder.agent.AgentLoop
import ai.aicoder.core.ProviderRegistry
import ai.aicoder.core.Router
import ai.aicoder.data.AppDatabase
import ai.aicoder.data.ConfigStore
import ai.aicoder.data.KeyStore
import ai.aicoder.data.ProjectStore
import ai.aicoder.data.StatsStore
import ai.aicoder.providers.ModelDiscovery

/**
 * Manual dependency container. Holds process-wide singletons so the UI layer can
 * access config, persistence, networking and the agent without a DI framework.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val keyStore by lazy { KeyStore(appContext) }
    val configStore by lazy { ConfigStore(appContext) }
    val statsStore by lazy { StatsStore(appContext) }
    val projectStore by lazy { ProjectStore(appContext) }
    val database by lazy { AppDatabase.build(appContext) }
    val modelDiscovery by lazy { ModelDiscovery() }

    val registry by lazy { ProviderRegistry(keyStore) }
    val router by lazy {
        Router(keyStore, registry, statsStore) { configStoreBlocking }
    }

    // Router reads config lazily; we expose a blocking snapshot refreshed on save.
    @Volatile
    private var cachedConfig: ai.aicoder.core.AppConfig = ai.aicoder.core.AppConfig()
    private val configStoreBlocking: ai.aicoder.core.AppConfig get() = cachedConfig

    suspend fun refreshConfig() {
        cachedConfig = configStore.current()
    }

    val agentLoop by lazy { AgentLoop(router, projectStore) }

    val sessionDao get() = database.sessionDao()
    val messageDao get() = database.messageDao()
    val planStepDao get() = database.planStepDao()
}