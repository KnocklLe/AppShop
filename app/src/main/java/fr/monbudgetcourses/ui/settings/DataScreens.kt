package fr.monbudgetcourses.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import fr.monbudgetcourses.data.backup.BackupSummary
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.scanner.BusyDialog
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private enum class ExportPeriod(val label: String) { MONTH("Ce mois"), LAST_MONTH("Mois dernier"), YEAR("Cette année"), ALL("Tout") }

@Composable
fun DataBackupScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(ExportPeriod.MONTH) }
    var busy by remember { mutableStateOf<String?>(null) }
    var restoreCandidate by remember { mutableStateOf<Pair<Uri, BackupSummary>?>(null) }
    val stamp = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd").format(LocalDate.now()) }

    fun range(): TimeRange? {
        val ym = YearMonth.now()
        return when (period) {
            ExportPeriod.MONTH -> Periods.monthRange(ym)
            ExportPeriod.LAST_MONTH -> Periods.monthRange(ym.minusMonths(1))
            ExportPeriod.YEAR -> Periods.yearRange(ym.year)
            ExportPeriod.ALL -> null
        }
    }

    fun run(label: String, block: suspend () -> String) {
        busy = label
        scope.launch {
            val msg = runCatching { block() }.getOrElse { "Échec : ${it.message ?: "erreur inconnue"}" }
            busy = null
            messenger.show(msg)
        }
    }

    val csvExpenses = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) run("Export en cours…") { "${c.exports.exportExpensesCsv(uri, range())} dépenses exportées" }
    }
    val csvItems = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) run("Export en cours…") { "${c.exports.exportItemsCsv(uri, range())} articles exportés" }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) run("Création du rapport…") {
            val r = range() ?: Periods.range(LocalDate.of(2000, 1, 1), LocalDate.now())
            val title = when (period) {
                ExportPeriod.MONTH -> "Rapport de ${DateFormats.monthYear(YearMonth.now()).lowercase()}"
                ExportPeriod.LAST_MONTH -> "Rapport de ${DateFormats.monthYear(YearMonth.now().minusMonths(1)).lowercase()}"
                ExportPeriod.YEAR -> "Rapport de l'année ${LocalDate.now().year}"
                ExportPeriod.ALL -> "Rapport complet des dépenses"
            }
            "Rapport PDF créé (${c.exports.exportPdf(uri, r, title)} dépenses)"
        }
    }
    val zipTickets = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run("Export des tickets…") { "${c.exports.exportReceiptsZip(uri)} tickets exportés" }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run("Sauvegarde en cours…") {
            val s = c.backup.backup(uri)
            "Sauvegarde créée : ${s.expenses} dépenses, ${s.lists} listes, ${s.images} photos"
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = "Lecture de la sauvegarde…"
            scope.launch {
                runCatching { c.backup.inspect(uri) }
                    .onSuccess { restoreCandidate = uri to it }
                    .onFailure { messenger.show(it.message ?: "Fichier de sauvegarde invalide") }
                busy = null
            }
        }
    }

    Scaffold(topBar = { BackTopBar("Export et sauvegardes", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { GroupTitle("Exporter") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportPeriod.entries.forEach { p -> FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label) }) }
                }
            }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    SettingRow(Icons.Rounded.TableChart, "Dépenses (CSV)", "Compatible Excel / LibreOffice / Google Sheets") { csvExpenses.launch("depenses_$stamp.csv") }
                    SettingRow(Icons.Rounded.ViewList, "Articles détaillés (CSV)", "Une ligne par produit acheté") { csvItems.launch("articles_$stamp.csv") }
                    SettingRow(Icons.Rounded.PictureAsPdf, "Rapport PDF", "Synthèse, catégories, magasins, détail") { pdf.launch("rapport_courses_$stamp.pdf") }
                    SettingRow(Icons.AutoMirrored.Rounded.ReceiptLong, "Tickets et photos (ZIP)", "Toutes les photos de tickets + récapitulatif") { zipTickets.launch("tickets_$stamp.zip") }
                }
            }
            item { GroupTitle("Sauvegarde") }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    SettingRow(Icons.Rounded.Backup, "Créer une sauvegarde complète", "Données, réglages et photos dans un fichier .zip") { backup.launch("sauvegarde_mon_budget_courses_$stamp.zip") }
                    SettingRow(Icons.Rounded.Restore, "Restaurer une sauvegarde", "Remplace les données actuelles") { restore.launch(arrayOf("application/zip", "application/octet-stream")) }
                }
            }
            item {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainer) {
                    InfoLine(Icons.Rounded.CloudUpload, "Copie en ligne (facultative)", "Lors de la sauvegarde, choisis Google Drive (ou un autre service installé) dans le sélecteur de fichiers. Pour partager tes données entre plusieurs appareils, utilise plutôt Paramètres › Synchronisation.")
                    Spacer(Modifier.height(12.dp))
                    InfoLine(Icons.Rounded.OfflinePin, "Sauvegarde automatique Android", "Si la sauvegarde Google est activée sur le téléphone, la base de données et les réglages (sans les photos) sont sauvegardés et chiffrés par Android.")
                    Spacer(Modifier.height(12.dp))
                    InfoLine(Icons.Rounded.Lock, "Fichiers exportés", "Les exports contiennent tes données personnelles : conserve-les en lieu sûr.")
                }
            }
        }
    }

    busy?.let { BusyDialog(it) }
    restoreCandidate?.let { (uri, sum) ->
        AlertDialog(
            onDismissRequest = { restoreCandidate = null },
            title = { Text("Restaurer cette sauvegarde ?") },
            text = { Text("Elle contient ${sum.expenses} dépenses, ${sum.lists} listes et ${sum.receipts} tickets. Toutes les données actuelles de l'application seront remplacées.") },
            confirmButton = {
                TextButton(onClick = {
                    restoreCandidate = null
                    run("Restauration en cours…") {
                        val s = c.backup.restore(uri)
                        c.scheduler.apply(c.settings.current())
                        "Sauvegarde restaurée : ${s.expenses} dépenses, ${s.images} photos"
                    }
                }) { Text("Restaurer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { restoreCandidate = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun InfoLine(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    Row {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.padding(start = 12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Scaffold(topBar = { BackTopBar("Confidentialité", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val sections = listOf(
                "Tes données restent sur ton téléphone" to "Dépenses, listes, tickets et photos sont enregistrés uniquement dans le stockage privé de l'application, protégé par le chiffrement d'Android. Aucun compte n'est nécessaire.",
                "Internet uniquement pour la synchronisation" to "Sans synchronisation configurée, rien ne quitte le téléphone : aucune publicité, aucun traceur. Si tu actives la synchronisation, tes données sont envoyées uniquement à ton propre dépôt GitHub privé, quand tu touches « Synchroniser ».",
                "Mises à jour" to "La recherche de mise à jour lit seulement la page publique des versions de l'application sur GitHub : aucune donnée personnelle n'est envoyée. Elle est désactivable dans Paramètres › Mettre à jour. L'installation est toujours confirmée par toi dans l'installateur d'Android.",
                "Synchronisation GitHub" to "Le jeton d'accès est chiffré par le Keystore Android. L'application refuse les dépôts publics. Le fichier sync.json et les photos de tickets sont stockés dans le dossier choisi de ton dépôt ; tu peux les supprimer à tout moment sur github.com.",
                "Reconnaissance des tickets sur l'appareil" to "La lecture des tickets (OCR) est réalisée localement par le moteur ML Kit intégré à l'application. Le scanner de documents est fourni par les services Google du téléphone et renvoie seulement l'image à l'application.",
                "Photos des tickets" to "Les photos sont copiées dans un dossier privé de l'application, invisible depuis la galerie et les autres applications. Les supprimer d'une dépense efface aussi la photo.",
                "Autorisations" to "Notifications : uniquement pour les alertes et rappels que tu actives. Aucune autorisation caméra ou stockage n'est demandée : l'appareil photo et la galerie passent par les outils sécurisés d'Android.",
                "Sauvegardes et exports" to "Les fichiers ne sont créés que lorsque tu le demandes, à l'emplacement que tu choisis (stockage, Google Drive…). La sauvegarde automatique Android, si elle est activée, exclut les photos.",
                "Suppression" to "Paramètres › Supprimer toutes les données efface définitivement l'ensemble des informations de l'application. Désinstaller l'application a le même effet.",
            )
            sections.forEach { (title, text) ->
                item {
                    AppCard {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
