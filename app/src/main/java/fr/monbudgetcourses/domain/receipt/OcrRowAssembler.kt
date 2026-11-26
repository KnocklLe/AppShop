package fr.monbudgetcourses.domain.receipt

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reconstitue les lignes physiques d'un ticket à partir des lignes OCR.
 *
 * Les moteurs OCR séparent souvent la colonne des libellés et celle des prix en blocs
 * distincts. On regroupe donc les lignes dont les centres verticaux sont proches
 * (après correction de l'inclinaison de la photo), puis on les ordonne de gauche à droite.
 */
object OcrRowAssembler {

    fun assemble(lines: List<OcrLine>): List<ReceiptRow> {
        val usable = lines.filter { it.text.isNotBlank() }
        if (usable.isEmpty()) return emptyList()
        if (usable.any { !it.hasGeometry }) return usable.map { ReceiptRow(it.text.trim(), it.confidence) }

        // Correction de l'inclinaison : angle médian des lignes (en degrés, fourni par l'OCR).
        val angles = usable.map { it.angle }.sorted()
        val median = angles[angles.size / 2]
        val rad = Math.toRadians(-median.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        data class Item(val line: OcrLine, val cy: Float, val x: Float, val h: Float)

        val items = usable.map { l ->
            val cx = l.centerX
            val cy = l.centerY
            val ry = cx * sinA + cy * cosA
            val rx = cx * cosA - cy * sinA
            Item(l, ry, rx - (l.right - l.left) / 2f, l.height)
        }.sortedBy { it.cy }

        val heights = items.map { it.h }.sorted()
        val medianHeight = heights[heights.size / 2].coerceAtLeast(1f)

        val rows = mutableListOf<MutableList<Item>>()
        for (it in items) {
            val tolerance = maxOf(medianHeight, it.h) * 0.55f
            val target = rows.lastOrNull { row ->
                val rowCy = row.map { r -> r.cy }.average().toFloat()
                abs(rowCy - it.cy) <= tolerance && row.none { r -> overlapsHorizontally(r.line, it.line) }
            }
            if (target != null) target.add(it) else rows.add(mutableListOf(it))
        }

        return rows.map { row ->
            val sorted = row.sortedBy { it.x }
            val text = sorted.joinToString("   ") { it.line.text.trim() }
            val confs = sorted.mapNotNull { it.line.confidence }
            ReceiptRow(text, if (confs.isEmpty()) null else confs.min())
        }
    }

    private fun overlapsHorizontally(a: OcrLine, b: OcrLine): Boolean {
        val overlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
        return overlap > 0.3f * minOf(a.right - a.left, b.right - b.left)
    }
}
