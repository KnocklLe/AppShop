package fr.monbudgetcourses.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.domain.analytics.AssistantReport
import fr.monbudgetcourses.domain.analytics.InsightTone
import fr.monbudgetcourses.domain.analytics.InsightsEngine
import fr.monbudgetcourses.domain.analytics.InsightsInput
import fr.monbudgetcourses.ui.appViewModel
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.EmptyState
import fr.monbudgetcourses.ui.components.KpiTile
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class AssistantViewModel(c: AppContainer) : ViewModel() {
    val report: StateFlow<AssistantReport?> = combine(c.expenses.observeAll(), c.categories.observeAll(), c.settings.settings) { all, cats, s ->
        InsightsEngine.analyze(
            InsightsInput(
                entries = all.map { it.toSpendEntry() }, today = Periods.today(),
                monthlyBudgetCents = s.monthlyBudgetCents, weeklyBudgetCents = s.weeklyBudgetCents,
                categoryNames = cats.associate { it.id to it.name },
                categoryBudgets = cats.mapNotNull { cat -> cat.monthlyBudgetCents?.let { cat.id to it } }.toMap(),
            )
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Assistant d'économies : conseils calculés uniquement à partir des dépenses enregistrées. */
@Composable
fun AssistantScreen(onBack: () -> Unit) {
    val vm = appViewModel { AssistantViewModel(it) }
    val r by vm.report.collectAsStateWithLifecycle()
    val status = LocalStatusColors.current

    Scaffold(topBar = { BackTopBar("Assistant d'économies", onBack) }) { padding ->
        val report = r ?: return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Analyse basée uniquement sur tes ${report.basedOnEntries} dépense${if (report.basedOnEntries > 1) "s" else ""} enregistrée${if (report.basedOnEntries > 1) "s" else ""}. Rien n'est estimé à partir de données extérieures.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!report.hasEnoughData) {
                item {
                    AppCard {
                        EmptyState(
                            Icons.Rounded.Lightbulb, "Pas encore assez de données",
                            "Enregistre quelques dépenses (achats rapides, listes ou tickets) : l'assistant comparera tes mois, repérera les hausses et te proposera des pistes d'économies.",
                        )
                    }
                }
            } else {
                item {
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiTile(
                            "Prévoir pour tes prochaines courses", report.nextTripEstimateCents?.let { Money.format(it) } ?: "—",
                            Icons.Rounded.ShoppingCart, Modifier.weight(1f),
                        )
                        KpiTile(
                            "Budget estimé pour le mois prochain", report.nextMonthEstimateCents?.let { Money.formatRounded(it) } ?: "—",
                            Icons.Rounded.CalendarMonth, Modifier.weight(1f), accent = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                report.monthProjectionCents?.let { p ->
                    item {
                        KpiTile("Projection de fin de mois au rythme actuel", Money.formatRounded(p), Icons.AutoMirrored.Rounded.TrendingUp, accent = status.warning)
                    }
                }
                if (report.insights.isEmpty()) {
                    item { AppCard { Text("Aucune variation notable : tes dépenses sont stables. Continue comme ça !", style = MaterialTheme.typography.bodyMedium) } }
                }
                items(report.insights) { insight ->
                    val (color, icon) = when (insight.tone) {
                        InsightTone.WARNING -> status.warning to Icons.Rounded.Warning
                        InsightTone.POSITIVE -> status.ok to Icons.Rounded.CheckCircle
                        InsightTone.INFO -> MaterialTheme.colorScheme.tertiary to Icons.Rounded.Info
                    }
                    AppCard {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(38.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(insight.title, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(insight.message, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
