package fr.monbudgetcourses.ui.expense

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.backup.label
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.CategoryChips
import fr.monbudgetcourses.ui.components.ConfirmDialog
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.components.SuggestionChips
import fr.monbudgetcourses.ui.components.displayName
import fr.monbudgetcourses.ui.components.icon
import fr.monbudgetcourses.ui.components.mainCategoryId
import fr.monbudgetcourses.ui.scanner.ReceiptThumbnail
import fr.monbudgetcourses.ui.scanner.ReceiptViewer
import fr.monbudgetcourses.ui.scanner.ScanProcessor
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun ExpenseDetailScreen(
    expenseId: Long,
    onBack: () -> Unit,
    onEditBasic: (Long) -> Unit,
    onEditReceipt: () -> Unit,
    onOpenList: (Long) -> Unit,
) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by remember(expenseId) { c.expenses.observe(expenseId) }.collectAsState(initial = null)
    val categories by c.categories.observeAll().collectAsState(initial = emptyList())
    var confirmDelete by remember { mutableStateOf(false) }
    var showPhoto by remember { mutableStateOf(false) }
    var loadedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(data) { if (data != null) loadedOnce = true else if (loadedOnce) onBack() }

    val e = data
    val catMap = categories.associateBy { it.id }
    Scaffold(
        topBar = {
            BackTopBar("Détail de la dépense", onBack, actions = {
                if (e != null) {
                    IconButton(onClick = {
                        if (e.expense.source == ExpenseSource.RECEIPT) {
                            c.scanSession.draft.value = ScanProcessor(c).fromExisting(e)
                            onEditReceipt()
                        } else onEditBasic(e.expense.id)
                    }) { Icon(Icons.Rounded.Edit, contentDescription = "Modifier") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, contentDescription = "Supprimer") }
                }
            })
        },
    ) { padding ->
        if (e == null) return@Scaffold
        val x = e.expense
        val dt = Periods.toLocalDateTime(x.dateMillis)
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(e.mainCategoryId()?.let { catMap[it] }, size = 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(x.storeName ?: "Magasin non renseigné", style = MaterialTheme.typography.titleLarge)
                            Text(
                                DateFormats.weekday(dt.toLocalDate()) + " ${dt.year}" + if (x.source != ExpenseSource.QUICK || e.receipt?.hasTime == true) " · ${DateFormats.time(dt.toLocalTime())}" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(Money.format(x.amountCents), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(x.source.icon(), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(x.source.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        if (x.categoryId != null) {
                            Text(" · ${catMap[x.categoryId].displayName()}", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (x.discountCents > 0) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalOffer, null, Modifier.size(16.dp), tint = LocalStatusColors.current.ok)
                            Spacer(Modifier.width(6.dp))
                            Text("Réductions obtenues : ${Money.format(x.discountCents)}", style = MaterialTheme.typography.bodyMedium, color = LocalStatusColors.current.ok)
                        }
                    }
                    x.note?.let { Spacer(Modifier.height(8.dp)); Text("« $it »", style = MaterialTheme.typography.bodyMedium) }
                    x.listId?.let { lid ->
                        Spacer(Modifier.height(8.dp))
                        AssistChip(onClick = { onOpenList(lid) }, label = { Text("Voir la liste de courses") })
                    }
                }
            }
            e.receipt?.let { r ->
                item {
                    AppCard {
                        Text("Ticket de caisse", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Row {
                            if (r.imageFile != null) {
                                ReceiptThumbnail(r.imageFile, Modifier.size(width = 84.dp, height = 112.dp).clickable { showPhoto = true })
                                Spacer(Modifier.width(14.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                r.storeAddress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                r.totalHtCents?.let { Line("Total HT", Money.format(it)) }
                                r.totalTtcCents?.let { Line("Total TTC", Money.format(it)) }
                                Line("Payé", Money.format(r.paidCents ?: x.amountCents))
                                if (r.imageFile != null) {
                                    Spacer(Modifier.height(4.dp))
                                    AssistChip(
                                        onClick = {
                                            scope.launch {
                                                val uri = withContext(Dispatchers.IO) {
                                                    val dir = File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                                                    val out = File(dir, "ticket_${x.id}.jpg")
                                                    c.images.file(r.imageFile).copyTo(out, overwrite = true)
                                                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
                                                }
                                                val send = Intent(Intent.ACTION_SEND).apply {
                                                    type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(send, "Partager le ticket"))
                                            }
                                        },
                                        label = { Text("Partager la photo") },
                                        leadingIcon = { Icon(Icons.Rounded.Share, null, Modifier.size(16.dp)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (e.items.isNotEmpty()) {
                item {
                    AppCard(contentPadding = PaddingValues(vertical = 8.dp)) {
                        Text("Produits (${e.items.count { !it.isDiscount }})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
                        e.items.sortedBy { it.position }.forEachIndexed { i, it ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(it.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        if (it.isDiscount) "Remise" else "${Quantity.format(it.quantityMilli)} × ${Money.format(it.unitPriceCents)} · ${catMap[it.categoryId].displayName()}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(Money.format(it.totalCents), style = MaterialTheme.typography.titleSmall, color = if (it.totalCents < 0) LocalStatusColors.current.ok else MaterialTheme.colorScheme.onSurface)
                            }
                            if (i < e.items.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }

    if (showPhoto) e?.receipt?.imageFile?.let { ReceiptViewer(it, onDismiss = { showPhoto = false }) }
    if (confirmDelete && e != null) {
        ConfirmDialog(
            title = "Supprimer cette dépense ?",
            text = "La dépense de ${Money.format(e.expense.amountCents)}" + (if (e.receipt != null) ", le ticket et sa photo" else "") +
                " seront supprimés définitivement. Le budget et les statistiques seront recalculés.",
            confirmLabel = "Supprimer", destructive = true,
            onConfirm = {
                c.appScope.launch { c.expenses.delete(e.expense.id) }
                messenger.show("Dépense supprimée")
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

/** Modification d'une dépense (achat rapide ou liste) : montant, magasin, catégorie, date, commentaire. */
@Composable
fun ExpenseEditScreen(expenseId: Long, onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val categories by c.categories.observeAll().collectAsState(initial = emptyList())
    val stores by c.expenses.observeRecentStores().collectAsState(initial = emptyList())
    var loaded by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var dateEpoch by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var originalMillis by rememberSaveable { mutableStateOf(0L) }
    var note by rememberSaveable { mutableStateOf("") }
    var showDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    LaunchedEffect(expenseId) {
        if (!loaded) {
            c.expenses.get(expenseId)?.expense?.let { x ->
                amount = Money.toInput(x.amountCents); store = x.storeName.orEmpty(); categoryId = x.categoryId
                dateEpoch = Periods.toLocalDate(x.dateMillis).toEpochDay(); originalMillis = x.dateMillis; note = x.note.orEmpty()
            }
            loaded = true
        }
    }

    Scaffold(topBar = { BackTopBar("Modifier la dépense", onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MoneyField(amount, { amount = it; error = false }, "Montant", Modifier.fillMaxWidth(), isError = error, supportingText = if (error) "Montant invalide" else null, large = true)
            OutlinedTextField(
                value = store, onValueChange = { store = it.take(60) }, label = { Text("Magasin") },
                leadingIcon = { Icon(Icons.Rounded.Storefront, null) }, singleLine = true, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            SuggestionChips(stores.filter { !it.equals(store, true) }.take(6), onPick = { store = it })
            Text("Catégorie", style = MaterialTheme.typography.labelLarge)
            CategoryChips(categories, categoryId, { categoryId = it })
            AssistChip(onClick = { showDate = true }, label = { Text(DateFormats.long(LocalDate.ofEpochDay(dateEpoch))) }, leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)) })
            OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Commentaire") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val cents = Money.parse(amount)
                    if (cents == null || cents <= 0) { error = true; return@Button }
                    val date = LocalDate.ofEpochDay(dateEpoch)
                    val millis = if (Periods.toLocalDate(originalMillis) == date) originalMillis else Periods.millisForPickedDate(date)
                    scope.launch {
                        c.expenses.updateBasic(expenseId, cents, store, categoryId, millis, note)
                        messenger.show("Dépense mise à jour")
                        onBack()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
            ) { Text("Enregistrer") }
        }
    }
    if (showDate) AppDatePickerDialog(LocalDate.ofEpochDay(dateEpoch), onDismiss = { showDate = false }, onConfirm = { dateEpoch = it.toEpochDay() })
}
