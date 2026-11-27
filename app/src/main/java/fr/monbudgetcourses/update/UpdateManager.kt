package fr.monbudgetcourses.update

import android.content.Context
import fr.monbudgetcourses.BuildConfig
import fr.monbudgetcourses.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: AppRelease, val apk: File) : UpdateState
    data class Failed(val message: String, val release: AppRelease? = null) : UpdateState
}

/** État partagé du bouton « Mettre à jour » (accueil et paramètres). */
class UpdateManager(context: Context, private val settings: SettingsRepository, private val scope: CoroutineScope) {
    val updater = AppUpdater(context, BuildConfig.UPDATE_REPO, BuildConfig.VERSION_NAME)
    val currentVersion: String = BuildConfig.VERSION_NAME

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Vérification manuelle. */
    fun check() {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        scope.launch {
            _state.value = runCatching { updater.latest() }.fold(
                onSuccess = { r -> if (r != null && updater.isNewer(r)) UpdateState.Available(r) else UpdateState.UpToDate },
                onFailure = { UpdateState.Failed(it.message ?: "Vérification impossible") },
            )
            settings.setMarker("update_check", System.currentTimeMillis().toString())
        }
    }

    /** Vérification discrète au plus une fois par jour (si activée) ; n'affiche rien en cas d'échec. */
    fun checkInBackgroundIfDue() {
        scope.launch {
            if (!settings.autoUpdateCheck()) return@launch
            val last = settings.getMarker("update_check")?.toLongOrNull() ?: 0
            if (System.currentTimeMillis() - last < 24 * 3600_000L) return@launch
            if (_state.value != UpdateState.Idle) return@launch
            runCatching { updater.latest() }.getOrNull()?.let { r -> if (updater.isNewer(r)) _state.value = UpdateState.Available(r) }
            settings.setMarker("update_check", System.currentTimeMillis().toString())
        }
    }

    fun download(release: AppRelease) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(release, 0f)
        scope.launch {
            _state.value = runCatching {
                updater.download(release) { p -> _state.value = UpdateState.Downloading(release, p) }
            }.fold(
                onSuccess = { UpdateState.ReadyToInstall(release, it) },
                onFailure = { UpdateState.Failed(it.message ?: "Téléchargement impossible", release) },
            )
        }
    }
}
