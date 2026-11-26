package fr.monbudgetcourses.ui.scanner

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.ocr.ImageProcessing
import fr.monbudgetcourses.ui.LocalAppContainer
import fr.monbudgetcourses.ui.components.BackTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class Handle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

/** Recadrage, rotation et amélioration de la lisibilité avant analyse. */
@Composable
fun CropScreen(onBack: () -> Unit, onAnalyzed: () -> Unit) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val processor = remember { ScanProcessor(container) }
    var bitmap by remember { mutableStateOf(container.scanSession.source) }
    var crop by remember { mutableStateOf(Rect(0.03f, 0.03f, 0.97f, 0.97f)) }
    var enhance by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(bitmap) { if (bitmap == null) onBack() }
    val b = bitmap ?: return
    val image = remember(b) { b.asImageBitmap() }

    Scaffold(
        topBar = { BackTopBar("Recadrer le ticket", onBack) },
        containerColor = Color(0xFF101512),
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                val r = withContext(Dispatchers.Default) { ImageProcessing.rotate(b, 90) }
                                container.scanSession.source = r
                                bitmap = r
                                crop = Rect(1 - crop.bottom, crop.left, 1 - crop.top, crop.right)
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Pivoter")
                        }
                        OutlinedButton(onClick = { crop = Rect(0f, 0f, 1f, 1f) }) {
                            Icon(Icons.Rounded.CropFree, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tout")
                        }
                        FilterChip(
                            selected = enhance, onClick = { enhance = !enhance },
                            label = { Text("Lisibilité") },
                            leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                    }
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                val cropped = withContext(Dispatchers.Default) {
                                    ImageProcessing.crop(b, RectF(crop.left, crop.top, crop.right, crop.bottom))
                                }
                                container.scanSession.draft.value = processor.analyze(cropped, enhance)
                                busy = false
                                onAnalyzed()
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
                    ) { Text("Analyser le ticket") }
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(20.dp), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            val boxW = with(density) { maxWidth.toPx() }
            val boxH = with(density) { maxHeight.toPx() }
            val ratio = b.width.toFloat() / b.height
            val (imgW, imgH) = if (boxW / boxH > ratio) boxH * ratio to boxH else boxW to boxW / ratio
            val grayscale = remember { ColorMatrix().apply { setToSaturation(0f) } }
            Box(Modifier.size(with(density) { imgW.toDp() }, with(density) { imgH.toDp() })) {
                Image(
                    image, contentDescription = "Photo du ticket", contentScale = ContentScale.FillBounds,
                    colorFilter = if (enhance) ColorFilter.colorMatrix(grayscale) else null,
                    modifier = Modifier.fillMaxSize(),
                )
                var active by remember { mutableStateOf<Handle?>(null) }
                Canvas(
                    Modifier.fillMaxSize().pointerInput(imgW, imgH) {
                        val touch = 36.dp.toPx()
                        detectDragGestures(
                            onDragStart = { p ->
                                val r = Rect(crop.left * imgW, crop.top * imgH, crop.right * imgW, crop.bottom * imgH)
                                active = when {
                                    (p - r.topLeft).getDistance() < touch -> Handle.TOP_LEFT
                                    (p - r.topRight).getDistance() < touch -> Handle.TOP_RIGHT
                                    (p - r.bottomLeft).getDistance() < touch -> Handle.BOTTOM_LEFT
                                    (p - r.bottomRight).getDistance() < touch -> Handle.BOTTOM_RIGHT
                                    r.contains(p) -> Handle.MOVE
                                    else -> null
                                }
                            },
                            onDragEnd = { active = null },
                            onDragCancel = { active = null },
                            onDrag = { change, d ->
                                change.consume()
                                val dx = d.x / imgW
                                val dy = d.y / imgH
                                val min = 0.12f
                                crop = when (active) {
                                    Handle.TOP_LEFT -> crop.copy(left = (crop.left + dx).coerceIn(0f, crop.right - min), top = (crop.top + dy).coerceIn(0f, crop.bottom - min))
                                    Handle.TOP_RIGHT -> crop.copy(right = (crop.right + dx).coerceIn(crop.left + min, 1f), top = (crop.top + dy).coerceIn(0f, crop.bottom - min))
                                    Handle.BOTTOM_LEFT -> crop.copy(left = (crop.left + dx).coerceIn(0f, crop.right - min), bottom = (crop.bottom + dy).coerceIn(crop.top + min, 1f))
                                    Handle.BOTTOM_RIGHT -> crop.copy(right = (crop.right + dx).coerceIn(crop.left + min, 1f), bottom = (crop.bottom + dy).coerceIn(crop.top + min, 1f))
                                    Handle.MOVE -> {
                                        val w = crop.width; val h = crop.height
                                        val l = (crop.left + dx).coerceIn(0f, 1f - w)
                                        val t = (crop.top + dy).coerceIn(0f, 1f - h)
                                        Rect(l, t, l + w, t + h)
                                    }
                                    null -> crop
                                }
                            },
                        )
                    }
                ) {
                    val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
                    clipRect(r.left, r.top, r.right, r.bottom, clipOp = ClipOp.Difference) {
                        drawRect(Color.Black.copy(alpha = 0.55f))
                    }
                    drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
                    // Repères de tiers
                    for (i in 1..2) {
                        val x = r.left + r.width * i / 3
                        val y = r.top + r.height * i / 3
                        drawLine(Color.White.copy(alpha = 0.35f), Offset(x, r.top), Offset(x, r.bottom), 1f)
                        drawLine(Color.White.copy(alpha = 0.35f), Offset(r.left, y), Offset(r.right, y), 1f)
                    }
                    val hs = 22.dp.toPx()
                    val sw = 4.dp.toPx()
                    listOf(r.topLeft to Offset(1f, 1f), r.topRight to Offset(-1f, 1f), r.bottomLeft to Offset(1f, -1f), r.bottomRight to Offset(-1f, -1f)).forEach { (p, dir) ->
                        drawLine(Color(0xFF4ADE80), p, Offset(p.x + hs * dir.x, p.y), sw)
                        drawLine(Color(0xFF4ADE80), p, Offset(p.x, p.y + hs * dir.y), sw)
                    }
                }
            }
        }
    }
    if (busy) BusyDialog("Analyse du ticket…")
}
