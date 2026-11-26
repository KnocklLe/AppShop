package fr.monbudgetcourses.domain.receipt

import java.time.LocalDate
import java.time.LocalTime

/** Ligne de texte reconnue par l'OCR, avec sa position dans l'image (pixels). */
data class OcrLine(
    val text: String,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val confidence: Float? = null,
    val angle: Float = 0f,
) {
    val height: Float get() = bottom - top
    val centerY: Float get() = (top + bottom) / 2f
    val centerX: Float get() = (left + right) / 2f
    val hasGeometry: Boolean get() = bottom > top && right > left
}

/** Ligne logique du ticket (plusieurs blocs OCR fusionnés : libellé à gauche, prix à droite). */
data class ReceiptRow(val text: String, val confidence: Float? = null)

enum class ReceiptField { STORE, ADDRESS, DATE, TIME, ITEMS, TOTAL, PAID }

data class ParsedItem(
    val name: String,
    val quantityMilli: Long,
    val unitPriceCents: Long,
    val totalCents: Long,
    val isDiscount: Boolean = false,
    val uncertain: Boolean = false,
)

data class ParsedReceipt(
    val storeName: String?,
    val storeAddress: String?,
    val date: LocalDate?,
    val time: LocalTime?,
    val items: List<ParsedItem>,
    val subtotalCents: Long?,
    val totalHtCents: Long?,
    val totalTtcCents: Long?,
    val paidCents: Long?,
    /** Somme des remises détectées (valeur positive). */
    val discountCents: Long,
    val uncertainFields: Set<ReceiptField>,
    val warnings: List<String>,
    val rawText: String,
) {
    val itemsSumCents: Long get() = items.sumOf { it.totalCents }

    /** Montant à enregistrer comme dépense : le montant réellement payé en priorité. */
    val amountToRecordCents: Long? get() = paidCents ?: totalTtcCents ?: itemsSumCents.takeIf { items.isNotEmpty() && it > 0 }

    /** Le ticket est exploitable si un montant a pu être déterminé. */
    val isUsable: Boolean get() = (amountToRecordCents ?: 0) > 0

    companion object {
        fun empty(raw: String = "") = ParsedReceipt(
            null, null, null, null, emptyList(), null, null, null, null, 0,
            setOf(ReceiptField.STORE, ReceiptField.DATE, ReceiptField.TOTAL), emptyList(), raw
        )
    }
}
