package fr.monbudgetcourses.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class SyncSettings(
    val repository: String,
    val branch: String,
    val folder: String,
    val encryptedToken: String?,
    val lastSyncAt: Long?,
    val lastMessage: String?,
    val lastOk: Boolean,
) {
    val isConfigured: Boolean get() = repository.isNotBlank() && encryptedToken != null
}

@Serializable
data class AppSettings(
    val monthlyBudgetCents: Long? = null,
    val weeklyBudgetCents: Long? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notifyBudget80: Boolean = true,
    val notifyBudgetExceeded: Boolean = true,
    val notifyListReminder: Boolean = false,
    /** Jour du rappel (1 = lundi … 7 = dimanche). */
    val reminderDay: Int = 6,
    val reminderHour: Int = 10,
    val reminderMinute: Int = 0,
    val notifyWeeklySummary: Boolean = false,
    val notifyMonthlySummary: Boolean = false,
    val onboardingDone: Boolean = false,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val monthly = longPreferencesKey("monthly_budget")
        val weekly = longPreferencesKey("weekly_budget")
        val theme = stringPreferencesKey("theme")
        val n80 = booleanPreferencesKey("notify_80")
        val n100 = booleanPreferencesKey("notify_100")
        val nReminder = booleanPreferencesKey("notify_reminder")
        val reminderDay = intPreferencesKey("reminder_day")
        val reminderHour = intPreferencesKey("reminder_hour")
        val reminderMinute = intPreferencesKey("reminder_minute")
        val nWeekly = booleanPreferencesKey("notify_weekly")
        val nMonthly = booleanPreferencesKey("notify_monthly")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val budgetsUpdated = longPreferencesKey("budgets_updated_at")
        val syncRepo = stringPreferencesKey("sync_repo")
        val syncBranch = stringPreferencesKey("sync_branch")
        val syncFolder = stringPreferencesKey("sync_folder")
        val syncToken = stringPreferencesKey("sync_token_encrypted")
        val syncLastAt = longPreferencesKey("sync_last_at")
        val syncLastMessage = stringPreferencesKey("sync_last_message")
        val syncLastOk = booleanPreferencesKey("sync_last_ok")
        val autoUpdate = booleanPreferencesKey("auto_update_check")
        val syncKeys get() = listOf(syncRepo, syncBranch, syncFolder, syncToken, syncLastAt, syncLastMessage, syncLastOk)
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            monthlyBudgetCents = p[K.monthly],
            weeklyBudgetCents = p[K.weekly],
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            notifyBudget80 = p[K.n80] ?: true,
            notifyBudgetExceeded = p[K.n100] ?: true,
            notifyListReminder = p[K.nReminder] ?: false,
            reminderDay = p[K.reminderDay] ?: 6,
            reminderHour = p[K.reminderHour] ?: 10,
            reminderMinute = p[K.reminderMinute] ?: 0,
            notifyWeeklySummary = p[K.nWeekly] ?: false,
            notifyMonthlySummary = p[K.nMonthly] ?: false,
            onboardingDone = p[K.onboarding] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setMonthlyBudget(cents: Long?) = context.dataStore.edit {
        if (cents == null || cents <= 0) it.remove(K.monthly) else it[K.monthly] = cents
        it[K.budgetsUpdated] = System.currentTimeMillis()
    }
    suspend fun setWeeklyBudget(cents: Long?) = context.dataStore.edit {
        if (cents == null || cents <= 0) it.remove(K.weekly) else it[K.weekly] = cents
        it[K.budgetsUpdated] = System.currentTimeMillis()
    }

    // ----- Budgets synchronisés entre appareils
    suspend fun syncBudgets(): fr.monbudgetcourses.sync.SyncBudgets = context.dataStore.data.first().let {
        fr.monbudgetcourses.sync.SyncBudgets(it[K.monthly], it[K.weekly], it[K.budgetsUpdated] ?: 0)
    }
    suspend fun applySyncBudgets(b: fr.monbudgetcourses.sync.SyncBudgets) = context.dataStore.edit {
        if (b.monthlyCents == null) it.remove(K.monthly) else it[K.monthly] = b.monthlyCents
        if (b.weeklyCents == null) it.remove(K.weekly) else it[K.weekly] = b.weeklyCents
        it[K.budgetsUpdated] = b.updatedAt
    }

    // ----- Configuration de la synchronisation GitHub
    val syncSettings: Flow<SyncSettings> = context.dataStore.data.map { p ->
        SyncSettings(
            repository = p[K.syncRepo].orEmpty(),
            branch = p[K.syncBranch].orEmpty(),
            folder = p[K.syncFolder] ?: "mon-budget-courses",
            encryptedToken = p[K.syncToken],
            lastSyncAt = p[K.syncLastAt],
            lastMessage = p[K.syncLastMessage],
            lastOk = p[K.syncLastOk] ?: true,
        )
    }
    suspend fun saveSyncConfig(repository: String, branch: String, folder: String, encryptedToken: String?) = context.dataStore.edit {
        it[K.syncRepo] = repository.trim()
        it[K.syncBranch] = branch.trim()
        it[K.syncFolder] = folder.trim().trim('/').ifEmpty { "mon-budget-courses" }
        if (encryptedToken != null) it[K.syncToken] = encryptedToken
    }
    suspend fun clearSyncToken() = context.dataStore.edit { it.remove(K.syncToken) }
    suspend fun setSyncResult(ok: Boolean, message: String) = context.dataStore.edit {
        it[K.syncLastOk] = ok
        it[K.syncLastMessage] = message
        if (ok) it[K.syncLastAt] = System.currentTimeMillis()
    }
    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[K.theme] = mode.name }
    suspend fun setNotifyBudget80(v: Boolean) = context.dataStore.edit { it[K.n80] = v }
    suspend fun setNotifyBudgetExceeded(v: Boolean) = context.dataStore.edit { it[K.n100] = v }
    suspend fun setNotifyListReminder(v: Boolean) = context.dataStore.edit { it[K.nReminder] = v }
    suspend fun setReminder(day: Int, hour: Int, minute: Int) = context.dataStore.edit {
        it[K.reminderDay] = day; it[K.reminderHour] = hour; it[K.reminderMinute] = minute
    }
    suspend fun setNotifyWeeklySummary(v: Boolean) = context.dataStore.edit { it[K.nWeekly] = v }
    suspend fun setNotifyMonthlySummary(v: Boolean) = context.dataStore.edit { it[K.nMonthly] = v }
    suspend fun setOnboardingDone() = context.dataStore.edit { it[K.onboarding] = true }

    /** Restaure l'ensemble des réglages (sauvegarde). */
    suspend fun restore(s: AppSettings) = context.dataStore.edit { p ->
        val keep = K.syncKeys.mapNotNull { k -> p[k]?.let { v -> k to v } }
        p.clear()
        keep.forEach { (k, v) -> restoreKey(p, k, v) }
        s.monthlyBudgetCents?.let { p[K.monthly] = it }
        s.weeklyBudgetCents?.let { p[K.weekly] = it }
        p[K.theme] = s.themeMode.name
        p[K.n80] = s.notifyBudget80
        p[K.n100] = s.notifyBudgetExceeded
        p[K.nReminder] = s.notifyListReminder
        p[K.reminderDay] = s.reminderDay
        p[K.reminderHour] = s.reminderHour
        p[K.reminderMinute] = s.reminderMinute
        p[K.nWeekly] = s.notifyWeeklySummary
        p[K.nMonthly] = s.notifyMonthlySummary
        p[K.onboarding] = true
    }

    /** Efface tout sauf l'indicateur de première ouverture. */
    suspend fun reset() = context.dataStore.edit { p -> p.clear(); p[K.onboarding] = true }

    @Suppress("UNCHECKED_CAST")
    private fun restoreKey(p: MutablePreferences, k: Preferences.Key<*>, v: Any) {
        p[k as Preferences.Key<Any>] = v
    }

    suspend fun autoUpdateCheck(): Boolean = context.dataStore.data.first()[K.autoUpdate] ?: true
    val autoUpdateFlow: Flow<Boolean> = context.dataStore.data.map { it[K.autoUpdate] ?: true }
    suspend fun setAutoUpdateCheck(v: Boolean) = context.dataStore.edit { it[K.autoUpdate] = v }

    // ----- Marqueurs internes pour n'envoyer chaque notification qu'une seule fois par période.
    suspend fun getMarker(name: String): String? = context.dataStore.data.first()[stringPreferencesKey("marker_$name")]
    suspend fun setMarker(name: String, value: String) = context.dataStore.edit { it[stringPreferencesKey("marker_$name")] = value }
}
