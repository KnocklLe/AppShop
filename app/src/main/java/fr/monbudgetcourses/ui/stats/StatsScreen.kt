package fr.monbudgetcourses.ui.stats

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Euro
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.domain.analytics.MonthTotal
import fr.monbudgetcourses.domain.analytics.PeriodStats
import fr.monbudgetcourses.domain.analytics.StatsCalculator
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.BarChart
import fr.monbudgetcourses.ui.components.BarDatum
import fr.monbudgetcourses.ui.components.CumulativeChart
import fr.monbudgetcourses.ui.components.DonutChart
import fr.monbudgetcourses.ui.components.DonutSlice
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.KpiTile
import fr.monbudgetcourses.ui.components.LegendDot
import fr.monbudgetcourses.ui.components.RankRow
import fr.monbudgetcourses.ui.components.color
import fr.monbudgetcourses.ui.components.displayName
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

enum class StatsPeriod(val label: String) {
    THIS_MONTH("Ce mois"), LAST_MONTH("Mois dernier"), THREE_MONTHS("3 mois"), SIX_MONTHS("6 mois"),
    THIS_YEAR("Cette année"), TWELVE_MONTHS("12 mois"), CUSTOM("Personnalisée")
}

data class StatsState(
    val loaded: Boolean = false,
    val period: StatsPeriod = StatsPeriod.THIS_MONTH,
    val rangeLabel: String = "",
    val stats: PeriodStats = PeriodStats.EMPTY,
    val previousTotal: Long? = null,
    val yearTotal: Long = 0,
    val monthlyBudget: Long? = null,
    val comparison: List<MonthTotal> = emptyList(),
    val categories: Map<Long, CategoryEntity> = emptyMap(),
    val singleMonth: YearMonth? = null,
    val daysElapsed: Int = 0,
)

data class StatsQuery(val period: StatsPeriod = StatsPeriod.THIS_MONTH, val from: LocalDate? = null, val to: LocalDate? = null)

class StatsViewModel(c: AppContainer) : ViewModel() {
    val query = MutableStateFlow(StatsQuery())

    val state: StateFlow<StatsState> = combine(c.expenses.observeAll(), c.categories.observeAll(), c.settings.settings, query) { all, cats, s, q ->
        val today = Periods.today()
        val ym = YearMonth.from(today)
        val (from, to) = when (q.period) {
            StatsPeriod.THIS_MONTH -> ym.atDay(1) to today
            StatsPeriod.LAST_MONTH -> ym.minusMonths(1).atDay(1) to ym.minusMonths(1).atEndOfMonth()
            StatsPeriod.THREE_MONTHS -> ym.minusMonths(2).atDay(1) to today
            StatsPeriod.SIX_MONTHS -> ym.minusMonths(5).atDay(1) to today
            StatsPeriod.THIS_YEAR -> LocalDate.of(today.year, 1, 1) to today
            StatsPeriod.TWELVE_MONTHS -> ym.minusMonths(11).atDay(1) to today
            StatsPeriod.CUSTOM -> (q.from ?: ym.atDay(1)) to (q.to ?: today)
        }
        val single = if (YearMonth.from(from) == YearMonth.from(to) && from.dayOfMonth == 1) YearMonth.from(from) else null
        val entries = all.map { it.toSpendEntry() }
        // Pour un mois unique, la courbe couvre tout le mois (jours à venir à zéro).
        val range: TimeRange = if (single != null) Periods.monthRange(single) else Periods.range(from, to)
        val stats = StatsCalculator.compute(entries, range)
        val prev = when (q.period) {
            StatsPeriod.THIS_MONTH -> StatsCalculator.total(entries, Periods.range(ym.minusMonths(1).atDay(1), ym.minusMonths(1).atDay(minOf(today.dayOfMonth, ym.minusMonths(1).lengthOfMonth()))))
            StatsPeriod.LAST_MONTH -> StatsCalculator.total(entries, Periods.monthRange(ym.minusMonths(2)))
            else -> null
        }
        StatsState(
            loaded = true, period = q.period,
            rangeLabel = if (single != null) DateFormats.monthYear(single) else "Du ${DateFormats.short(from)} au ${DateFormats.short(to)}",
            stats = stats, previousTotal = prev,
            yearTotal = StatsCalculator.total(entries, Periods.yearRange(today.year)),
            monthlyBudget = s.monthlyBudgetCents,
            comparison = StatsCalculator.monthlySeries(entries, StatsCalculator.lastMonths(6, ym)),
            categories = cats.associateBy { it.id },
            singleMonth = single,
            daysElapsed = if (single == ym) today.dayOfMonth else single?.lengthOfMonth() ?: 0,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState())
}

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val vm = appViewModel { StatsViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    var selectedSlice by remember { mutableStateOf<Int?>(null) }
    var pickFrom by remember { mutableStateOf(false) }
    var pickTo by remember { mutableStateOf(false) }
    val status = LocalStatusColors.current
    val st = s.stats

    Scaffold(topBar = { BackTopBar("Statistiques", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatsPeriod.entries.forEach { p ->
                        FilterChip(
                            selected = s.period == p,
                            onClick = { if (p == StatsPeriod.CUSTOM) pickFrom = true else vm.query.value = StatsQuery(p) },
                            label = { Text(p.label) },
                            leadingIcon = if (p == StatsPeriod.CUSTOM) ({ Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp)) }) else null,
                        )
                    }
                }
            }
            item {
                AppCard {
                    Text(s.rangeLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Money.format(st.totalCents), style = MaterialTheme.typography.displaySmall)
                    s.previousTotal?.let { prev ->
                        val diff = st.totalCents - prev
                        if (prev > 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (diff > 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown, null,
                                    tint = if (diff > 0) status.exceeded else status.ok, modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${Money.format(diff, showPlus = true)} par rapport à " + if (s.period == StatsPeriod.THIS_MONTH) "la même période du mois dernier" else "le mois précédent",
                                    style = MaterialTheme.typography.bodySmall, color = if (diff > 0) status.exceeded else status.ok,
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile("Passages en magasin", st.visits.toString(), Icons.Rounded.Storefront, Modifier.weight(1f))
                    KpiTile("Moyenne par passage", Money.format(st.averageCents), Icons.Rounded.ShoppingBag, Modifier.weight(1f), accent = MaterialTheme.colorScheme.tertiary)
                }
            }
            item {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile("Total ${LocalDate.now().year}", Money.format(s.yearTotal), Icons.Rounded.Euro, Modifier.weight(1f), accent = status.warning)
                    KpiTile("Réductions obtenues", Money.format(st.discountCents), Icons.Rounded.LocalOffer, Modifier.weight(1f), accent = status.ok)
                }
            }
            if (s.loaded && st.visits == 0) {
                item { AppCard { EmptyState(Icons.Rounded.ShoppingBag, "Pas de dépense sur cette période", "Choisis une autre période ou ajoute des dépenses.") } }
            }

            // Évolution
            if (st.byMonth.size > 1) {
                item {
                    AppCard {
                        Text("Évolution des dépenses", style = MaterialTheme.typography.titleMedium)
                        Text("Total par mois · touche une barre", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        BarChart(st.byMonth.map { BarDatum(DateFormats.monthShort(it.month), it.totalCents) }, budgetLine = s.monthlyBudget)
                    }
                }
            } else if (s.singleMonth != null && st.byDay.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Évolution sur le mois", style = MaterialTheme.typography.titleMedium)
                        Text("Dépenses cumulées" + if (s.monthlyBudget != null) " · budget en pointillés" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        CumulativeChart(
                            daily = st.byDay.map { it.totalCents }, budget = s.monthlyBudget,
                            lastIndex = (s.daysElapsed - 1).coerceAtLeast(0),
                            labels = { i -> st.byDay.getOrNull(i)?.let { DateFormats.dayMonth(it.date) } ?: "" },
                        )
                    }
                }
            }

            // Catégories
            if (st.byCategory.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Catégories les plus coûteuses", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        val slices = st.byCategory.map { ct -> val cat = ct.categoryId?.let { s.categories[it] }; DonutSlice(ct.totalCents, cat.color(), cat.displayName()) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            DonutChart(slices, selected = selectedSlice, onSelect = { selectedSlice = it }, size = 190.dp) {
                                val sel = selectedSlice?.let { st.byCategory.getOrNull(it) }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        sel?.let { (it.categoryId?.let { id -> s.categories[id] }).displayName() } ?: "Total",
                                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2,
                                        modifier = Modifier.width(110.dp),
                                    )
                                    Text(Money.formatShort(sel?.totalCents ?: st.totalCents), style = MaterialTheme.typography.titleMedium)
                                    sel?.let { Text("${(it.share * 100).toInt()} %", style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        st.byCategory.forEachIndexed { i, ct ->
                            val cat = ct.categoryId?.let { s.categories[it] }
                            LegendDot(cat.color(), cat.displayName(), "${Money.format(ct.totalCents)} · ${(ct.share * 100).toInt()} %", Modifier.padding(vertical = 4.dp), emphasized = selectedSlice == i)
                        }
                    }
                }
            }

            // Magasins
            if (st.byStore.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Magasins où tu dépenses le plus", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        val max = st.byStore.maxOf { it.totalCents }.coerceAtLeast(1)
                        st.byStore.take(8).forEach { store ->
                            RankRow(
                                label = store.name ?: "Magasin non renseigné",
                                value = Money.format(store.totalCents),
                                fraction = store.totalCents.toFloat() / max,
                                color = MaterialTheme.colorScheme.primary,
                                caption = "${store.visits} passage${if (store.visits > 1) "s" else ""} · panier moyen ${Money.format(store.averageCents)}",
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Comparaison entre mois
            item {
                AppCard {
                    Text("Comparaison des 6 derniers mois", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    BarChart(s.comparison.mapIndexed { i, m -> BarDatum(DateFormats.monthShort(m.month), m.totalCents, i == s.comparison.lastIndex) }, budgetLine = s.monthlyBudget, height = 160.dp)
                    Spacer(Modifier.height(8.dp))
                    s.comparison.reversed().forEachIndexed { i, m ->
                        val previous = s.comparison.reversed().getOrNull(i + 1)
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(DateFormats.monthYear(m.month), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (previous != null && previous.totalCents > 0) {
                                val d = m.totalCents - previous.totalCents
                                Text(Money.format(d, showPlus = true), style = MaterialTheme.typography.bodySmall, color = if (d > 0) status.exceeded else status.ok, modifier = Modifier.padding(end = 12.dp))
                            }
                            Text(Money.format(m.totalCents), style = MaterialTheme.typography.titleSmall)
                        }
                        if (i < s.comparison.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
            if (st.bySource.isNotEmpty()) {
                item {
                    AppCard {
                        Text("Origine des dépenses", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        listOf("QUICK" to "Achats rapides", "LIST" to "Listes de courses", "RECEIPT" to "Tickets scannés").forEach { (k, label) ->
                            st.bySource[k]?.let { v ->
                                RankRow(label, Money.format(v), v.toFloat() / st.totalCents.coerceAtLeast(1), MaterialTheme.colorScheme.tertiary, Modifier.padding(vertical = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    var customFrom by remember { mutableStateOf<LocalDate?>(null) }
    if (pickFrom) AppDatePickerDialog(LocalDate.now().withDayOfMonth(1), onDismiss = { pickFrom = false }, onConfirm = { customFrom = it; pickTo = true })
    if (pickTo) AppDatePickerDialog(LocalDate.now(), onDismiss = { pickTo = false }, onConfirm = { to ->
        val from = customFrom ?: to
        vm.query.value = StatsQuery(StatsPeriod.CUSTOM, minOf(from, to), maxOf(from, to))
    })
}

