package fr.monbudgetcourses.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.sync.GitHubConfig
import fr.monbudgetcourses.sync.SyncStatus
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.BackTopBar
import fr.monbudgetcourses.ui.components.InfoBanner
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

/** Configuration de la synchronisation entre appareils via un fichier dans un dépôt GitHub privé. */
@Composable
fun SyncScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status = LocalStatusColors.current
    val config by c.sync.settingsFlow.collectAsState(initial = null)
    val syncStatus by c.sync.status.collectAsState()

    var repository by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var branch by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf(GitHubConfig.DEFAULT_FOLDER) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(config) {
        val cfg = config ?: return@LaunchedEffect
        if (!loaded) {
            repository = cfg.repository; branch = cfg.branch; folder = cfg.folder; loaded = true
        }
    }
    val cfg = config
    val repoValid = GitHubConfig.parseRepository(repository) != null
    val hasToken = cfg?.encryptedToken != null
    val canSave = repoValid && (hasToken || token.isNotBlank())

    suspend fun save() {
        c.sync.saveConfig(repository, branch, folder, token.takeIf { it.isNotBlank() })
        token = ""
    }

    Scaffold(topBar = { BackTopBar("Synchronisation", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Tes appareils partagent un fichier dans un dépôt GitHub privé. « Synchroniser » envoie tes " +
                        "nouveautés et récupère celles des autres appareils ; en cas de modification des deux côtés, " +
                        "la plus récente est conservée et les suppressions sont propagées.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // État
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (syncStatus) {
                            SyncStatus.Running -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            else -> Icon(
                                if (cfg?.lastOk == false) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, null,
                                tint = if (cfg?.lastOk == false) status.exceeded else if (cfg?.lastSyncAt != null) status.ok else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when {
                                    syncStatus == SyncStatus.Running -> "Synchronisation en cours…"
                                    cfg?.lastSyncAt != null -> {
                                        val dt = Periods.toLocalDateTime(cfg.lastSyncAt)
                                        "Dernière synchronisation : ${DateFormats.relativeDay(dt.toLocalDate())} à ${DateFormats.time(dt.toLocalTime())}"
                                    }
                                    else -> "Jamais synchronisé"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            cfg?.lastMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { scope.launch { if (canSave) save(); c.sync.syncNow() } },
                        enabled = canSave && syncStatus != SyncStatus.Running,
                        modifier = Modifier.fillMaxWidth().height(50.dp), shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(Icons.Rounded.Sync, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Synchroniser maintenant")
                    }
                }
            }
            // Configuration
            item { GroupTitle("Dépôt GitHub") }
            item {
                AppCard {
                    OutlinedTextField(
                        value = repository, onValueChange = { repository = it.trim(); testResult = null },
                        label = { Text("Dépôt privé") }, placeholder = { Text("proprietaire/depot") },
                        isError = repository.isNotBlank() && !repoValid,
                        supportingText = { Text(if (repository.isNotBlank() && !repoValid) "Format attendu : proprietaire/depot ou l'adresse du dépôt" else "Le même sur tous tes appareils") },
                        singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = token, onValueChange = { token = it.trim(); testResult = null },
                        label = { Text("Jeton d'accès GitHub") },
                        placeholder = { Text(if (hasToken) "Jeton enregistré (chiffré)" else "github_pat_…") },
                        leadingIcon = { Icon(Icons.Rounded.Key, null) },
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Afficher le jeton")
                            }
                        },
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        supportingText = { Text(if (hasToken) "Laisser vide pour garder le jeton enregistré" else "Stocké chiffré sur ce téléphone, envoyé uniquement à GitHub") },
                        singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = branch, onValueChange = { branch = it.trim() }, label = { Text("Branche") },
                            placeholder = { Text("par défaut") }, singleLine = true, shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = folder, onValueChange = { folder = it.trim() }, label = { Text("Dossier") },
                            singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    save(); messenger.show("Configuration enregistrée")
                                }
                            },
                            enabled = canSave, modifier = Modifier.weight(1f),
                        ) { Text("Enregistrer") }
                        OutlinedButton(
                            onClick = {
                                testing = true; testResult = null
                                scope.launch {
                                    save()
                                    val r = c.sync.testConnection()
                                    testResult = r.isSuccess to (r.getOrNull() ?: r.exceptionOrNull()?.message ?: "Échec")
                                    testing = false
                                }
                            },
                            enabled = canSave && !testing, modifier = Modifier.weight(1f),
                        ) {
                            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Tester")
                        }
                    }
                    testResult?.let { (ok, msg) ->
                        Spacer(Modifier.height(10.dp))
                        InfoBanner(
                            msg, if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            if (ok) status.ok else status.exceeded, if (ok) status.okContainer else status.exceededContainer,
                        )
                    }
                    if (hasToken) {
                        TextButton(onClick = { scope.launch { c.sync.forgetToken(); messenger.show("Jeton supprimé de ce téléphone") } }) {
                            Text("Oublier le jeton", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            // Aide
            item { GroupTitle("Mise en place (une seule fois)") }
            item {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainer) {
                    val steps = listOf(
                        "Sur github.com, crée un dépôt **privé** (par exemple « mes-courses-sync »). Il peut rester vide.",
                        "Profil › Settings › Developer settings › Personal access tokens › Fine-grained tokens › Generate new token.",
                        "« Repository access » : Only select repositories › ton dépôt privé. « Permissions » : Contents › Read and write. Choisis une date d'expiration.",
                        "Copie le jeton, colle-le ici avec le nom du dépôt, puis « Tester ».",
                        "Fais la même configuration sur chaque appareil, puis touche « Synchroniser » sur chacun.",
                    )
                    steps.forEachIndexed { i, s ->
                        Row(Modifier.padding(vertical = 4.dp)) {
                            Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(22.dp))
                            Text(s.replace("**", ""), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "L'application refuse les dépôts publics. Le fichier contient tes dépenses, listes et tickets ; " +
                                "les photos sont envoyées dans le dossier « tickets ». Le jeton ne donne accès qu'au dépôt choisi.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
