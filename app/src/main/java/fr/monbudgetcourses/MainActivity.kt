package fr.monbudgetcourses

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import fr.monbudgetcourses.data.settings.ThemeMode
import fr.monbudgetcourses.notifications.Notifier
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.navigation.AppRoot
import fr.monbudgetcourses.ui.onboarding.OnboardingScreen
import fr.monbudgetcourses.ui.theme.MonBudgetTheme
import fr.monbudgetcourses.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val destination = MutableStateFlow<String?>(null)
    @Volatile private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !ready }
        if (savedInstanceState == null) destination.value = intent?.getStringExtra(Notifier.EXTRA_DESTINATION)
        enableEdgeToEdge()
        val container = (application as MonBudgetApp).container

        setContent {
            val settings by container.settings.settings.collectAsState(initial = null)
            val s = settings
            val dark = isAppInDarkTheme(s?.themeMode ?: ThemeMode.SYSTEM)
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            if (s != null) SideEffect { ready = true }
            CompositionLocalProvider(LocalAppContainer provides container) {
                MonBudgetTheme(dark = dark) {
                    when {
                        s == null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                        !s.onboardingDone -> OnboardingScreen()
                        else -> AppRoot(container, destination)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifier.EXTRA_DESTINATION)?.let { destination.value = it }
    }
}
