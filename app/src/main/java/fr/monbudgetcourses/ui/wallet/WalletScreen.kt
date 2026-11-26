package fr.monbudgetcourses.ui.wallet

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import fr.monbudgetcourses.core.text.TextNormalizer
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.ReceiptWithExpense
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.scanner.ReceiptThumbnail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

enum class WalletPeriod(val label: String) { ALL("Tous"), MONTH("Ce mois"), LAST_MONTH("Mois dernier"), THREE("3 mois"), YEAR("Cette année") }

data class WalletFilter(val query: String = "", val period: WalletPeriod = WalletPeriod.ALL, val day: LocalDate? = null)

data class WalletState(val loaded: Boolean = false, val receipts: List<ReceiptWithExpense> = emptyList(), val totalCents: Long = 0, val filter: WalletFilter = WalletFilter())

class WalletViewModel(c: AppContainer) : ViewModel() {
    val filter = MutableStateFlow(WalletFilter())
    val state: StateFlow<WalletState> = combine(c.expenses.observeReceipts(), filter) { all, f ->
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val range = when {
            f.day != null -> Periods.dayRange(f.day)
            f.period == WalletPeriod.MONTH -> Periods.monthRange(month)
            f.period == WalletPeriod.LAST_MONTH -> Periods.monthRange(month.minusMonths(1))
            f.period == WalletPeriod.THREE -> Periods.range(month.minusMonths(2).atDay(1), today)
            f.period == WalletPeriod.YEAR -> Periods.yearRange(today.year)
            else -> null
        }
        val q = TextNormalizer.key(f.query)
        val amount = Money.parse(f.query)
        val list = all.filter { r ->
            val e = r.expense ?: return@filter false
            (range == null || e.dateMillis in range) && (q.isEmpty() ||
                (amount != null && amount > 0 && (kotlin.math.abs(e.amountCents - amount) <= 99 || r.receipt.totalTtcCents == amount)) ||
                TextNormalizer.key(listOfNotNull(e.storeName, r.receipt.storeAddress, e.note).joinToString(" ") + " " + r.items.joinToString(" ") { it.name }).contains(q))
        }
        WalletState(true, list, list.sumOf { it.expense?.amountCents ?: 0 }, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WalletState())
}

@Composable
fun WalletScreen(onBack: () -> Unit, onOpenExpense: (Long) -> Unit) {
    Scaffold(topBar = { BackTopBar("Portefeuille de tickets", onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) { WalletContent(onOpenExpense) }
    }
}

/** Liste des tickets enregistrés avec recherche par magasin, produit, date et montant. */
@Composable
fun WalletContent(onOpenExpense: (Long) -> Unit) {
    val vm = appViewModel { WalletViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val f = s.filter
    var pickDay by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = f.query, onValueChange = { vm.filter.value = f.copy(query = it) },
                placeholder = { Text("Rechercher : magasin, produit, montant") }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (f.query.isNotEmpty()) IconButton(onClick = { vm.filter.value = f.copy(query = "") }) { Icon(Icons.Rounded.Close, "Effacer") } },
                shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val day = f.day
                if (day != null) {
                    InputChip(
                        selected = true, onClick = { vm.filter.value = f.copy(day = null) },
                        label = { Text(DateFormats.short(day)) },
                        trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(16.dp)) },
                    )
                } else {
                    FilterChip(selected = false, onClick = { pickDay = true }, label = { Text("Date…") }, leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(16.dp)) })
                }
                WalletPeriod.entries.forEach { p ->
                    FilterChip(selected = f.day == null && f.period == p, onClick = { vm.filter.value = f.copy(period = p, day = null) }, label = { Text(p.label) })
                }
            }
        }
        item {
            Text(
                "${s.receipts.size} ticket${if (s.receipts.size > 1) "s" else ""} · ${Money.format(s.totalCents)}",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (s.loaded && s.receipts.isEmpty()) {
            item {
                EmptyState(
                    Icons.AutoMirrored.Rounded.ReceiptLong, "Aucun ticket",
                    if (f.query.isNotBlank() || f.day != null || f.period != WalletPeriod.ALL) "Aucun ticket ne correspond à ta recherche." else "Les tickets scannés et validés sont conservés ici avec leur photo.",
                )
            }
        }
        items(s.receipts, key = { it.receipt.id }) { r ->
            val e = r.expense ?: return@items
            AppCard(onClick = { onOpenExpense(e.id) }, contentPadding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReceiptThumbnail(r.receipt.imageFile, Modifier.size(width = 58.dp, height = 74.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.storeName ?: "Magasin inconnu", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dt = Periods.toLocalDateTime(e.dateMillis)
                        Text(
                            DateFormats.long(dt.toLocalDate()) + if (r.receipt.hasTime) " · ${DateFormats.time(dt.toLocalTime())}" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val products = r.items.filter { !it.isDiscount }
                        if (products.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                products.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Money.format(e.amountCents), style = MaterialTheme.typography.titleMedium)
                        Text("${r.items.count { !it.isDiscount }} art.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (pickDay) AppDatePickerDialog(LocalDate.now(), onDismiss = { pickDay = false }, onConfirm = { vm.filter.value = f.copy(day = it) })
}
