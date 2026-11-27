package fr.monbudgetcourses.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Euro
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.BuildConfig
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.data.settings.AppSettings
import fr.monbudgetcourses.data.settings.ThemeMode
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.home.BudgetInputDialog
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenData: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenUpdate: () -> Unit,
) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val s by c.settings.settings.collectAsState(initial = AppSettings(onboardingDone = true))
    var editMonthly by remember { mutableStateOf(false) }
    var editWeekly by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }

    Scaffold(topBar = { BackTopBar("Paramètres", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { GroupTitle("Budget") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    SettingRow(Icons.Rounded.Euro, "Budget mensuel", s.monthlyBudgetCents?.let { Money.format(it) } ?: "Non défini") { editMonthly = true }
                    SettingRow(Icons.Rounded.CalendarViewWeek, "Budget hebdomadaire", s.weeklyBudgetCents?.let { Money.format(it) } ?: "Non défini") { editWeekly = true }
                }
            }
            item { GroupTitle("Apparence") }
            item {
                AppCard {
                    ListItemTitle(Icons.Rounded.DarkMode, "Thème")
                    Spacer(Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val modes = listOf(ThemeMode.SYSTEM to "Système", ThemeMode.LIGHT to "Clair", ThemeMode.DARK to "Sombre")
                        modes.forEachIndexed { i, (mode, label) ->
                            SegmentedButton(
                                selected = s.themeMode == mode,
                                onClick = { c.appScope.launch { c.settings.setTheme(mode) } },
                                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                            ) { Text(label) }
                        }
                    }
                }
            }
            item { GroupTitle("Application") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    SettingRow(Icons.Rounded.Sync, "Synchronisation", "Entre tes appareils, via un dépôt GitHub privé", onOpenSync)
                    SettingRow(Icons.Rounded.Notifications, "Notifications", "Alertes budget, rappels, bilans", onOpenNotifications)
                    SettingRow(Icons.Rounded.Category, "Catégories", "Ajouter, renommer, réorganiser", onOpenCategories)
                    SettingRow(Icons.Rounded.Backup, "Export et sauvegardes", "CSV, PDF, tickets, sauvegarde / restauration", onOpenData)
                    SettingRow(Icons.Rounded.PrivacyTip, "Confidentialité", "Où sont stockées tes données", onOpenPrivacy)
                }
            }
            item { GroupTitle("Données") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    ListItem(
                        headlineContent = { Text("Supprimer toutes les données", color = MaterialTheme.colorScheme.error) },
                        supportingContent = { Text("Dépenses, listes, tickets, photos et réglages") },
                        leadingContent = { Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickableRow { confirmWipe = true },
                    )
                }
            }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    SettingRow(Icons.Rounded.SystemUpdate, "Mettre à jour", "Version ${BuildConfig.VERSION_NAME} installée · rechercher une nouvelle version", onOpenUpdate)
                }
            }
        }
    }

    if (editMonthly) BudgetInputDialog("Budget mensuel", s.monthlyBudgetCents, onDismiss = { editMonthly = false }, onConfirm = { v -> c.appScope.launch { c.settings.setMonthlyBudget(v); c.alerts.check() } })
    if (editWeekly) BudgetInputDialog("Budget hebdomadaire", s.weeklyBudgetCents, onDismiss = { editWeekly = false }, onConfirm = { v -> c.appScope.launch { c.settings.setWeeklyBudget(v); c.alerts.check() } })
    if (confirmWipe) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            icon = { Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Tout supprimer ?") },
            text = {
                Column {
                    Text("Toutes les dépenses, listes, tickets et photos seront définitivement effacés de ce téléphone. Cette action est irréversible. Pense à créer une sauvegarde avant.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, label = { Text("Écris SUPPRIMER pour confirmer") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim().equals("SUPPRIMER", ignoreCase = true), onClick = {
                    confirmWipe = false
                    c.appScope.launch { c.wipeAll(); messenger.show("Toutes les données ont été supprimées") }
                }) { Text("Supprimer définitivement", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Annuler") } },
        )
    }
}

@Composable
fun GroupTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
}

@Composable
private fun ListItemTitle(icon: ImageVector, title: String) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.padding(start = 16.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SettingRow(icon: ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)?) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = if (onClick != null) ({ Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }) else null,
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = if (onClick != null) Modifier.clickableRow(onClick) else Modifier,
    )
}

fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
