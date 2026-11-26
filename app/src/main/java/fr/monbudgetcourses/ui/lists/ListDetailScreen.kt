package fr.monbudgetcourses.ui.lists

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Euro
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.ShoppingCartCheckout
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.data.repo.totalCents
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.BudgetBar
import fr.monbudgetcourses.ui.components.CategoryBadge
import fr.monbudgetcourses.ui.components.CategoryChips
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.components.QuantityStepper
import fr.monbudgetcourses.ui.components.SuggestionChips
import fr.monbudgetcourses.ui.components.displayName
import fr.monbudgetcourses.ui.home.BudgetInputDialog
import fr.monbudgetcourses.ui.home.CreateListDialog
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import java.time.LocalDate

@Composable
fun ListDetailScreen(listId: Long, onBack: () -> Unit, onOpenExpense: (Long) -> Unit) {
    val vm = appViewModel(key = "list_$listId") { ListDetailViewModel(it, listId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val status = LocalStatusColors.current

    var editing by remember { mutableStateOf<ListItemEntity?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var showFavorites by rememberSaveable { mutableStateOf(false) }
    var showFinish by rememberSaveable { mutableStateOf(false) }
    var showRename by rememberSaveable { mutableStateOf(false) }
    var showBudget by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(s.loaded, s.list) { if (s.loaded && s.list == null) onBack() }

    Scaffold(
        topBar = {
            BackTopBar(s.list?.name ?: "", onBack, actions = {
                IconButton(onClick = { showFavorites = true }) { Icon(Icons.Rounded.Star, contentDescription = "Produits habituels") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Renommer") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; showRename = true })
                        DropdownMenuItem(text = { Text("Budget de la liste") }, leadingIcon = { Icon(Icons.Rounded.Euro, null) }, onClick = { menu = false; showBudget = true })
                        DropdownMenuItem(text = { Text("Tout décocher") }, leadingIcon = { Icon(Icons.Rounded.RemoveDone, null) }, onClick = { menu = false; vm.uncheckAll() })
                    }
                }
            })
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (query.isNotBlank() && suggestions.isNotEmpty()) {
                        SuggestionChips(suggestions.map { it.name }.distinct(), onPick = { name -> suggestions.firstOrNull { it.name == name }?.let(vm::addProduct) })
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query, onValueChange = { vm.query.value = it.take(60) },
                            placeholder = { Text("Ajouter un produit…") }, singleLine = true,
                            shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { vm.quickAdd(query) }),
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(onClick = { if (query.isBlank()) { creatingNew = true } else vm.quickAdd(query) }, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Ajouter")
                        }
                    }
                    if (s.itemCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { showFinish = true }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = MaterialTheme.shapes.medium) {
                            Icon(Icons.Rounded.ShoppingCartCheckout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (s.expense != null) "Mettre à jour la dépense" else "Terminer les courses")
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                AppCard {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("Total de la liste", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(s.totalCents), style = MaterialTheme.typography.headlineMedium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Dans le panier", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(s.checkedTotalCents), style = MaterialTheme.typography.titleLarge, color = status.ok)
                            Text("${s.checkedCount}/${s.itemCount} produits", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    s.budget?.let { b ->
                        Spacer(Modifier.height(12.dp))
                        BudgetBar(b, height = 8.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Budget ${Money.format(b.budgetCents ?: 0)} · " + if ((b.remainingCents ?: 0) >= 0) "reste ${Money.format(b.remainingCents ?: 0)}" else "dépassé de ${Money.format(b.overspentCents)}",
                            style = MaterialTheme.typography.bodySmall, color = status.forLevel(b.level),
                        )
                    }
                    if (s.unpricedCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text("${s.unpricedCount} produit${if (s.unpricedCount > 1) "s" else ""} sans prix : touche un produit pour l'indiquer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            s.expense?.let { e ->
                item {
                    Surface(onClick = { onOpenExpense(e.id) }, shape = MaterialTheme.shapes.medium, color = status.okContainer) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = status.ok)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Courses enregistrées le ${DateFormats.dayMonth(Periods.toLocalDate(e.dateMillis))} : ${Money.format(e.amountCents)}. " +
                                    "Une modification mettra à jour cette dépense (jamais de doublon).",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            if (s.loaded && s.itemCount == 0) {
                item {
                    EmptyState(
                        Icons.Rounded.Checklist, "Liste vide",
                        "Ajoute des produits avec la barre ci-dessous ou depuis tes produits habituels (étoile).",
                        actionLabel = "Produits habituels", onAction = { showFavorites = true },
                    )
                }
            }
            s.groups.forEach { g ->
                item(key = "h_${g.category?.id ?: -1}_${g.items.first().id}") {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(g.category, size = 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(g.category.displayName(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(Money.format(g.totalCents), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "g_${g.category?.id ?: -1}_${g.items.first().id}") {
                    AppCard(contentPadding = PaddingValues(vertical = 4.dp), modifier = Modifier.animateContentSize()) {
                        g.items.forEachIndexed { i, item ->
                            ItemRow(item, onToggle = { vm.toggle(item) }, onClick = { editing = item })
                            if (i < g.items.lastIndex) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }

    val current = editing
    if (current != null || creatingNew) {
        ItemEditorSheet(
            initial = current,
            categories = s.categories,
            isFavorite = { vm.isFavorite(it) },
            onDismiss = { editing = null; creatingNew = false },
            onSave = { item, fav -> vm.save(item.copy(listId = listId), fav, current == null) },
            onDelete = current?.let { item ->
                {
                    vm.delete(item)
                    messenger.show("« ${item.name} » supprimé", "Annuler") { vm.restore(item) }
                }
            },
        )
    }
    if (showFavorites) {
        val favorites by vm.favorites.collectAsStateWithLifecycle()
        val frequent by vm.frequent.collectAsStateWithLifecycle()
        FavoritesSheet(favorites, frequent.filter { f -> favorites.none { it.id == f.id } }, onDismiss = { showFavorites = false }, onAdd = { vm.addProducts(it) })
    }
    if (showFinish) {
        val stores by vm.recentStores.collectAsStateWithLifecycle()
        FinishSheet(
            suggested = if (s.checkedCount > 0) s.checkedTotalCents else s.totalCents,
            checkedOnly = s.checkedCount > 0,
            existingAmount = s.expense?.amountCents,
            existingStore = s.expense?.storeName,
            stores = stores,
            onDismiss = { showFinish = false },
            onConfirm = { amount, store, date, note ->
                vm.finish(amount, store, Periods.millisForPickedDate(date), note) {
                    messenger.show("Dépense de ${Money.format(amount)} enregistrée")
                }
            },
        )
    }
    if (showRename) CreateListDialog(onDismiss = { showRename = false }, onCreate = vm::rename, title = "Renommer la liste", initial = s.list?.name ?: "", confirm = "Renommer")
    if (showBudget) BudgetInputDialog("Budget de la liste", s.list?.budgetCents, onDismiss = { showBudget = false }, onConfirm = { vm.setBudget(it) }, message = "Montant maximum que tu veux dépenser pour cette liste.")
}

@Composable
private fun ItemRow(item: ListItemEntity, onToggle: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = item.checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val detail = if (item.unitPriceCents > 0) "${Quantity.format(item.quantityMilli)} × ${Money.format(item.unitPriceCents)}" else "${Quantity.format(item.quantityMilli)} × prix à saisir"
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (item.unitPriceCents > 0) Money.format(item.totalCents()) else "—", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 12.dp))
    }
}

@Composable
private fun ItemEditorSheet(
    initial: ListItemEntity?,
    categories: List<CategoryEntity>,
    isFavorite: suspend (String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (ListItemEntity, Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var categoryId by remember { mutableStateOf(initial?.categoryId) }
    var qty by remember { mutableStateOf(Quantity.format(initial?.quantityMilli ?: 1000)) }
    var price by remember { mutableStateOf(initial?.unitPriceCents?.takeIf { it > 0 }?.let { Money.toInput(it) } ?: "") }
    var favorite by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }
    LaunchedEffect(initial?.id) { if (initial != null) favorite = isFavorite(initial.name) }

    val qtyMilli = Quantity.parse(qty)
    val priceCents = if (price.isBlank()) 0 else Money.parse(price)
    val total = if (qtyMilli != null && priceCents != null) Money.lineTotal(priceCents, qtyMilli) else null

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (initial == null) "Nouveau produit" else "Modifier le produit", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(60); nameError = false }, label = { Text("Produit") },
                isError = nameError, singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            )
            Text("Catégorie", style = MaterialTheme.typography.labelLarge)
            CategoryChips(categories, categoryId, { categoryId = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                QuantityStepper(qty, { qty = it })
            }
            MoneyField(price, { price = it }, "Prix unitaire", modifier = Modifier.fillMaxWidth(), isError = price.isNotBlank() && priceCents == null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Total", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(total?.let { Money.format(it) } ?: "—", style = MaterialTheme.typography.titleLarge)
            }
            ListItem(
                headlineContent = { Text("Produit habituel") },
                supportingContent = { Text("Le proposer pour mes prochaines listes") },
                leadingContent = { Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, tint = MaterialTheme.colorScheme.primary) },
                trailingContent = { Switch(checked = favorite, onCheckedChange = { favorite = it }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable { favorite = !favorite },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onDelete != null) {
                    OutlinedButton(onClick = { onDelete(); onDismiss() }, modifier = Modifier.height(50.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Supprimer")
                    }
                }
                Button(
                    onClick = {
                        if (name.isBlank()) { nameError = true; return@Button }
                        val q = qtyMilli ?: return@Button
                        val p = priceCents ?: return@Button
                        val now = System.currentTimeMillis()
                        val item = initial?.copy(name = name.trim(), categoryId = categoryId, quantityMilli = q, unitPriceCents = p)
                            ?: ListItemEntity(listId = 0, name = name.trim(), categoryId = categoryId, quantityMilli = q, unitPriceCents = p, createdAt = now)
                        onSave(item, favorite)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).height(50.dp), shape = MaterialTheme.shapes.medium,
                    enabled = qtyMilli != null && priceCents != null,
                ) { Text("Enregistrer") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun FavoritesSheet(favorites: List<ProductEntity>, frequent: List<ProductEntity>, onDismiss: () -> Unit, onAdd: (List<ProductEntity>) -> Unit) {
    val selected = remember { mutableStateListOf<Long>() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text("Produits habituels", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                "Sélectionne les produits à ajouter. Marque un produit comme habituel depuis sa fiche (étoile).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (favorites.isEmpty() && frequent.isEmpty()) {
                EmptyState(Icons.Rounded.StarBorder, "Aucun produit enregistré", "Les produits que tu ajoutes à tes listes et tickets apparaîtront ici.")
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                if (favorites.isNotEmpty()) {
                    item { Text("Habituels", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 8.dp)) }
                    items(favorites, key = { "f${it.id}" }) { p -> ProductPickRow(p, p.id in selected) { if (p.id in selected) selected.remove(p.id) else selected.add(p.id) } }
                }
                if (frequent.isNotEmpty()) {
                    item { Text("Achetés récemment", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 8.dp)) }
                    items(frequent, key = { "r${it.id}" }) { p -> ProductPickRow(p, p.id in selected) { if (p.id in selected) selected.remove(p.id) else selected.add(p.id) } }
                }
            }
            Button(
                onClick = { onAdd((favorites + frequent).filter { it.id in selected }); onDismiss() },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(50.dp), shape = MaterialTheme.shapes.medium,
            ) { Text(if (selected.isEmpty()) "Ajouter" else "Ajouter ${selected.size} produit${if (selected.size > 1) "s" else ""}") }
        }
    }
}

@Composable
private fun ProductPickRow(p: ProductEntity, checked: Boolean, onToggle: () -> Unit) {
    ListItem(
        headlineContent = { Text(p.name) },
        supportingContent = { p.lastUnitPriceCents?.let { Text("Dernier prix : ${Money.format(it)}") } },
        leadingContent = { Checkbox(checked = checked, onCheckedChange = { onToggle() }) },
        modifier = Modifier.clickable(onClick = onToggle),
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}

@Composable
private fun FinishSheet(
    suggested: Long,
    checkedOnly: Boolean,
    existingAmount: Long?,
    existingStore: String?,
    stores: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (Long, String?, LocalDate, String?) -> Unit,
) {
    var amount by remember { mutableStateOf(Money.toInput(existingAmount ?: suggested).takeIf { (existingAmount ?: suggested) > 0 } ?: "") }
    var store by remember { mutableStateOf(existingStore ?: "") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var showDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (existingAmount != null) "Mettre à jour la dépense" else "Terminer les courses", style = MaterialTheme.typography.titleLarge)
            Text(
                (if (checkedOnly) "Total des produits cochés : " else "Total de la liste : ") + Money.format(suggested) +
                    ". Indique le montant réellement payé en caisse.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MoneyField(amount, { amount = it; error = false }, "Montant payé", Modifier.fillMaxWidth(), isError = error, supportingText = if (error) "Montant invalide" else null, large = true)
            OutlinedTextField(
                value = store, onValueChange = { store = it.take(60) }, label = { Text("Magasin") },
                leadingIcon = { Icon(Icons.Rounded.Storefront, null) }, singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            SuggestionChips(stores.filter { !it.equals(store, true) }.take(6), onPick = { store = it })
            AssistChip(onClick = { showDate = true }, label = { Text(DateFormats.relativeDay(date)) }, leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)) })
            OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Commentaire (facultatif)") }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val c = Money.parse(amount)
                    if (c == null || c <= 0) { error = true; return@Button }
                    onConfirm(c, store, date, note)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
            ) { Text(if (existingAmount != null) "Mettre à jour" else "Enregistrer la dépense") }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Annuler") }
        }
    }
    if (showDate) AppDatePickerDialog(date, onDismiss = { showDate = false }, onConfirm = { date = it })
}
