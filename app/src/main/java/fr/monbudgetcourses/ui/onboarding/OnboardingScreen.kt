package fr.monbudgetcourses.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.R
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.components.MoneyField
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

/** Première ouverture : présentation rapide et définition (facultative) du budget mensuel. */
@Composable
fun OnboardingScreen() {
    val c = LocalAppContainer.current
    val status = LocalStatusColors.current
    var budget by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    fun finish() {
        c.appScope.launch {
            Money.parse(budget)?.takeIf { it > 0 }?.let { c.settings.setMonthlyBudget(it) }
            c.settings.setOnboardingDone()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())
            .statusBarsPadding().navigationBarsPadding().imePadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.size(96.dp).background(Brush.linearGradient(listOf(status.heroStart, status.heroEnd)), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(132.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Mon Budget Courses", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text("Tes courses, ton budget, en un seul endroit.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            Feature(Icons.Rounded.Bolt, "Achat rapide", "Une dépense enregistrée en quelques secondes.")
            Feature(Icons.Rounded.DocumentScanner, "Scanner de tickets", "Photo du ticket : magasin, produits et total lus automatiquement, sur ton téléphone.")
            Feature(Icons.Rounded.Checklist, "Listes de courses", "Total calculé en direct, produits habituels réutilisables.")
            Feature(Icons.Rounded.Insights, "Budget et conseils", "Alertes à 80 %, statistiques et pistes d'économies.")
        }
        Spacer(Modifier.height(28.dp))
        Text("Quel est ton budget courses mensuel ?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        MoneyField(budget, { budget = it; error = false }, "Budget mensuel (facultatif)", Modifier.fillMaxWidth(), isError = error, supportingText = "Modifiable à tout moment dans Budget")
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (budget.isNotBlank() && (Money.parse(budget) ?: 0) <= 0) { error = true; return@Button }
                if (Build.VERSION.SDK_INT >= 33 && !c.notifier.canNotify()) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else finish()
            },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) { Text("Commencer", style = MaterialTheme.typography.titleMedium) }
        TextButton(onClick = { budget = ""; finish() }) { Text("Passer") }
        Text(
            "Les notifications servent uniquement aux alertes de budget que tu pourras régler dans les paramètres.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
