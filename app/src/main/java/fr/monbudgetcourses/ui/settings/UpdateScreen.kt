package fr.monbudgetcourses.ui.settings

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.SimpleProgress
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import fr.monbudgetcourses.update.AppRelease
import fr.monbudgetcourses.update.UpdateState
import kotlinx.coroutines.launch

private fun sizeLabel(bytes: Long) = if (bytes <= 0) "" else "%.1f Mo".format(java.util.Locale.FRANCE, bytes / 1_048_576.0)

/** « Mettre à jour » : recherche d'une nouvelle version sur GitHub, téléchargement et installation. */
@Composable
fun UpdateScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val status = LocalStatusColors.current
    val manager = c.updates
    val state by manager.state.collectAsState()
    val autoCheck by c.settings.autoUpdateFlow.collectAsState(initial = true)
    var canInstall by remember { mutableStateOf(manager.updater.canInstall()) }

    // L'autorisation d'installer est accordée dans les réglages d'Android : on la relit au retour.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) canInstall = manager.updater.canInstall() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) { if (state == UpdateState.Idle || state == UpdateState.UpToDate || state is UpdateState.Failed) manager.check() }

    fun install(apk: java.io.File) {
        if (!manager.updater.canInstall()) {
            runCatching { context.startActivity(manager.updater.installPermissionIntent()) }
            return
        }
        try { context.startActivity(manager.updater.installIntent(apk)) }
        catch (_: ActivityNotFoundException) { messenger.show("Aucun installateur d'applications disponible") }
    }

    Scaffold(topBar = { BackTopBar("Mettre à jour", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Version installée", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(manager.currentVersion, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
            item {
                when (val s = state) {
                    UpdateState.Idle, UpdateState.Checking -> AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(14.dp))
                            Text("Recherche d'une nouvelle version…", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    UpdateState.UpToDate -> AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = status.ok)
                            Spacer(Modifier.width(12.dp))
                            Text("L'application est à jour.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { manager.check() }) {
                            Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Vérifier à nouveau")
                        }
                    }
                    is UpdateState.Available -> ReleaseCard(s.release) {
                        Button(onClick = { manager.download(s.release) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) {
                            Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp))
                            Text("Mettre à jour" + sizeLabel(s.release.sizeBytes).let { if (it.isEmpty()) "" else " ($it)" })
                        }
                    }
                    is UpdateState.Downloading -> ReleaseCard(s.release) {
                        Text("Téléchargement… ${(s.progress * 100).toInt()} %", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        SimpleProgress(s.progress, MaterialTheme.colorScheme.primary, height = 8.dp)
                    }
                    is UpdateState.ReadyToInstall -> ReleaseCard(s.release) {
                        LaunchedEffect(s.apk) { install(s.apk) }
                        if (!canInstall) {
                            Text(
                                "Android demande d'autoriser Mon Budget Courses à installer ses mises à jour : active « Autoriser cette source », puis reviens ici.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Button(onClick = { install(s.apk) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) {
                            Text(if (canInstall) "Installer la version ${s.release.version}" else "Autoriser l'installation")
                        }
                        Text(
                            "Tes données sont conservées : la mise à jour remplace seulement l'application.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    is UpdateState.Failed -> AppCard(color = status.exceededContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, null, tint = status.exceeded)
                            Spacer(Modifier.width(12.dp))
                            Text(s.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { s.release?.let { manager.download(it) } ?: manager.check() }) {
                            Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Réessayer")
                        }
                    }
                }
            }
            item {
                AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    ListItem(
                        headlineContent = { Text("Vérifier automatiquement") },
                        supportingContent = { Text("Une fois par jour à l'ouverture, et signaler les nouveautés sur l'accueil") },
                        trailingContent = {
                            Switch(checked = autoCheck, onCheckedChange = { v -> c.appScope.launch { c.settings.setAutoUpdateCheck(v) } })
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            item {
                Text(
                    "Les nouvelles versions sont publiées sur la page Releases du dépôt GitHub de l'application. " +
                        "Le fichier est vérifié (empreinte, nom et version) avant d'être confié à l'installateur d'Android, " +
                        "qui demande toujours ta confirmation et refuse une version qui ne viendrait pas du même développeur.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReleaseCard(release: AppRelease, actions: @Composable () -> Unit) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.NewReleases, null, tint = LocalStatusColors.current.ok)
            Spacer(Modifier.width(12.dp))
            Text("Version ${release.version} disponible", style = MaterialTheme.typography.titleMedium)
        }
        if (release.notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("Nouveautés", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(release.notes.replace("**", "").replace("\r", ""), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(14.dp))
        actions()
    }
}
