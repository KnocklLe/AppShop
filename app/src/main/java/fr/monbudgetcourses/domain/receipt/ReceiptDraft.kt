package fr.monbudgetcourses.domain.receipt

import java.time.LocalDate
import java.time.LocalTime

/** Article en cours de vérification avant validation du ticket. */
data class DraftItem(
    val uid: Long,
    val name: String,
    val categoryId: Long?,
    val quantityMilli: Long,
    val unitPriceCents: Long,
    val totalCents: Long,
    val isDiscount: Boolean = false,
    val uncertain: Boolean = false,
)

/** Ticket en cours de vérification (issu de l'OCR ou d'un ticket existant en modification). */
data class ReceiptDraft(
    /** Renseigné quand on modifie un ticket déjà enregistré. */
    val expenseId: Long? = null,
    val imageFile: String? = null,
    val imageHash: Long? = null,
    val storeName: String = "",
    val storeAddress: String = "",
    val date: LocalDate = LocalDate.now(),
    val time: LocalTime? = null,
    val items: List<DraftItem> = emptyList(),
    val totalHtCents: Long? = null,
    val totalTtcCents: Long? = null,
    val paidCents: Long? = null,
    val categoryId: Long? = null,
    val note: String = "",
    val uncertain: Set<ReceiptField> = emptySet(),
    val warnings: List<String> = emptyList(),
    val rawText: String = "",
    /** L'analyse n'a pas permis d'extraire un montant. */
    val ocrFailed: Boolean = false,
) {
    val itemsSumCents: Long get() = items.sumOf { it.totalCents }
    val discountCents: Long get() = -items.filter { it.isDiscount || it.totalCents < 0 }.sumOf { it.totalCents }

    /** Montant enregistré comme dépense : payé, sinon total TTC, sinon somme des articles. */
    val amountCents: Long get() = paidCents ?: totalTtcCents ?: itemsSumCents

    /** Écart entre la somme des articles et le total du ticket (null si non comparable). */
    val mismatchCents: Long?
        get() {
            val total = totalTtcCents ?: return null
            if (items.isEmpty()) return null
            val diff = itemsSumCents - total
            return if (kotlin.math.abs(diff) > 1) diff else null
        }
}
