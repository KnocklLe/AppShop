package fr.monbudgetcourses.notifications

import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.repo.ExpenseRepository
import fr.monbudgetcourses.data.settings.SettingsRepository
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.budget.BudgetLevel
import java.time.YearMonth
import java.time.temporal.IsoFields

/**
 * Vérifie les seuils de budget après chaque modification de dépense et envoie au plus
 * une alerte par niveau (80 % / dépassé) et par période (mois, semaine).
 */
class BudgetAlertChecker(
    private val settings: SettingsRepository,
    private val expenses: () -> ExpenseRepository,
    private val notifier: Notifier,
) {
    suspend fun check() {
        val s = settings.current()
        if (!s.notifyBudget80 && !s.notifyBudgetExceeded) return
        val today = Periods.today()

        val month = YearMonth.from(today)
        s.monthlyBudgetCents?.let { budget ->
            val spent = expenses().sumBetween(Periods.monthRange(month))
            evaluate(
                status = BudgetCalculator.status(budget, spent), periodKey = month.toString(),
                marker = "month", label = "mensuel", id80 = Notifier.ID_MONTH_80, id100 = Notifier.ID_MONTH_100,
                notify80 = s.notifyBudget80, notify100 = s.notifyBudgetExceeded,
            )
        }
        s.weeklyBudgetCents?.let { budget ->
            val spent = expenses().sumBetween(Periods.weekRange(today))
            val weekKey = "${today.get(IsoFields.WEEK_BASED_YEAR)}-W${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            evaluate(
                status = BudgetCalculator.status(budget, spent), periodKey = weekKey,
                marker = "week", label = "hebdomadaire", id80 = Notifier.ID_WEEK_80, id100 = Notifier.ID_WEEK_100,
                notify80 = s.notifyBudget80, notify100 = s.notifyBudgetExceeded,
            )
        }
    }

    private suspend fun evaluate(
        status: fr.monbudgetcourses.domain.budget.BudgetStatus,
        periodKey: String, marker: String, label: String, id80: Int, id100: Int,
        notify80: Boolean, notify100: Boolean,
    ) {
        val budget = status.budgetCents ?: return
        when (status.level) {
            BudgetLevel.EXCEEDED -> if (notify100 && settings.getMarker("${marker}_100") != periodKey) {
                notifier.show(
                    id100, Notifier.CHANNEL_BUDGET, "Budget $label dépassé",
                    "Tu as dépensé ${Money.format(status.spentCents)} pour un budget de ${Money.format(budget)} " +
                        "(+${Money.format(status.overspentCents)}).",
                    destination = "budget",
                )
                settings.setMarker("${marker}_100", periodKey)
                settings.setMarker("${marker}_80", periodKey)
            }
            BudgetLevel.WARNING -> if (notify80 && settings.getMarker("${marker}_80") != periodKey) {
                notifier.show(
                    id80, Notifier.CHANNEL_BUDGET, "${status.percentUsed} % du budget $label utilisés",
                    "Il te reste ${Money.format(status.remainingCents ?: 0)} sur ${Money.format(budget)}.",
                    destination = "budget",
                )
                settings.setMarker("${marker}_80", periodKey)
            }
            else -> Unit
        }
    }
}
