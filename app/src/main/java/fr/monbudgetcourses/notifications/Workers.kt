package fr.monbudgetcourses.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.monbudgetcourses.MonBudgetApp
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.settings.AppSettings
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/** Planification économe en batterie (WorkManager) des rappels et bilans. */
class NotificationScheduler(private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)

    fun apply(s: AppSettings) {
        if (s.notifyListReminder) scheduleReminder(s) else wm.cancelUniqueWork(REMINDER)
        if (s.notifyWeeklySummary || s.notifyMonthlySummary) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(SUMMARY_HOUR, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val request = PeriodicWorkRequestBuilder<SummaryWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(SUMMARY, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else wm.cancelUniqueWork(SUMMARY)
    }

    private fun scheduleReminder(s: AppSettings) {
        val now = LocalDateTime.now()
        val time = LocalTime.of(s.reminderHour, s.reminderMinute)
        var next = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(s.reminderDay))).atTime(time)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(Duration.between(now, next).toMinutes().coerceAtLeast(1), TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(REMINDER, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val REMINDER = "list_reminder"
        const val SUMMARY = "summaries"
        const val SUMMARY_HOUR = 19
    }
}

/** Rappel hebdomadaire pour préparer une liste de courses ; se replanifie pour la semaine suivante. */
class ReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as MonBudgetApp).container
        val s = c.settings.current()
        if (s.notifyListReminder) {
            c.notifier.show(
                Notifier.ID_REMINDER, Notifier.CHANNEL_REMINDERS, "Préparer tes courses",
                "Prends une minute pour préparer ta liste de courses et garder ton budget en main.",
                destination = "lists",
            )
            c.scheduler.apply(s)
        }
        return Result.success()
    }
}

/** Bilans : le dimanche pour la semaine écoulée, le 1er du mois pour le mois précédent. */
class SummaryWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as MonBudgetApp).container
        val s = c.settings.current()
        val today = Periods.today()

        if (s.notifyWeeklySummary && today.dayOfWeek == DayOfWeek.SUNDAY) {
            val key = "${today.get(IsoFields.WEEK_BASED_YEAR)}-W${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            if (c.settings.getMarker("weekly_summary") != key) {
                val week = Periods.weekRange(today)
                val spent = c.expenses.sumBetween(week)
                val prev = c.expenses.sumBetween(Periods.weekRange(today.minusWeeks(1)))
                val budgetPart = s.weeklyBudgetCents?.let { " pour un budget de ${Money.format(it)}" } ?: ""
                val trend = when {
                    prev == 0L -> ""
                    spent > prev -> " (${Money.format(spent - prev)} de plus que la semaine précédente)"
                    spent < prev -> " (${Money.format(prev - spent)} de moins que la semaine précédente)"
                    else -> ""
                }
                c.notifier.show(
                    Notifier.ID_WEEKLY, Notifier.CHANNEL_SUMMARIES, "Bilan de la semaine",
                    "Cette semaine, tu as dépensé ${Money.format(spent)}$budgetPart$trend.", destination = "stats",
                )
                c.settings.setMarker("weekly_summary", key)
            }
        }

        if (s.notifyMonthlySummary && today.dayOfMonth == 1) {
            val month = YearMonth.from(today).minusMonths(1)
            if (c.settings.getMarker("monthly_summary") != month.toString()) {
                val spent = c.expenses.sumBetween(Periods.monthRange(month))
                val budgetPart = s.monthlyBudgetCents?.let { b ->
                    if (spent > b) ", soit ${Money.format(spent - b)} au-dessus de ton budget" else ", il te restait ${Money.format(b - spent)} sur ton budget"
                } ?: ""
                c.notifier.show(
                    Notifier.ID_MONTHLY, Notifier.CHANNEL_SUMMARIES, "Bilan de ${DateFormats.monthYear(month).lowercase()}",
                    "Tu as dépensé ${Money.format(spent)} en ${DateFormats.monthName(month).lowercase()}$budgetPart.",
                    destination = "stats",
                )
                c.settings.setMarker("monthly_summary", month.toString())
            }
        }
        return Result.success()
    }
}
