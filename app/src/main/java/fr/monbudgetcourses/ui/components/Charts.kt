package fr.monbudgetcourses.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.monbudgetcourses.core.money.Money
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

data class BarDatum(val label: String, val value: Long, val emphasized: Boolean = false)

/** Histogramme interactif (toucher une barre affiche son montant). */
@Composable
fun BarChart(
    data: List<BarDatum>,
    modifier: Modifier = Modifier,
    budgetLine: Long? = null,
    height: Dp = 190.dp,
    barColor: Color = MaterialTheme.colorScheme.primary,
    selectedIndex: Int? = null,
    onSelect: ((Int) -> Unit)? = null,
) {
    if (data.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val valueColor = MaterialTheme.colorScheme.onSurface
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val warning = fr.monbudgetcourses.ui.theme.LocalStatusColors.current.warning
    var selected by remember(data.size) { mutableIntStateOf(selectedIndex ?: data.indexOfLast { it.emphasized }.takeIf { it >= 0 } ?: data.lastIndex) }
    val anim = remember { Animatable(0f) }
    LaunchedEffect(data) { anim.snapTo(0f); anim.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    val labelStyle = TextStyle(fontSize = 11.sp, color = labelColor)
    val valueStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = valueColor)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(data) {
                detectTapGestures { o ->
                    val slot = size.width / data.size.toFloat()
                    val i = (o.x / slot).toInt().coerceIn(0, data.lastIndex)
                    selected = i
                    onSelect?.invoke(i)
                }
            }
    ) {
        val top = 26.dp.toPx()
        val bottom = 22.dp.toPx()
        val chartH = size.height - top - bottom
        val maxV = max(data.maxOf { it.value }, budgetLine ?: 0).coerceAtLeast(1) * 1.08f
        val slot = size.width / data.size
        val barW = (slot * 0.56f).coerceAtMost(38.dp.toPx())

        // Grille légère
        for (g in 1..3) {
            val y = top + chartH * (1 - g / 3f)
            drawLine(gridColor.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }

        data.forEachIndexed { i, d ->
            val h = (d.value / maxV) * chartH * anim.value
            val x = slot * i + (slot - barW) / 2
            val isSel = i == selected
            val color = when {
                isSel -> barColor
                d.emphasized -> barColor.copy(alpha = 0.7f)
                else -> barColor.copy(alpha = 0.28f)
            }
            if (d.value > 0) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, top + chartH - h),
                    size = Size(barW, h.coerceAtLeast(3.dp.toPx())),
                    cornerRadius = CornerRadius(minOf(barW / 2, 9.dp.toPx())),
                )
            } else {
                drawRoundRect(gridColor.copy(alpha = 0.5f), Offset(x, top + chartH - 3.dp.toPx()), Size(barW, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
            }
            val lbl = measurer.measure(d.label, labelStyle.copy(fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal, color = if (isSel) valueColor else labelColor))
            drawText(lbl, topLeft = Offset(slot * i + (slot - lbl.size.width) / 2, size.height - bottom + 5.dp.toPx()))
            if (isSel) {
                val v = measurer.measure(Money.formatShort(d.value), valueStyle)
                val vx = (slot * i + (slot - v.size.width) / 2).coerceIn(0f, size.width - v.size.width)
                val vy = (top + chartH - h - v.size.height - 4.dp.toPx()).coerceAtLeast(0f)
                drawText(v, topLeft = Offset(vx, vy))
            }
        }

        budgetLine?.takeIf { it > 0 }?.let { b ->
            val y = top + chartH - (b / maxV) * chartH
            drawLine(
                warning, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)), cap = StrokeCap.Round,
            )
        }
    }
}

data class DonutSlice(val value: Long, val color: Color, val label: String)

/** Graphique en anneau interactif (toucher un segment le met en évidence). */
@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    thickness: Dp = 26.dp,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    center: @Composable () -> Unit,
) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(slices) { anim.snapTo(0f); anim.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .size(size)
                .pointerInput(slices) {
                    detectTapGestures { o ->
                        val cx = this.size.width / 2f
                        val cy = this.size.height / 2f
                        val dist = hypot(o.x - cx, o.y - cy)
                        val outer = this.size.width / 2f
                        if (dist < outer - thickness.toPx() * 1.6f || dist > outer) { onSelect(null); return@detectTapGestures }
                        var angle = Math.toDegrees(atan2((o.y - cy).toDouble(), (o.x - cx).toDouble())).toFloat() + 90f
                        if (angle < 0) angle += 360f
                        var acc = 0f
                        slices.forEachIndexed { i, s ->
                            val sweep = s.value.toFloat() / total * 360f
                            if (angle >= acc && angle < acc + sweep) { onSelect(if (selected == i) null else i); return@detectTapGestures }
                            acc += sweep
                        }
                    }
                }
        ) {
            val stroke = thickness.toPx()
            val inset = stroke / 2 + 4.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            var start = -90f
            val gap = if (slices.count { it.value > 0 } > 1) 1.6f else 0f
            slices.forEachIndexed { i, s ->
                val sweep = s.value.toFloat() / total * 360f * anim.value
                if (sweep > 0f) {
                    val isSel = selected == i
                    val w = if (isSel) stroke * 1.28f else stroke
                    drawArc(
                        color = if (selected == null || isSel) s.color else s.color.copy(alpha = 0.35f),
                        startAngle = start + gap / 2, sweepAngle = (sweep - gap).coerceAtLeast(0.5f), useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize, style = Stroke(w, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
        center()
    }
}

/**
 * Courbe des dépenses cumulées sur la période, avec la ligne du budget et le rythme idéal.
 */
@Composable
fun CumulativeChart(
    daily: List<Long>,
    budget: Long?,
    modifier: Modifier = Modifier,
    lastIndex: Int = daily.lastIndex,
    height: Dp = 170.dp,
    labels: (Int) -> String,
) {
    if (daily.isEmpty()) return
    val cumulative = remember(daily) { daily.runningFold(0L) { a, b -> a + b }.drop(1) }
    val measurer = rememberTextMeasurer()
    val line = MaterialTheme.colorScheme.primary
    val status = fr.monbudgetcourses.ui.theme.LocalStatusColors.current
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    var touched by remember(daily) { mutableStateOf<Int?>(null) }
    val anim = remember { Animatable(0f) }
    LaunchedEffect(daily) { anim.snapTo(0f); anim.animateTo(1f, tween(800)) }
    val shown = lastIndex.coerceIn(0, daily.lastIndex)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(daily) {
                detectTapGestures { o ->
                    val step = size.width / (daily.size - 1).coerceAtLeast(1).toFloat()
                    touched = (o.x / step).toInt().coerceIn(0, shown)
                }
            }
    ) {
        val top = 24.dp.toPx()
        val bottom = 20.dp.toPx()
        val h = size.height - top - bottom
        val maxV = max(cumulative.getOrElse(shown) { 0 }, budget ?: 0).coerceAtLeast(1) * 1.1f
        val step = size.width / (daily.size - 1).coerceAtLeast(1)
        fun yOf(v: Long) = top + h - v / maxV * h

        drawLine(grid.copy(alpha = 0.5f), Offset(0f, top + h), Offset(size.width, top + h), 1f)
        budget?.takeIf { it > 0 }?.let { b ->
            drawLine(status.warning, Offset(0f, yOf(b)), Offset(size.width, yOf(b)), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            drawLine(grid, Offset(0f, top + h), Offset(size.width, yOf(b)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
        }

        val n = ((shown + 1) * anim.value).toInt().coerceIn(1, shown + 1)
        val path = Path()
        val fill = Path()
        for (i in 0 until n) {
            val x = step * i
            val y = yOf(cumulative[i])
            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, top + h); fill.lineTo(x, y) } else { path.lineTo(x, y); fill.lineTo(x, y) }
        }
        fill.lineTo(step * (n - 1), top + h)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), line.copy(alpha = 0.02f)), startY = top, endY = top + h))
        drawPath(path, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

        val idx = touched ?: (n - 1)
        val px = step * idx
        val py = yOf(cumulative[idx])
        drawCircle(line, 6.dp.toPx(), Offset(px, py))
        drawCircle(Color.White, 3.dp.toPx(), Offset(px, py))
        val tl = measurer.measure("${labels(idx)} · ${Money.formatShort(cumulative[idx])}", TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = textColor))
        drawText(tl, topLeft = Offset((px - tl.size.width / 2).coerceIn(0f, size.width - tl.size.width), (py - tl.size.height - 8.dp.toPx()).coerceAtLeast(0f)))

        listOf(0, daily.lastIndex / 2, daily.lastIndex).distinct().forEach { i ->
            val l = measurer.measure(labels(i), TextStyle(fontSize = 11.sp, color = labelColor))
            drawText(l, topLeft = Offset((step * i - l.size.width / 2).coerceIn(0f, size.width - l.size.width), size.height - bottom + 4.dp.toPx()))
        }
    }
}

/** Ligne de classement avec barre proportionnelle (magasins, catégories). */
@Composable
fun RankRow(label: String, value: String, fraction: Float, color: Color, modifier: Modifier = Modifier, caption: String? = null, leading: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String, value: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
