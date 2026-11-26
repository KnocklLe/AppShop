package fr.monbudgetcourses.ui.quickadd

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppDatePickerDialog
import fr.monbudgetcourses.ui.components.CategoryChips
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.components.SuggestionChips
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Achat rapide : saisir un montant (et éventuellement un magasin), valider.
 * Utilisable en quelques secondes ; les détails sont facultatifs.
 */
@Composable
fun QuickAddSheet(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stores by container.expenses.observeRecentStores().collectAsState(initial = emptyList())
    val categories by container.categories.observeAll().collectAsState(initial = emptyList())

    var amount by rememberSaveable { mutableStateOf("") }
    var store by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var dateEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var note by rememberSaveable { mutableStateOf("") }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun submit() {
        val cents = Money.parse(amount)
        if (cents == null || cents <= 0) { error = "Saisis un montant supérieur à 0"; return }
        if (saving) return
        saving = true
        scope.launch {
            val date = LocalDate.ofEpochDay(dateEpochDay)
            val id = container.expenses.addQuick(cents, store, categoryId, Periods.millisForPickedDate(date), note)
            val s = container.settings.current()
            val spent = container.expenses.sumBetween(Periods.monthRange(java.time.YearMonth.now()))
            val remaining = s.monthlyBudgetCents?.let { " · Reste ${Money.format(it - spent)}" } ?: ""
            sheetState.hide()
            onDismiss()
            messenger.show("${Money.format(cents)} ajoutés$remaining", "Annuler") {
                container.appScope.launch { container.expenses.delete(id) }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Achat rapide", style = MaterialTheme.typography.titleLarge)
            }
            Text("Enregistre une dépense sans détailler les produits.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            MoneyField(
                value = amount, onValueChange = { amount = it; error = null }, label = "Montant",
                modifier = Modifier.fillMaxWidth(), isError = error != null, supportingText = error,
                imeAction = ImeAction.Next, onImeAction = {}, autoFocus = true, large = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = store, onValueChange = { store = it.take(60) },
                label = { Text("Magasin (facultatif)") },
                leadingIcon = { Icon(Icons.Rounded.Storefront, contentDescription = null) },
                singleLine = true, shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            val filtered = stores.filter { store.isBlank() || it.contains(store.trim(), ignoreCase = true) }.filter { !it.equals(store.trim(), true) }
            if (filtered.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SuggestionChips(filtered.take(6), onPick = { store = it })
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { showDetails = !showDetails }) {
                Icon(if (showDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (showDetails) "Masquer les détails" else "Catégorie, date, commentaire")
            }
            AnimatedVisibility(showDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Catégorie", style = MaterialTheme.typography.labelLarge)
                    CategoryChips(categories, categoryId, { categoryId = it })
                    AssistChip(
                        onClick = { showDate = true },
                        label = { Text(DateFormats.relativeDay(LocalDate.ofEpochDay(dateEpochDay))) },
                        leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                    OutlinedTextField(
                        value = note, onValueChange = { note = it.take(200) }, label = { Text("Commentaire") },
                        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(), maxLines = 3,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { submit() }, enabled = !saving, modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium) {
                Text("Valider", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (showDate) {
        AppDatePickerDialog(LocalDate.ofEpochDay(dateEpochDay), onDismiss = { showDate = false }, onConfirm = { dateEpochDay = it.toEpochDay() })
    }
}
