package ai.aicoder

import android.app.Application

/** Application entry point that owns the [AppContainer]. */
class AiCoderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}