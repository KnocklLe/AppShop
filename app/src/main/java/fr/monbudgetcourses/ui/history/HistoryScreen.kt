package fr.monbudgetcourses.ui.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.text.TextNormalizer
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.data.db.ExpenseWithItems
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.ui.LocalAppActions
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.ExpenseRow
import fr.monbudgetcourses.ui.components.RootTopBar
import fr.monbudgetcourses.ui.components.displayName
import fr.monbudgetcourses.ui.components.shortLabel
import fr.monbudgetcourses.ui.components.icon
import fr.monbudgetcourses.ui.wallet.WalletContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

enum class HistoryPeriod(val label: String) { DAY("Jour"), WEEK("Semaine"), MONTH("Mois"), ALL("Tout") }
enum class HistoryGroup(val label: String) { DATE("Par date"), STORE("Par magasin"), CATEGORY("Par catégorie") }

data class HistoryFilter(
    val period: HistoryPeriod = HistoryPeriod.MONTH,
    val anchor: LocalDate = LocalDate.now(),
    val group: HistoryGroup = HistoryGroup.DATE,
    val sources: Set<ExpenseSource> = emptySet(),
    val query: String = "",
)

data class HistorySection(val title: String, val totalCents: Long, val categoryId: Long? = null, val items: List<ExpenseWithItems>)

data class HistoryState(
    val loaded: Boolean = false,
    val filter: HistoryFilter = HistoryFilter(),
    val periodLabel: String = "",
    val totalCents: Long = 0,
    val count: Int = 0,
    val sections: List<HistorySection> = emptyList(),
    val categories: Map<Long, CategoryEntity> = emptyMap(),
)

class HistoryViewModel(c: AppContainer) : ViewModel() {
    val filter = MutableStateFlow(HistoryFilter())

    val state: StateFlow<HistoryState> = combine(c.expenses.observeAll(), c.categories.observeAll(), filter) { all, cats, f ->
        val range = rangeOf(f)
        val q = TextNormalizer.key(f.query)
        val amountQuery = Money.parse(f.query)
        val list = all.filter { e ->
            (range == null || e.expense.dateMillis in range) &&
                (f.sources.isEmpty() || e.expense.source in f.sources) &&
                (q.isEmpty() || matches(e, q, amountQuery, cats))
        }
        val catMap = cats.associateBy { it.id }
        val sections = when (f.group) {
            HistoryGroup.DATE -> list.groupBy { Periods.toLocalDate(it.expense.dateMillis) }
                .map { (d, es) -> HistorySection(DateFormats.relativeDay(d), es.sumOf { it.expense.amountCents }, items = es) }
            HistoryGroup.STORE -> list.groupBy { it.expense.storeName?.trim()?.lowercase() }
                .map { (k, es) -> HistorySection(if (k == null) "Magasin non renseigné" else es.first().expense.storeName!!.trim(), es.sumOf { it.expense.amountCents }, items = es) }
                .sortedByDescending { it.totalCents }
            HistoryGroup.CATEGORY -> {
                // Répartition exacte des montants par catégorie (une dépense multi-catégories apparaît dans chacune, avec sa part).
                val shares = HashMap<Long?, Long>()
                val members = HashMap<Long?, MutableList<ExpenseWithItems>>()
                list.forEach { e ->
                    e.toSpendEntry().categoryShares.forEach { (k, v) ->
                        shares[k] = (shares[k] ?: 0) + v
                        members.getOrPut(k) { mutableListOf() }.add(e)
                    }
                }
                shares.map { (k, v) -> HistorySection(catMap[k].displayName(), v, k, members[k].orEmpty()) }.sortedByDescending { it.totalCents }
            }
        }
        HistoryState(
            loaded = true, filter = f, periodLabel = labelOf(f),
            totalCents = list.sumOf { it.expense.amountCents }, count = list.size,
            sections = sections, categories = catMap,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    private fun matches(e: ExpenseWithItems, q: String, amount: Long?, cats: List<CategoryEntity>): Boolean {
        if (amount != null && amount > 0 && kotlin.math.abs(e.expense.amountCents - amount) <= (if (q.contains(' ')) 0 else 99)) return true
        val hay = buildString {
            append(e.expense.storeName.orEmpty()); append(' ')
            append(e.expense.note.orEmpty()); append(' ')
            e.items.forEach { append(it.name); append(' ') }
            e.expense.categoryId?.let { id -> append(cats.firstOrNull { it.id == id }?.name.orEmpty()) }
        }
        return TextNormalizer.key(hay).contains(q)
    }

    private fun rangeOf(f: HistoryFilter): TimeRange? = when (f.period) {
        HistoryPeriod.DAY -> Periods.dayRange(f.anchor)
        HistoryPeriod.WEEK -> Periods.weekRange(f.anchor)
        HistoryPeriod.MONTH -> Periods.monthRange(YearMonth.from(f.anchor))
        HistoryPeriod.ALL -> null
    }

    private fun labelOf(f: HistoryFilter): String = when (f.period) {
        HistoryPeriod.DAY -> DateFormats.relativeDay(f.anchor)
        HistoryPeriod.WEEK -> {
            val s = Periods.startOfWeek(f.anchor)
            "Du ${DateFormats.dayMonth(s)} au ${DateFormats.dayMonth(s.plusDays(6))}"
        }
        HistoryPeriod.MONTH -> DateFormats.monthYear(YearMonth.from(f.anchor))
        HistoryPeriod.ALL -> "Toutes les dépenses"
    }

    fun shift(direction: Int) {
        val f = filter.value
        val a = when (f.period) {
            HistoryPeriod.DAY -> f.anchor.plusDays(direction.toLong())
            HistoryPeriod.WEEK -> f.anchor.plusWeeks(direction.toLong())
            HistoryPeriod.MONTH -> f.anchor.plusMonths(direction.toLong())
            HistoryPeriod.ALL -> f.anchor
        }
        filter.value = f.copy(anchor = if (a.isAfter(LocalDate.now())) LocalDate.now() else a)
    }
}

@Composable
fun HistoryScreen(onOpenExpense: (Long) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val actions = LocalAppActions.current
    Scaffold(
        topBar = { RootTopBar("Historique") },
        floatingActionButton = {
            if (tab == 0) FloatingActionButton(onClick = actions.openQuickAdd) { Icon(Icons.Rounded.Add, contentDescription = "Ajouter une dépense") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SegmentedButton(selected = tab == 0, onClick = { tab = 0 }, shape = SegmentedButtonDefaults.itemShape(0, 2), icon = { Icon(Icons.Rounded.History, null, Modifier.size(18.dp)) }) { Text("Dépenses") }
                SegmentedButton(selected = tab == 1, onClick = { tab = 1 }, shape = SegmentedButtonDefaults.itemShape(1, 2), icon = { Icon(Icons.Rounded.Wallet, null, Modifier.size(18.dp)) }) { Text("Tickets") }
            }
            Spacer(Modifier.height(8.dp))
            if (tab == 0) ExpensesTab(onOpenExpense) else WalletContent(onOpenExpense)
        }
    }
}

@Composable
private fun ExpensesTab(onOpenExpense: (Long) -> Unit) {
    val vm = appViewModel { HistoryViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val f = s.filter
    var searching by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                HistoryPeriod.entries.forEach { p ->
                    FilterChip(selected = f.period == p, onClick = { vm.filter.value = f.copy(period = p, anchor = LocalDate.now()) }, label = { Text(p.label) })
                }
                IconButton(onClick = { searching = !searching; if (!searching) vm.filter.value = f.copy(query = "") }) {
                    Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, contentDescription = "Rechercher")
                }
            }
        }
        if (searching) {
            item {
                OutlinedTextField(
                    value = f.query, onValueChange = { vm.filter.value = f.copy(query = it) },
                    placeholder = { Text("Magasin, produit, montant…") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (f.period != HistoryPeriod.ALL) IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Période précédente") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.periodLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Money.format(s.totalCents), style = MaterialTheme.typography.headlineMedium)
                        Text("${s.count} dépense${if (s.count > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (f.period != HistoryPeriod.ALL) IconButton(onClick = { vm.shift(1) }, enabled = !isCurrent(f)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Période suivante") }
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryGroup.entries.forEach { g ->
                    FilterChip(selected = f.group == g, onClick = { vm.filter.value = f.copy(group = g) }, label = { Text(g.label) })
                }
                Spacer(Modifier.width(8.dp))
                ExpenseSource.entries.forEach { src ->
                    FilterChip(
                        selected = src in f.sources,
                        onClick = { vm.filter.value = f.copy(sources = if (src in f.sources) f.sources - src else f.sources + src) },
                        label = { Text(src.shortLabel()) },
                        leadingIcon = { Icon(src.icon(), null, Modifier.size(16.dp)) },
                    )
                }
            }
        }
        if (s.loaded && s.sections.isEmpty()) {
            item {
                EmptyState(Icons.Rounded.History, "Aucune dépense", if (f.query.isNotBlank()) "Aucun résultat pour « ${f.query} »." else "Aucune dépense enregistrée sur cette période.")
            }
        }
        s.sections.forEach { sec ->
            item(key = "h_${f.group}_${sec.title}_${sec.categoryId}") {
                Row(Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (f.group == HistoryGroup.CATEGORY) { CategoryBadge(s.categories[sec.categoryId], size = 24.dp); Spacer(Modifier.width(8.dp)) }
                    Text(sec.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(Money.format(sec.totalCents), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "s_${f.group}_${sec.title}_${sec.categoryId}") {
                AppCard(contentPadding = PaddingValues(6.dp)) {
                    sec.items.forEach { e -> ExpenseRow(e, s.categories, onClick = { onOpenExpense(e.expense.id) }, showDate = f.group != HistoryGroup.DATE) }
                }
            }
        }
    }
}

private fun isCurrent(f: HistoryFilter): Boolean {
    val now = LocalDate.now()
    return when (f.period) {
        HistoryPeriod.DAY -> f.anchor == now
        HistoryPeriod.WEEK -> Periods.startOfWeek(f.anchor) == Periods.startOfWeek(now)
        HistoryPeriod.MONTH -> YearMonth.from(f.anchor) == YearMonth.from(now)
        HistoryPeriod.ALL -> true
    }
}

