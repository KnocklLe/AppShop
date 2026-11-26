package fr.monbudgetcourses.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.data.db.CategoryEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

/** Filtre de saisie monétaire : chiffres et une seule virgule, 2 décimales max. */
fun sanitizeMoneyInput(raw: String): String {
    val s = raw.replace('.', ',').filter { it.isDigit() || it == ',' }
    val first = s.indexOf(',')
    if (first < 0) return s.take(8)
    val intPart = s.substring(0, first).take(8)
    val dec = s.substring(first + 1).replace(",", "").take(2)
    return "${intPart.ifEmpty { "0" }},$dec"
}

fun sanitizeQuantityInput(raw: String): String {
    val s = raw.replace('.', ',').filter { it.isDigit() || it == ',' }
    val first = s.indexOf(',')
    if (first < 0) return s.take(5)
    return s.substring(0, first).take(5).ifEmpty { "0" } + "," + s.substring(first + 1).replace(",", "").take(3)
}

@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    autoFocus: Boolean = false,
    large: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(sanitizeMoneyInput(it)) },
        label = { Text(label) },
        suffix = { Text("€") },
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        textStyle = if (large) MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Start) else MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onImeAction() }, onNext = { onImeAction() }),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.focusRequester(focus),
    )
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
fun QuantityStepper(quantityText: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = {
            val q = Quantity.parse(quantityText) ?: 1000
            onChange(Quantity.format(((q - 1000).coerceAtLeast(1000))))
        }) { Icon(Icons.Rounded.Remove, contentDescription = "Moins") }
        OutlinedTextField(
            value = quantityText,
            onValueChange = { onChange(sanitizeQuantityInput(it)) },
            singleLine = true,
            label = { Text("Quantité") },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.width(110.dp).padding(horizontal = 6.dp),
        )
        FilledTonalIconButton(onClick = {
            val q = Quantity.parse(quantityText) ?: 0
            onChange(Quantity.format(q + 1000))
        }) { Icon(Icons.Rounded.Add, contentDescription = "Plus") }
    }
}

/** Sélecteur de catégorie horizontal (puces). */
@Composable
fun CategoryChips(
    categories: List<CategoryEntity>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    allowNone: Boolean = true,
) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (allowNone) {
            FilterChip(selected = selectedId == null, onClick = { onSelect(null) }, label = { Text("Aucune") })
        }
        categories.forEach { c ->
            FilterChip(
                selected = selectedId == c.id,
                onClick = { onSelect(if (selectedId == c.id && allowNone) null else c.id) },
                label = { Text(c.name) },
                leadingIcon = { Icon(CategoryVisuals.icon(c.iconKey), contentDescription = null, modifier = Modifier.size(18.dp), tint = c.color()) },
                colors = FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

/** Fournit une configuration française aux composants Material (noms des mois, jours…). */
@Composable
fun FrenchLocale(content: @Composable () -> Unit) {
    val base = LocalConfiguration.current
    val context = LocalContext.current
    val config = remember(base) { Configuration(base).apply { setLocale(Locale.FRANCE) } }
    val localized = remember(config) { context.createConfigurationContext(config) }
    CompositionLocalProvider(LocalConfiguration provides config, LocalContext provides localized) { content() }
}

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcToLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun AppDatePickerDialog(initial: LocalDate, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit, allowFuture: Boolean = false) {
    FrenchLocale {
        val maxMillis = LocalDate.now().toUtcMillis()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.toUtcMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = allowFuture || utcTimeMillis <= maxMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { onConfirm(it.utcToLocalDate()) }; onDismiss() }) { Text("Valider") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        ) {
            DatePicker(state = state, showModeToggle = true)
        }
    }
}

@Composable
fun AppTimePickerDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    FrenchLocale {
        val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Heure d'achat") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 8.dp)) { TimePicker(state = state) }
                }
            },
            confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("Valider") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        )
    }
}

@Composable
fun SuggestionChips(values: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (values.isEmpty()) return
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v ->
            androidx.compose.material3.SuggestionChip(onClick = { onPick(v) }, label = { Text(v) })
        }
        Spacer(Modifier.width(4.dp))
    }
}
