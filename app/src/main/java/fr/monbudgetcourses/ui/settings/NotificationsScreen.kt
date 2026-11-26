package fr.monbudgetcourses.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.data.settings.AppSettings
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.AppTimePickerDialog
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.InfoBanner
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val context = LocalContext.current
    val s by c.settings.settings.collectAsState(initial = AppSettings(onboardingDone = true))
    var allowed by remember { mutableStateOf(c.notifier.canNotify()) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showTime by remember { mutableStateOf(false) }
    var showDay by remember { mutableStateOf(false) }
    val status = LocalStatusColors.current

    // Rafraîchit l'état de l'autorisation au retour des paramètres système.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) allowed = c.notifier.canNotify() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted && c.notifier.canNotify()
        if (granted) pending?.invoke()
        pending = null
    }

    fun openSystemSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        context.startActivity(intent)
    }

    fun requestThen(action: () -> Unit) {
        if (c.notifier.canNotify()) { action(); return }
        if (Build.VERSION.SDK_INT >= 33) { pending = action; launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        else { action(); openSystemSettings() }
    }

    fun update(block: suspend () -> Unit) {
        c.appScope.launch { block(); c.scheduler.apply(c.settings.current()); c.alerts.check() }
    }

    fun toggle(current: Boolean, set: suspend (Boolean) -> Unit) {
        if (current) update { set(false) } else requestThen { update { set(true) } }
    }

    Scaffold(topBar = { BackTopBar("Notifications", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!allowed) {
                item {
                    InfoBanner(
                        "Les notifications sont désactivées pour l'application : aucune alerte ne peut s'afficher.",
                        Icons.Rounded.NotificationsOff, status.warning, status.warningContainer,
                        action = {
                            TextButton(onClick = {
                                if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else openSystemSettings()
                            }) { Text("Autoriser") }
                        },
                    )
                }
            }
            item { GroupTitle("Alertes budget") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    ToggleRow("80 % du budget utilisé", "Mensuel et hebdomadaire, une fois par période", s.notifyBudget80) { toggle(s.notifyBudget80, c.settings::setNotifyBudget80) }
                    ToggleRow("Budget dépassé", "Dès qu'une dépense fait dépasser le budget", s.notifyBudgetExceeded) { toggle(s.notifyBudgetExceeded, c.settings::setNotifyBudgetExceeded) }
                }
            }
            item { GroupTitle("Rappels et bilans") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    ToggleRow("Rappel pour préparer une liste", "Chaque semaine, au jour et à l'heure choisis", s.notifyListReminder) { toggle(s.notifyListReminder, c.settings::setNotifyListReminder) }
                    if (s.notifyListReminder) {
                        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(onClick = { showDay = true }, label = { Text(dayName(s.reminderDay)) })
                            AssistChip(
                                onClick = { showTime = true },
                                label = { Text(DateFormats.time(LocalTime.of(s.reminderHour, s.reminderMinute))) },
                                leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp)) },
                            )
                        }
                    }
                    ToggleRow("Bilan hebdomadaire", "Le dimanche soir, total de la semaine", s.notifyWeeklySummary) { toggle(s.notifyWeeklySummary, c.settings::setNotifyWeeklySummary) }
                    ToggleRow("Bilan mensuel", "Le 1er du mois, bilan du mois écoulé", s.notifyMonthlySummary) { toggle(s.notifyMonthlySummary, c.settings::setNotifyMonthlySummary) }
                }
            }
            item {
                Text(
                    "Les rappels et bilans sont planifiés par Android de façon économe en batterie : ils peuvent arriver avec quelques minutes de décalage.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showTime) AppTimePickerDialog(LocalTime.of(s.reminderHour, s.reminderMinute), onDismiss = { showTime = false }, onConfirm = { t -> update { c.settings.setReminder(s.reminderDay, t.hour, t.minute) } })
    if (showDay) {
        AlertDialog(
            onDismissRequest = { showDay = false },
            title = { Text("Jour du rappel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(selected = s.reminderDay == d, onClick = {
                            update { c.settings.setReminder(d, s.reminderHour, s.reminderMinute) }; showDay = false
                        }, label = { Text(dayName(d)) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDay = false }) { Text("Fermer") } },
        )
    }
}

private fun dayName(d: Int) = DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.FRANCE).replaceFirstChar { it.titlecase(Locale.FRANCE) }

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onToggle: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = { onToggle() }) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickableRow(onToggle),
    )
}

