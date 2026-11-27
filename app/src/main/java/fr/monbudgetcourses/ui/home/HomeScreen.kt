package fr.monbudgetcourses.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.domain.analytics.InsightTone
import fr.monbudgetcourses.domain.budget.BudgetLevel
import fr.monbudgetcourses.ui.LocalAppActions
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BarChart
import fr.monbudgetcourses.ui.components.BarDatum
import fr.monbudgetcourses.ui.components.BudgetBar
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.ExpenseRow
import fr.monbudgetcourses.ui.components.KpiTile
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.components.QuickActionTile
import fr.monbudgetcourses.ui.components.SectionHeader
import fr.monbudgetcourses.ui.components.StatusPill
import fr.monbudgetcourses.ui.theme.LocalStatusColors

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenList: (Long) -> Unit,
    onOpenExpense: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenBudget: () -> Unit,
) {
    val vm = appViewModel { HomeViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    var showCreateList by rememberSaveable { mutableStateOf(false) }
    var showBudget by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.greeting, style = MaterialTheme.typography.headlineSmall)
                    Text(s.monthLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SyncButton(onNotConfigured = onOpenSync)
                IconButton(onClick = onOpenAssistant) { Icon(Icons.Rounded.Lightbulb, contentDescription = "Assistant d'économies") }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Paramètres") }
            }
        }
        item { UpdateBanner(onOpenUpdate) }
        item { BudgetHero(s, onSetBudget = { showBudget = true }, onOpenBudget = onOpenBudget) }
        item {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val cs = MaterialTheme.colorScheme
                QuickActionTile(Icons.Rounded.Bolt, "Achat rapide", "Ajouter une dépense", cs.primary, cs.onPrimary, actions.openQuickAdd, Modifier.weight(1f))
                QuickActionTile(Icons.Rounded.AddShoppingCart, "Nouvelle liste", "Créer une liste", cs.secondaryContainer, cs.onSecondaryContainer, { showCreateList = true }, Modifier.weight(1f))
                QuickActionTile(Icons.Rounded.DocumentScanner, "Scanner", "Un ticket de caisse", cs.tertiaryContainer, cs.onTertiaryContainer, actions.startScan, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile("Dépenses de la semaine", Money.format(s.week.spentCents), Icons.Rounded.CalendarViewWeek, Modifier.weight(1f), onClick = onOpenHistory)
                KpiTile("Passages en magasin", s.visits.toString(), Icons.Rounded.Storefront, Modifier.weight(1f), accent = MaterialTheme.colorScheme.tertiary, onClick = onOpenStats)
                KpiTile("Moyenne par achat", Money.format(s.averageCents), Icons.Rounded.ShoppingBag, Modifier.weight(1f), accent = LocalStatusColors.current.warning, onClick = onOpenStats)
            }
        }
        if (s.week.hasBudget) {
            item {
                AppCard(onClick = onOpenBudget) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Budget de la semaine", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${Money.format(s.week.spentCents)} / ${Money.format(s.week.budgetCents ?: 0)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    BudgetBar(s.week, height = 8.dp)
                }
            }
        }
        s.insight?.let { insight ->
            item {
                val status = LocalStatusColors.current
                val tone = when (insight.tone) { InsightTone.WARNING -> status.warning; InsightTone.POSITIVE -> status.ok; InsightTone.INFO -> MaterialTheme.colorScheme.tertiary }
                AppCard(onClick = onOpenAssistant) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(36.dp).background(tone.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Assistant · ${insight.title}", style = MaterialTheme.typography.labelLarge, color = tone)
                            Spacer(Modifier.height(2.dp))
                            Text(insight.message, style = MaterialTheme.typography.bodyMedium)
                            if (s.insightsCount > 1) {
                                Spacer(Modifier.height(4.dp))
                                Text("Voir les ${s.insightsCount} conseils", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
        item {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Dépenses mensuelles", style = MaterialTheme.typography.titleMedium)
                        Text("6 derniers mois" + if (s.monthlyBudget != null) " · budget en pointillés" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onOpenStats) {
                        Icon(Icons.Rounded.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Statistiques")
                    }
                }
                Spacer(Modifier.height(8.dp))
                BarChart(
                    data = s.months.mapIndexed { i, m -> BarDatum(DateFormats.monthShort(m.month), m.totalCents, emphasized = i == s.months.lastIndex) },
                    budgetLine = s.monthlyBudget,
                )
            }
        }
        item { SectionHeader("Dernières dépenses", actionLabel = if (s.recent.isNotEmpty()) "Tout voir" else null, onAction = onOpenHistory) }
        if (s.loaded && s.recent.isEmpty()) {
            item {
                AppCard {
                    EmptyState(
                        Icons.Rounded.Savings, "Aucune dépense pour l'instant",
                        "Ajoute un achat rapide ou scanne ton premier ticket de caisse.",
                        actionLabel = "Ajouter une dépense", onAction = actions.openQuickAdd,
                    )
                }
            }
        } else {
            item {
                AppCard(contentPadding = PaddingValues(6.dp)) {
                    s.recent.forEach { e -> ExpenseRow(e, s.categories, onClick = { onOpenExpense(e.expense.id) }) }
                }
            }
        }
    }

    if (showCreateList) {
        CreateListDialog(onDismiss = { showCreateList = false }, onCreate = { name -> vm.createList(name, onOpenList) })
    }
    if (showBudget) {
        BudgetInputDialog(
            title = "Budget mensuel", initial = s.monthlyBudget, onDismiss = { showBudget = false },
            onConfirm = { vm.setMonthlyBudget(it) },
        )
    }
}

@Composable
private fun BudgetHero(s: HomeUiState, onSetBudget: () -> Unit, onOpenBudget: () -> Unit) {
    val status = LocalStatusColors.current
    val onHero = Color.White
    Surface(onClick = if (s.month.hasBudget) onOpenBudget else onSetBudget, shape = MaterialTheme.shapes.extraLarge, color = Color.Transparent) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(Brush.linearGradient(listOf(status.heroStart, status.heroEnd)))
                .padding(20.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Budget du mois", style = MaterialTheme.typography.titleSmall, color = onHero.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
                    if (s.month.hasBudget) StatusPill(s.month)
                }
                Spacer(Modifier.height(10.dp))
                if (s.month.hasBudget) {
                    val remaining = s.month.remainingCents ?: 0
                    Text(if (remaining >= 0) "Reste disponible" else "Dépassement", style = MaterialTheme.typography.bodyMedium, color = onHero.copy(alpha = 0.75f))
                    Text(Money.format(kotlin.math.abs(remaining)), style = MaterialTheme.typography.displaySmall, color = onHero)
                    Spacer(Modifier.height(14.dp))
                    BudgetBar(s.month, height = 12.dp, trackColor = Color.White.copy(alpha = 0.18f))
                    Spacer(Modifier.height(12.dp))
                    Row {
                        HeroFigure("Dépensé", Money.format(s.month.spentCents), Modifier.weight(1f))
                        HeroFigure("Budget", Money.format(s.month.budgetCents ?: 0), Modifier.weight(1f))
                        HeroFigure("Utilisé", "${s.month.percentUsed} %", Modifier.weight(0.7f))
                    }
                    s.dailyAllowanceCents?.let {
                        Spacer(Modifier.height(10.dp))
                        Text("Soit ${Money.format(it)} par jour jusqu'à la fin du mois", style = MaterialTheme.typography.bodySmall, color = onHero.copy(alpha = 0.8f))
                    }
                    if (s.month.level == BudgetLevel.EXCEEDED) {
                        Spacer(Modifier.height(6.dp))
                        Text("Budget dépassé de ${Money.format(s.month.overspentCents)}", style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFC9C9))
                    }
                } else {
                    Text("Dépensé ce mois-ci", style = MaterialTheme.typography.bodyMedium, color = onHero.copy(alpha = 0.75f))
                    Text(Money.format(s.month.spentCents), style = MaterialTheme.typography.displaySmall, color = onHero)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onSetBudget,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = status.heroStart),
                    ) {
                        Text("Définir mon budget mensuel", fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroFigure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Color.White)
    }
}

@Composable
fun CreateListDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit, title: String = "Nouvelle liste", initial: String = "", confirm: String = "Créer") {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(50) }, label = { Text("Nom de la liste") },
                placeholder = { Text("Courses de la semaine") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim().ifEmpty { "Courses de la semaine" }); onDismiss() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun BudgetInputDialog(title: String, initial: Long?, onDismiss: () -> Unit, onConfirm: (Long?) -> Unit, message: String? = null) {
    var value by remember { mutableStateOf(initial?.let { Money.toInput(it) } ?: "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (message != null) { Text(message, style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(12.dp)) }
                MoneyField(value, { value = it; error = false }, "Montant", isError = error, supportingText = if (error) "Montant invalide" else null, autoFocus = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (value.isBlank()) { onConfirm(null); onDismiss() }
                else {
                    val c = Money.parse(value)
                    if (c == null || c <= 0) error = true else { onConfirm(c); onDismiss() }
                }
            }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = { onConfirm(null); onDismiss() }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Annuler") }
            }
        },
    )
}

/** Bouton « Synchroniser » : lance la synchronisation, ou ouvre sa configuration si besoin. */
@Composable
private fun SyncButton(onNotConfigured: () -> Unit) {
    val c = fr.monbudgetcourses.ui.LocalAppContainer.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val status by c.sync.status.collectAsStateWithLifecycle()
    val running = status == fr.monbudgetcourses.sync.SyncStatus.Running
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "sync")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = -360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)),
        label = "angle",
    )
    IconButton(onClick = {
        if (!running) scope.launch { if (c.sync.isConfigured()) c.sync.syncNow() else onNotConfigured() }
    }) {
        Icon(
            Icons.Rounded.Sync, contentDescription = "Synchroniser",
            modifier = if (running) Modifier.graphicsLayer { rotationZ = angle } else Modifier,
        )
    }
}

/** Bannière discrète quand une nouvelle version est publiée. */
@Composable
private fun UpdateBanner(onOpen: () -> Unit) {
    val c = fr.monbudgetcourses.ui.LocalAppContainer.current
    val state by c.updates.state.collectAsStateWithLifecycle()
    val release = (state as? fr.monbudgetcourses.update.UpdateState.Available)?.release ?: return
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Version ${release.version} disponible", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Touchez pour mettre à jour l'application", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text("Mettre à jour", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}
