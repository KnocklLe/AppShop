package fr.monbudgetcourses.ui.scanner

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.ocr.ImageProcessing
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.components.AppCard
import fr.monbudgetcourses.ui.components.RootTopBar
import fr.monbudgetcourses.ui.components.SectionHeader
import fr.monbudgetcourses.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ScannerScreen(
    autoStart: Boolean,
    onAutoStartConsumed: () -> Unit,
    onNeedCrop: () -> Unit,
    onReview: () -> Unit,
    onOpenWallet: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
) {
    val container = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val processor = remember { ScanProcessor(container) }
    var busy by remember { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val receipts by container.expenses.observeReceipts().collectAsState(initial = emptyList())

    fun handleImage(uri: Uri, alreadyCropped: Boolean) {
        busy = if (alreadyCropped) "Analyse du ticket…" else "Préparation de la photo…"
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                val b = runCatching { ImageProcessing.decode(context, uri) }.getOrNull()
                // La photo temporaire de l'appareil photo n'est plus nécessaire une fois décodée.
                if (uri.toString() == cameraUri) File(context.cacheDir, "camera").listFiles()?.forEach { it.delete() }
                b
            }
            if (bitmap == null) {
                busy = null
                messenger.show("Impossible de lire cette image")
                return@launch
            }
            container.scanSession.source = bitmap
            if (alreadyCropped) {
                val draft = processor.analyze(bitmap, enhance = false)
                container.scanSession.draft.value = draft
                busy = null
                onReview()
            } else {
                busy = null
                onNeedCrop()
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) handleImage(Uri.parse(u), alreadyCropped = false)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) handleImage(uri, alreadyCropped = false)
    }
    val scannerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val page = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.firstOrNull()
            if (page != null) handleImage(page.imageUri, alreadyCropped = true)
        }
    }

    fun openCamera() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraUri = uri.toString()
        runCatching { cameraLauncher.launch(uri) }.onFailure { messenger.show("Aucune application appareil photo disponible") }
    }

    fun openDocumentScanner() {
        val activity = context.findActivity() ?: return openCamera()
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { sender -> scannerLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            .addOnFailureListener {
                // Services Google indisponibles : repli sur l'appareil photo puis recadrage manuel.
                messenger.show("Scanner intelligent indisponible : utilisation de l'appareil photo")
                openCamera()
            }
    }

    LaunchedEffect(autoStart) {
        if (autoStart) { onAutoStartConsumed(); openDocumentScanner() }
    }

    Scaffold(topBar = { RootTopBar("Scanner un ticket") }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                val status = LocalStatusColors.current
                Surface(onClick = { openDocumentScanner() }, shape = MaterialTheme.shapes.extraLarge, color = Color.Transparent) {
                    Box(
                        Modifier.fillMaxWidth()
                            .background(Brush.linearGradient(listOf(status.heroStart, status.heroEnd)), MaterialTheme.shapes.extraLarge)
                            .padding(24.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Box(Modifier.size(76.dp).background(Color.White.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                            }
                            Spacer(Modifier.height(14.dp))
                            Text("Scanner un ticket de caisse", style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Détection automatique des bords, recadrage et amélioration de la lisibilité. Analyse 100 % sur le téléphone.",
                                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { openDocumentScanner() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = status.heroStart),
                                modifier = Modifier.height(50.dp),
                            ) { Text("Lancer le scanner") }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { openCamera() }, modifier = Modifier.weight(1f).height(56.dp), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Photo")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(56.dp), shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Galerie")
                    }
                }
            }
            item {
                TextButton(onClick = {
                    container.scanSession.source = null
                    container.scanSession.draft.value = processor.manualDraft()
                    onReview()
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Saisir un ticket manuellement")
                }
            }
            item {
                AppCard(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Pour une lecture fiable : pose le ticket à plat, bien éclairé, sans reflet, et cadre-le en entier. " +
                                "Tu pourras vérifier et corriger chaque information avant de valider.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item { SectionHeader("Derniers tickets", actionLabel = "Portefeuille", onAction = onOpenWallet) }
            if (receipts.isEmpty()) {
                item {
                    Text("Aucun ticket enregistré pour l'instant.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                item {
                    AppCard(contentPadding = PaddingValues(6.dp)) {
                        receipts.take(4).forEach { r ->
                            val e = r.expense ?: return@forEach
                            Surface(onClick = { onOpenReceipt(e.id) }, color = Color.Transparent, shape = MaterialTheme.shapes.medium) {
                                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ReceiptThumbnail(r.receipt.imageFile, Modifier.size(48.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(e.storeName ?: "Magasin inconnu", style = MaterialTheme.typography.bodyLarge)
                                        Text(DateFormats.relativeDay(Periods.toLocalDate(e.dateMillis)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(Money.format(e.amountCents), style = MaterialTheme.typography.titleSmall)
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = onOpenWallet, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Rounded.Wallet, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ouvrir le portefeuille de tickets (${receipts.size})")
                    }
                }
            }
        }
    }

    busy?.let { BusyDialog(it) }
}

@Composable
fun BusyDialog(message: String) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Spacer(Modifier.width(18.dp))
                Text(message, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
