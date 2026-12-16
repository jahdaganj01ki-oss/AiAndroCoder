package ai.aiandrocoder

import android.app.Application

/**
 * Application entry point. Holds the [AppContainer] with all dependencies;
 * the wiring grows with later milestones.
 */
class AiAndroCoderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
