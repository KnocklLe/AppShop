package fr.monbudgetcourses.sync

import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import fr.monbudgetcourses.data.settings.SettingsRepository
import fr.monbudgetcourses.data.settings.SyncSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Done(val message: String) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/** Point d'entrée du bouton « Synchroniser » : configuration, jeton chiffré, état en cours. */
class SyncManager(
    db: AppDatabase,
    images: ReceiptImageStore,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val onDataChanged: suspend () -> Unit,
) {
    private val engine = SyncEngine(db, images, object : BudgetStore {
        override suspend fun read() = settings.syncBudgets()
        override suspend fun write(budgets: SyncBudgets) = settings.applySyncBudgets(budgets).let { }
    })

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    val settingsFlow = settings.syncSettings

    suspend fun isConfigured(): Boolean = settings.syncSettings.first().isConfigured

    /** Enregistre la configuration ; le jeton n'est remplacé que s'il est saisi. */
    suspend fun saveConfig(repository: String, branch: String, folder: String, token: String?) {
        val encrypted = token?.trim()?.takeIf { it.isNotEmpty() }?.let { TokenCipher.encrypt(it) }
        settings.saveSyncConfig(repository, branch, folder, encrypted)
    }

    suspend fun forgetToken() = settings.clearSyncToken()

    /** Vérifie l'accès au dépôt sans rien modifier. */
    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching { checkConnection() }.recoverCatching { e ->
            throw if (e is SyncException) e else SyncException("Échec : ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    private suspend fun checkConnection(): String {
        val remote = remoteFrom(settings.syncSettings.first())
        remote.checkAccess()
        val existing = remote.readData()
        return if (existing == null) "Connexion réussie : le dépôt est prêt (aucune donnée encore synchronisée)."
        else "Connexion réussie : des données synchronisées sont présentes sur le dépôt."
    }

    /** Lance une synchronisation en arrière-plan (ignorée si une autre est déjà en cours). */
    fun syncNow() {
        if (_status.value == SyncStatus.Running) return
        _status.value = SyncStatus.Running
        scope.launch {
            val result = runCatching { engine.sync(remoteFrom(settings.syncSettings.first())) }
            result.onSuccess { report ->
                settings.setSyncResult(true, report.summary)
                _status.value = SyncStatus.Done("Synchronisation terminée : ${report.summary.replaceFirstChar { it.lowercase() }}")
                if (report.received > 0 || report.deleted > 0) runCatching { onDataChanged() }
            }.onFailure { e ->
                val msg = (e as? SyncException)?.message ?: "Échec de la synchronisation : ${e.message ?: e.javaClass.simpleName}"
                settings.setSyncResult(false, msg)
                _status.value = SyncStatus.Failed(msg)
            }
        }
    }

    fun acknowledge() {
        if (_status.value != SyncStatus.Running) _status.value = SyncStatus.Idle
    }

    private fun remoteFrom(s: SyncSettings): SyncRemote {
        val (owner, repo) = GitHubConfig.parseRepository(s.repository)
            ?: throw SyncException("Indique le dépôt GitHub au format proprietaire/depot.")
        val token = s.encryptedToken?.let { TokenCipher.decrypt(it) }
            ?: throw SyncException("Aucun jeton GitHub enregistré : renseigne-le dans Paramètres › Synchronisation.")
        return GitHubRemote(GitHubConfig(owner = owner, repo = repo, branch = s.branch, folder = s.folder, token = token))
    }
}
