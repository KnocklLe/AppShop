package fr.monbudgetcourses

import android.app.Application
import androidx.work.Configuration
import kotlinx.coroutines.launch

class MonBudgetApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.createChannels()
        container.appScope.launch {
            container.categories.ensureDefaults()
            container.scheduler.apply(container.settings.current())
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()
}
