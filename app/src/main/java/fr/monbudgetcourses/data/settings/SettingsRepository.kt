package fr.monbudgetcourses.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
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

    suspend fun setMonthlyBudget(cents: Long?) = context.dataStore.edit { if (cents == null || cents <= 0) it.remove(K.monthly) else it[K.monthly] = cents }
    suspend fun setWeeklyBudget(cents: Long?) = context.dataStore.edit { if (cents == null || cents <= 0) it.remove(K.weekly) else it[K.weekly] = cents }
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
        p.clear()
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

    // ----- Marqueurs internes pour n'envoyer chaque notification qu'une seule fois par période.
    suspend fun getMarker(name: String): String? = context.dataStore.data.first()[stringPreferencesKey("marker_$name")]
    suspend fun setMarker(name: String, value: String) = context.dataStore.edit { it[stringPreferencesKey("marker_$name")] = value }
}
