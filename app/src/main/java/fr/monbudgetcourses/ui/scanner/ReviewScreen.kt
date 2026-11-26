package fr.monbudgetcourses.ui.scanner

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.domain.receipt.DraftItem
import fr.monbudgetcourses.domain.receipt.DuplicateKind
import fr.monbudgetcourses.domain.receipt.ReceiptField
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.AppTimePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.CategoryChips
import fr.monbudgetcourses.ui.components.InfoBanner
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.components.QuantityStepper
import fr.monbudgetcourses.ui.components.SectionHeader
import fr.monbudgetcourses.ui.components.SuggestionChips
import fr.monbudgetcourses.ui.components.sanitizeMoneyInput
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Vérification du ticket avant validation : chaque information est modifiable. */
@Composable
fun ReviewScreen(onClose: () -> Unit, onRetake: () -> Unit, onSaved: (Long) -> Unit, onOpenExpense: (Long) -> Unit) {
    val vm = appViewModel { ReviewViewModel(it) }
    if (!vm.hasDraft) { androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }; return }
    val u by vm.ui.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val stores by vm.stores.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val status = LocalStatusColors.current
    val d = u.draft
    val editMode = d.expenseId != null

    var editingItem by remember { mutableStateOf<DraftItem?>(null) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var showPhoto by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var manualMode by remember { mutableStateOf(false) }

    fun leave() { vm.discard(); onClose() }
    BackHandler { confirmLeave = true }

    val saved: (Long) -> Unit = { id ->
        messenger.show(if (editMode) "Ticket mis à jour" else "Ticket enregistré : ${Money.format(d.amountCents)}")
        if (editMode) onClose() else onSaved(id)
    }

    Scaffold(
        topBar = { BackTopBar(if (editMode) "Modifier le ticket" else "Vérifier le ticket", onBack = { confirmLeave = true }) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(16.dp)) {
                    u.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Montant de la dépense", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(d.amountCents), style = MaterialTheme.typography.titleLarge)
                        }
                        Button(
                            onClick = { vm.validate(onSaved = saved) }, enabled = !u.saving,
                            modifier = Modifier.height(52.dp), shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (editMode) "Enregistrer" else "Valider le ticket")
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (d.ocrFailed && manualMode) {
                item {
                    AppCard {
                        Text("Montant du ticket", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        MoneyField(u.totalText, vm::setTotal, "Total payé", Modifier.fillMaxWidth(), autoFocus = true, large = true)
                        Text(
                            "Complète le magasin et la date ci-dessous si besoin, puis valide. La photo est conservée dans le portefeuille.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (d.ocrFailed && !manualMode) {
                item {
                    AppCard(color = status.warningContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = status.warning)
                            Spacer(Modifier.width(10.dp))
                            Text("Ticket illisible", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "La reconnaissance n'a pas permis de trouver le montant. Reprends une photo (plus nette, mieux éclairée) " +
                                "ou saisis le montant toi-même : la photo sera conservée.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { vm.discard(); onRetake() }) {
                                Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Nouvelle photo")
                            }
                            Button(onClick = { manualMode = true }) { Text("Saisir le montant") }
                        }
                    }
                }
            }
            if (d.imageFile != null) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ReceiptThumbnail(d.imageFile, Modifier.size(width = 72.dp, height = 96.dp).clickable { showPhoto = true })
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Photo du ticket", style = MaterialTheme.typography.titleSmall)
                            Text("Touchez pour agrandir et comparer avec les informations reconnues.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            val uncertainCount = d.uncertain.size + d.items.count { it.uncertain }
            if (uncertainCount > 0 && !d.ocrFailed) {
                item {
                    InfoBanner(
                        "Les éléments signalés en orange sont incertains : vérifie-les avant de valider.",
                        Icons.Rounded.Warning, status.warning, status.warningContainer,
                    )
                }
            }
            d.warnings.filter { !d.ocrFailed }.forEach { w ->
                item { Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            // Magasin, adresse, date, heure
            item {
                AppCard {
                    ReviewField(
                        value = d.storeName, onChange = vm::setStore, label = "Magasin", uncertain = ReceiptField.STORE in d.uncertain,
                        icon = { Icon(Icons.Rounded.Storefront, null) }, capitalization = KeyboardCapitalization.Words,
                    )
                    SuggestionChips(stores.filter { !it.equals(d.storeName, true) }.take(5), onPick = vm::setStore, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(8.dp))
                    ReviewField(
                        value = d.storeAddress, onChange = vm::setAddress, label = "Adresse (si disponible)", uncertain = false,
                        icon = { Icon(Icons.Rounded.Place, null) }, capitalization = KeyboardCapitalization.Words,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val dateUncertain = ReceiptField.DATE in d.uncertain
                        AssistChip(
                            onClick = { showDate = true },
                            label = { Text(DateFormats.long(d.date)) },
                            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = if (dateUncertain) status.warning else MaterialTheme.colorScheme.primary) },
                            border = if (dateUncertain) BorderStroke(1.5.dp, status.warning) else null,
                        )
                        AssistChip(
                            onClick = { showTime = true },
                            label = { Text(d.time?.let { DateFormats.time(it) } ?: "Heure") },
                            leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp)) },
                        )
                    }
                    if (ReceiptField.DATE in d.uncertain) Text("Date non lue sur le ticket : vérifie-la.", style = MaterialTheme.typography.bodySmall, color = status.warning)
                }
            }

            // Articles
            item {
                SectionHeader(
                    "Articles (${d.items.count { !it.isDiscount }})",
                    actionLabel = if (d.items.any { it.uncertain }) "Tout est correct" else null,
                    onAction = { vm.markItemsVerified() },
                )
            }
            if (d.items.isEmpty()) {
                item {
                    Text(
                        "Aucun article. Tu peux en ajouter ou simplement enregistrer le total du ticket.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                        d.items.forEach { item ->
                            DraftItemRow(item, categories.firstOrNull { it.id == item.categoryId }, onClick = { editingItem = item })
                        }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { editingItem = DraftItem(nextUid(), "", null, 1000, 0, 0) },
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Ajouter un produit")
                }
            }

            // Totaux
            item {
                AppCard {
                    Text("Totaux", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    SummaryLine("Somme des articles", Money.format(d.itemsSumCents))
                    if (d.discountCents > 0) SummaryLine("Dont remises et promotions", "-" + Money.format(d.discountCents), color = status.ok)
                    Spacer(Modifier.height(10.dp))
                    MoneyField(
                        u.totalText, vm::setTotal, "Total TTC", Modifier.fillMaxWidth(),
                        isError = ReceiptField.TOTAL in d.uncertain && !manualMode,
                        supportingText = if (ReceiptField.TOTAL in d.uncertain) "À vérifier" else null,
                        autoFocus = manualMode,
                    )
                    d.mismatchCents?.let { diff ->
                        InfoBanner(
                            "Écart de ${Money.format(kotlin.math.abs(diff))} entre les articles et le total.",
                            Icons.Rounded.Warning, status.warning, status.warningContainer,
                            modifier = Modifier.padding(vertical = 6.dp),
                            action = { TextButton(onClick = vm::useItemsSumAsTotal) { Text("Corriger") } },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    MoneyField(
                        u.paidText, vm::setPaid, "Montant réellement payé", Modifier.fillMaxWidth(),
                        isError = ReceiptField.PAID in d.uncertain,
                        supportingText = "Laisser vide si égal au total (bons d'achat, cagnotte… à déduire ici)",
                    )
                    Spacer(Modifier.height(6.dp))
                    MoneyField(u.htText, vm::setHt, "Total HT (facultatif)", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = d.note, onValueChange = vm::setNote, label = { Text("Commentaire") },
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    )
                }
            }
            if (d.rawText.isNotBlank()) {
                item {
                    TextButton(onClick = { showRaw = !showRaw }) {
                        Icon(if (showRaw) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Texte reconnu par l'OCR")
                    }
                    AnimatedVisibility(showRaw) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(d.rawText, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { item ->
        DraftItemSheet(
            item = item, categories = categories, isNew = d.items.none { it.uid == item.uid },
            suggestCategory = vm::categoryFor,
            onDismiss = { editingItem = null },
            onSave = { vm.upsertItem(it) },
            onDelete = { vm.removeItem(item.uid) },
        )
    }
    if (showDate) AppDatePickerDialog(d.date, onDismiss = { showDate = false }, onConfirm = vm::setDate)
    if (showTime) AppTimePickerDialog(d.time ?: LocalTime.now().withSecond(0), onDismiss = { showTime = false }, onConfirm = { vm.setTime(it) })
    if (showPhoto && d.imageFile != null) ReceiptViewer(d.imageFile, onDismiss = { showPhoto = false })
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(if (editMode) "Abandonner les modifications ?" else "Abandonner ce ticket ?") },
            text = { Text(if (editMode) "Les modifications ne seront pas enregistrées." else "Le ticket ne sera pas enregistré et la photo sera supprimée.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; leave() }) { Text("Abandonner", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Continuer") } },
        )
    }
    u.duplicate?.let { m ->
        val same = m.kind == DuplicateKind.SAME_RECEIPT
        AlertDialog(
            onDismissRequest = vm::dismissDuplicate,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = status.warning) },
            title = { Text(if (same) "Ticket déjà enregistré ?" else "Achat déjà saisi ?") },
            text = {
                Text(
                    if (same) "Un ticket identique existe déjà : ${m.existing.label} le ${DateFormats.short(m.existing.date)}. L'enregistrer à nouveau compterait cette dépense deux fois."
                    else "Une dépense de ${Money.format(m.existing.amountCents)} existe déjà le ${DateFormats.short(m.existing.date)} (${m.existing.label}). " +
                        "Rattacher ce ticket à cette dépense évite de la compter deux fois."
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (same) {
                        TextButton(onClick = { vm.dismissDuplicate(); vm.discard(); onOpenExpense(m.existing.expenseId) }) { Text("Voir le ticket existant") }
                    } else {
                        TextButton(onClick = { vm.dismissDuplicate(); vm.validate(attachTo = m.existing.expenseId, onSaved = saved) }) { Text("Rattacher le ticket") }
                    }
                    TextButton(onClick = { vm.dismissDuplicate(); vm.validate(force = true, onSaved = saved) }) {
                        Text(if (same) "Enregistrer quand même" else "Créer une nouvelle dépense")
                    }
                    TextButton(onClick = vm::dismissDuplicate) { Text("Annuler") }
                }
            },
        )
    }
}

@Composable
private fun ReviewField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    uncertain: Boolean,
    icon: @Composable () -> Unit,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
) {
    val warning = LocalStatusColors.current.warning
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, leadingIcon = icon,
        singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
        supportingText = if (uncertain) ({ Text("À vérifier", color = warning) }) else null,
        colors = if (uncertain) OutlinedTextFieldDefaults.colors(unfocusedBorderColor = warning, focusedBorderColor = warning) else OutlinedTextFieldDefaults.colors(),
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Next),
    )
}

@Composable
private fun SummaryLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = color)
    }
}

@Composable
private fun DraftItemRow(item: DraftItem, category: CategoryEntity?, onClick: () -> Unit) {
    val status = LocalStatusColors.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.isDiscount) {
            Surface(shape = MaterialTheme.shapes.small, color = status.okContainer, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = status.ok, modifier = Modifier.padding(7.dp))
            }
        } else CategoryBadge(category, size = 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name.ifBlank { "Sans nom" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when {
                item.isDiscount -> "Remise"
                item.quantityMilli != 1000L -> "${Quantity.format(item.quantityMilli)} × ${Money.format(item.unitPriceCents)}"
                else -> category?.name ?: "Non classé"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.uncertain) {
                    Icon(Icons.Rounded.Warning, contentDescription = "À vérifier", tint = status.warning, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("À vérifier · ", style = MaterialTheme.typography.bodySmall, color = status.warning)
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(Money.format(item.totalCents), style = MaterialTheme.typography.titleSmall, color = if (item.totalCents < 0) status.ok else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DraftItemSheet(
    item: DraftItem,
    categories: List<CategoryEntity>,
    isNew: Boolean,
    suggestCategory: suspend (String) -> Long?,
    onDismiss: () -> Unit,
    onSave: (DraftItem) -> Unit,
    onDelete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(item.name) }
    var categoryId by remember { mutableStateOf(item.categoryId) }
    var qty by remember { mutableStateOf(Quantity.format(item.quantityMilli)) }
    var unit by remember { mutableStateOf(if (item.unitPriceCents != 0L) Money.toInput(kotlin.math.abs(item.unitPriceCents)) else "") }
    var total by remember { mutableStateOf(if (item.totalCents != 0L) Money.toInput(kotlin.math.abs(item.totalCents)) else "") }
    var discount by remember { mutableStateOf(item.isDiscount) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (isNew) "Ajouter un produit" else "Corriger le produit", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(60) }, label = { Text("Nom du produit") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Remise / réduction", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = discount, onCheckedChange = { discount = it })
            }
            if (!discount) {
                Text("Catégorie", style = MaterialTheme.typography.labelLarge)
                CategoryChips(categories, categoryId, { categoryId = it })
                QuantityStepper(qty, { q ->
                    qty = q
                    val qm = Quantity.parse(q); val up = Money.parse(unit)
                    if (qm != null && up != null) total = Money.toInput(Money.lineTotal(up, qm))
                })
                MoneyField(unit, { v ->
                    unit = v
                    val qm = Quantity.parse(qty); val up = Money.parse(v)
                    if (qm != null && up != null) total = Money.toInput(Money.lineTotal(up, qm))
                }, "Prix unitaire", Modifier.fillMaxWidth())
            }
            MoneyField(total, { total = sanitizeMoneyInput(it) }, if (discount) "Montant de la remise" else "Prix total", Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isNew) {
                    OutlinedButton(onClick = { onDelete(); onDismiss() }, modifier = Modifier.height(50.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Supprimer")
                    }
                }
                Button(
                    onClick = {
                        val t = Money.parse(total) ?: return@Button
                        scope.launch {
                            val qm = if (discount) 1000 else Quantity.parse(qty) ?: 1000
                            val up = if (discount) -t else Money.parse(unit) ?: Money.unitFromTotal(t, qm)
                            val cat = if (discount) null else categoryId ?: if (name.isNotBlank()) suggestCategory(name) else null
                            onSave(item.copy(name = name.trim().ifEmpty { if (discount) "Remise" else "Produit" }, categoryId = cat, quantityMilli = qm, unitPriceCents = up, totalCents = if (discount) -t else t, isDiscount = discount))
                            onDismiss()
                        }
                    },
                    enabled = Money.parse(total) != null,
                    modifier = Modifier.weight(1f).height(50.dp), shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Rounded.DoneAll, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Valider")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
