package fr.monbudgetcourses.ui.budget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.repo.ListSummary
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.budget.BudgetLevel
import fr.monbudgetcourses.domain.budget.BudgetStatus
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BudgetBar
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.RootTopBar
import fr.monbudgetcourses.ui.components.SectionHeader
import fr.monbudgetcourses.ui.components.StatusPill
import fr.monbudgetcourses.ui.home.BudgetInputDialog
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class CategoryBudgetRow(val category: CategoryEntity, val spentCents: Long, val status: BudgetStatus?)

data class BudgetState(
    val monthLabel: String = "",
    val weekLabel: String = "",
    val month: BudgetStatus = BudgetStatus(null, 0),
    val week: BudgetStatus = BudgetStatus(null, 0),
    val dailyAllowance: Long? = null,
    val daysLeft: Int = 0,
    val categories: List<CategoryBudgetRow> = emptyList(),
    val uncategorizedCents: Long = 0,
    val lists: List<ListSummary> = emptyList(),
)

class BudgetViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<BudgetState> = combine(
        c.settings.settings, c.expenses.observeAll(), c.categories.observeAll(), c.lists.observeSummaries(),
    ) { s, all, cats, lists ->
        val today = Periods.today()
        val ym = YearMonth.from(today)
        val monthRange = Periods.monthRange(ym)
        val entries = all.map { it.toSpendEntry() }
        val monthEntries = entries.filter { it.dateMillis in monthRange }
        val monthSpent = monthEntries.sumOf { it.amountCents }
        val weekRange = Periods.weekRange(today)
        val weekSpent = entries.filter { it.dateMillis in weekRange }.sumOf { it.amountCents }
        val shares = HashMap<Long?, Long>()
        monthEntries.forEach { e -> e.categoryShares.forEach { (k, v) -> shares[k] = (shares[k] ?: 0) + v } }
        val monthStatus = BudgetCalculator.status(s.monthlyBudgetCents, monthSpent)
        val ws = Periods.startOfWeek(today)
        BudgetState(
            monthLabel = DateFormats.monthYear(ym),
            weekLabel = "Du ${DateFormats.dayMonth(ws)} au ${DateFormats.dayMonth(ws.plusDays(6))}",
            month = monthStatus,
            week = BudgetCalculator.status(s.weeklyBudgetCents, weekSpent),
            dailyAllowance = monthStatus.remainingCents?.let { BudgetCalculator.dailyAllowance(it, today) },
            daysLeft = (ym.lengthOfMonth() - today.dayOfMonth + 1),
            categories = cats.map { cat ->
                val spent = shares[cat.id] ?: 0
                CategoryBudgetRow(cat, spent, cat.monthlyBudgetCents?.let { BudgetCalculator.status(it, spent) })
            }.sortedWith(compareByDescending<CategoryBudgetRow> { it.status != null }.thenByDescending { it.spentCents }),
            uncategorizedCents = shares[null] ?: 0,
            lists = lists.filter { it.list.budgetCents != null },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetState())

    fun setMonthly(cents: Long?) = viewModelScope.launch { c.settings.setMonthlyBudget(cents); c.alerts.check() }
    fun setWeekly(cents: Long?) = viewModelScope.launch { c.settings.setWeeklyBudget(cents); c.alerts.check() }
    fun setCategoryBudget(id: Long, cents: Long?) = viewModelScope.launch { c.categories.setBudget(id, cents) }
}

@Composable
fun BudgetScreen(onOpenStats: () -> Unit, onOpenList: (Long) -> Unit) {
    val vm = appViewModel { BudgetViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    var editMonthly by remember { mutableStateOf(false) }
    var editWeekly by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf<CategoryEntity?>(null) }

    Scaffold(topBar = {
        RootTopBar("Budget", actions = { IconButton(onClick = onOpenStats) { Icon(Icons.Rounded.Insights, contentDescription = "Statistiques") } })
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BudgetCard(
                    title = "Budget mensuel", subtitle = s.monthLabel, status = s.month, onEdit = { editMonthly = true },
                    extra = s.dailyAllowance?.let { "Soit ${Money.format(it)} par jour pendant ${s.daysLeft} jour${if (s.daysLeft > 1) "s" else ""}" },
                )
            }
            item { BudgetCard(title = "Budget hebdomadaire", subtitle = s.weekLabel, status = s.week, onEdit = { editWeekly = true }) }
            item {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text("Comment lire les couleurs ?", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    val st = LocalStatusColors.current
                    Legend(st.ok, "Vert : budget maîtrisé (moins de 80 %)")
                    Legend(st.warning, "Orange : 80 % du budget utilisé")
                    Legend(st.exceeded, "Rouge : budget dépassé")
                }
            }
            item { SectionHeader("Budgets par catégorie (ce mois)") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                    s.categories.forEach { row ->
                        CategoryBudgetItem(row, onClick = { editCategory = row.category })
                    }
                    if (s.uncategorizedCents > 0) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("Non classé", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(s.uncategorizedCents), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            if (s.lists.isNotEmpty()) {
                item { SectionHeader("Budgets des listes de courses") }
                items(s.lists, key = { it.list.id }) { l ->
                    val st = BudgetCalculator.status(l.list.budgetCents, l.totalCents)
                    AppCard(onClick = { onOpenList(l.list.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(l.list.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${Money.format(l.totalCents)} / ${Money.format(l.list.budgetCents ?: 0)}", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        BudgetBar(st, height = 8.dp)
                    }
                }
            }
        }
    }

    if (editMonthly) BudgetInputDialog("Budget mensuel", s.month.budgetCents, onDismiss = { editMonthly = false }, onConfirm = { vm.setMonthly(it) }, message = "Montant que tu prévois de dépenser en courses chaque mois.")
    if (editWeekly) BudgetInputDialog("Budget hebdomadaire", s.week.budgetCents, onDismiss = { editWeekly = false }, onConfirm = { vm.setWeekly(it) }, message = "Semaine du lundi au dimanche.")
    editCategory?.let { cat ->
        BudgetInputDialog("Budget « ${cat.name} »", cat.monthlyBudgetCents, onDismiss = { editCategory = null }, onConfirm = { vm.setCategoryBudget(cat.id, it) }, message = "Budget mensuel pour cette catégorie (facultatif).")
    }
}

@Composable
private fun Legend(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(
            Modifier.width(18.dp).height(8.dp).background(color, androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BudgetCard(title: String, subtitle: String, status: BudgetStatus, onEdit: () -> Unit, extra: String? = null) {
    val colors = LocalStatusColors.current
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (status.hasBudget) StatusPill(status)
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Modifier $title") }
        }
        Spacer(Modifier.height(12.dp))
        if (status.hasBudget) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if ((status.remainingCents ?: 0) >= 0) "Reste disponible" else "Dépassement", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Money.format(kotlin.math.abs(status.remainingCents ?: 0)), style = MaterialTheme.typography.headlineMedium, color = colors.forLevel(status.level).takeIf { status.level != BudgetLevel.OK } ?: MaterialTheme.colorScheme.onSurface)
                }
                Text("${status.percentUsed} %", style = MaterialTheme.typography.titleLarge, color = colors.forLevel(status.level))
            }
            Spacer(Modifier.height(10.dp))
            BudgetBar(status, height = 12.dp)
            Spacer(Modifier.height(8.dp))
            Text("Dépensé ${Money.format(status.spentCents)} sur ${Money.format(status.budgetCents ?: 0)}", style = MaterialTheme.typography.bodyMedium)
            extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            Text("Dépensé : ${Money.format(status.spentCents)}", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = onEdit) { Text("Définir un budget") }
        }
    }
}

@Composable
private fun CategoryBudgetItem(row: CategoryBudgetRow, onClick: () -> Unit) {
    androidx.compose.material3.Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(row.category, size = 32.dp)
                Spacer(Modifier.width(12.dp))
                Text(row.category.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    if (row.status != null) "${Money.format(row.spentCents)} / ${Money.format(row.status.budgetCents ?: 0)}" else Money.format(row.spentCents),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (row.status != null) {
                Spacer(Modifier.height(8.dp))
                BudgetBar(row.status, height = 6.dp)
            }
        }
    }
}
