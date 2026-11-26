package fr.monbudgetcourses.ui.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.repo.ListSummary
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BudgetBar
import fr.monbudgetcourses.ui.components.ConfirmDialog
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.RootTopBar
import fr.monbudgetcourses.ui.home.CreateListDialog
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ListsViewModel(private val c: AppContainer) : ViewModel() {
    val lists: StateFlow<List<ListSummary>?> = c.lists.observeSummaries().map { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun create(name: String, onCreated: (Long) -> Unit) = viewModelScope.launch { onCreated(c.lists.create(name, null)) }
    fun rename(id: Long, name: String) = viewModelScope.launch { c.lists.rename(id, name) }
    fun delete(id: Long) = viewModelScope.launch { c.lists.delete(id) }
    fun duplicate(id: Long, name: String, onCreated: (Long) -> Unit) = viewModelScope.launch { onCreated(c.lists.duplicate(id, name)) }
}

@Composable
fun ListsScreen(onOpenList: (Long) -> Unit) {
    val vm = appViewModel { ListsViewModel(it) }
    val lists by vm.lists.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ListSummary?>(null) }
    var deleting by remember { mutableStateOf<ListSummary?>(null) }
    var duplicating by remember { mutableStateOf<ListSummary?>(null) }

    Scaffold(
        topBar = { RootTopBar("Mes listes") },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showCreate = true }, icon = { Icon(Icons.Rounded.Add, null) }, text = { Text("Nouvelle liste") })
        },
    ) { padding ->
        val data = lists
        if (data != null && data.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(
                    Icons.Rounded.Checklist, "Aucune liste de courses",
                    "Crée une liste, ajoute tes produits avec leur prix : le total se calcule tout seul.",
                    actionLabel = "Créer une liste", onAction = { showCreate = true },
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(data.orEmpty(), key = { it.list.id }) { s ->
                    ListCard(
                        s, onClick = { onOpenList(s.list.id) },
                        onRename = { renaming = s }, onDuplicate = { duplicating = s }, onDelete = { deleting = s },
                    )
                }
            }
        }
    }

    if (showCreate) CreateListDialog(onDismiss = { showCreate = false }, onCreate = { vm.create(it, onOpenList) })
    renaming?.let { s ->
        CreateListDialog(onDismiss = { renaming = null }, onCreate = { vm.rename(s.list.id, it) }, title = "Renommer la liste", initial = s.list.name, confirm = "Renommer")
    }
    duplicating?.let { s ->
        CreateListDialog(
            onDismiss = { duplicating = null },
            onCreate = { vm.duplicate(s.list.id, it, onOpenList) },
            title = "Réutiliser la liste", initial = s.list.name, confirm = "Créer la copie",
        )
    }
    deleting?.let { s ->
        ConfirmDialog(
            title = "Supprimer « ${s.list.name} » ?",
            text = if (s.expense != null) "La liste et ses produits seront supprimés. La dépense de ${Money.format(s.expense.amountCents)} déjà enregistrée reste dans l'historique."
            else "La liste et ses ${s.itemCount} produits seront supprimés définitivement.",
            confirmLabel = "Supprimer", destructive = true,
            onConfirm = { vm.delete(s.list.id); messenger.show("Liste supprimée") },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ListCard(s: ListSummary, onClick: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val status = LocalStatusColors.current
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (s.itemCount == 0) "Liste vide" else "${s.checkedCount}/${s.itemCount} produit${if (s.itemCount > 1) "s" else ""} dans le panier"
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(Money.format(s.totalCents), style = MaterialTheme.typography.titleMedium)
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renommer") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Réutiliser (copie)") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Supprimer") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        if (s.itemCount > 0) {
            Spacer(Modifier.height(10.dp))
            val budget = s.list.budgetCents
            if (budget != null) {
                val st = BudgetCalculator.status(budget, s.totalCents)
                BudgetBar(st, height = 8.dp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Budget de la liste : ${Money.format(budget)} · " + if ((st.remainingCents ?: 0) >= 0) "reste ${Money.format(st.remainingCents ?: 0)}" else "dépassé de ${Money.format(st.overspentCents)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val ratio = if (s.itemCount == 0) 0f else s.checkedCount.toFloat() / s.itemCount
                fr.monbudgetcourses.ui.components.SimpleProgress(ratio, status.ok)
            }
        }
        s.expense?.let { e ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = status.ok, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Courses enregistrées le ${DateFormats.dayMonth(Periods.toLocalDate(e.dateMillis))} · ${Money.format(e.amountCents)}",
                    style = MaterialTheme.typography.bodySmall, color = status.ok,
                )
            }
        }
    }
}
