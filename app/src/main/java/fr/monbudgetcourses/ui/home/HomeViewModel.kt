package fr.monbudgetcourses.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseWithItems
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.domain.analytics.Insight
import fr.monbudgetcourses.domain.analytics.InsightsEngine
import fr.monbudgetcourses.domain.analytics.InsightsInput
import fr.monbudgetcourses.domain.analytics.MonthTotal
import fr.monbudgetcourses.domain.analytics.StatsCalculator
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.budget.BudgetStatus
import fr.monbudgetcourses.core.money.Money
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.YearMonth

data class HomeUiState(
    val loaded: Boolean = false,
    val greeting: String = "Bonjour",
    val monthLabel: String = "",
    val month: BudgetStatus = BudgetStatus(null, 0),
    val week: BudgetStatus = BudgetStatus(null, 0),
    val visits: Int = 0,
    val averageCents: Long = 0,
    val dailyAllowanceCents: Long? = null,
    val recent: List<ExpenseWithItems> = emptyList(),
    val months: List<MonthTotal> = emptyList(),
    val monthlyBudget: Long? = null,
    val insight: Insight? = null,
    val insightsCount: Int = 0,
    val categories: Map<Long, CategoryEntity> = emptyMap(),
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        c.settings.settings, c.expenses.observeAll(), c.categories.observeAll(),
    ) { s, all, cats ->
        val today = Periods.today()
        val ym = YearMonth.from(today)
        val entries = all.map { it.toSpendEntry() }
        val monthRange = Periods.monthRange(ym)
        val monthEntries = entries.filter { it.dateMillis in monthRange }
        val monthSpent = monthEntries.sumOf { it.amountCents }
        val weekSpent = StatsCalculator.total(entries, Periods.weekRange(today))
        val monthStatus = BudgetCalculator.status(s.monthlyBudgetCents, monthSpent)
        val report = InsightsEngine.analyze(
            InsightsInput(
                entries = entries, today = today, monthlyBudgetCents = s.monthlyBudgetCents, weeklyBudgetCents = s.weeklyBudgetCents,
                categoryNames = cats.associate { it.id to it.name },
                categoryBudgets = cats.mapNotNull { cat -> cat.monthlyBudgetCents?.let { cat.id to it } }.toMap(),
            )
        )
        HomeUiState(
            loaded = true,
            greeting = if (LocalTime.now().hour >= 18) "Bonsoir" else "Bonjour",
            monthLabel = DateFormats.monthYear(ym),
            month = monthStatus,
            week = BudgetCalculator.status(s.weeklyBudgetCents, weekSpent),
            visits = monthEntries.size,
            averageCents = Money.average(monthSpent, monthEntries.size),
            dailyAllowanceCents = monthStatus.remainingCents?.let { BudgetCalculator.dailyAllowance(it, today) },
            recent = all.take(5),
            months = StatsCalculator.monthlySeries(entries, StatsCalculator.lastMonths(6, ym)),
            monthlyBudget = s.monthlyBudgetCents,
            insight = report.insights.firstOrNull(),
            insightsCount = report.insights.size,
            categories = cats.associateBy { it.id },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun createList(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch { onCreated(c.lists.create(name, null)) }
    }

    fun setMonthlyBudget(cents: Long?) {
        viewModelScope.launch { c.settings.setMonthlyBudget(cents); c.alerts.check() }
    }
}
