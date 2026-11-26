package fr.monbudgetcourses.domain.receipt

import fr.monbudgetcourses.core.text.TextNormalizer
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** Données minimales d'une dépense déjà enregistrée, utilisées pour la détection des doublons. */
data class ExistingExpense(
    val expenseId: Long,
    val amountCents: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val storeName: String?,
    val isReceipt: Boolean,
    val imageHash: Long?,
    val label: String,
)

data class ReceiptCandidate(
    val amountCents: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val storeName: String?,
    val imageHash: Long?,
)

enum class DuplicateKind {
    /** Même photo ou même ticket (magasin, date, heure, montant) : quasi certain. */
    SAME_RECEIPT,
    /** Une dépense saisie autrement (achat rapide / liste) correspond au ticket : risque de double comptage. */
    SAME_PURCHASE,
}

data class DuplicateMatch(val existing: ExistingExpense, val kind: DuplicateKind)

/**
 * Évite d'enregistrer deux fois le même ticket, ou un ticket correspondant à un achat
 * déjà saisi via l'achat rapide ou une liste de courses.
 */
object DuplicateDetector {
    /** Distance de Hamming maximale entre deux empreintes d'image (dHash 64 bits). */
    private const val IMAGE_HASH_THRESHOLD = 6

    fun find(candidate: ReceiptCandidate, existing: List<ExistingExpense>): DuplicateMatch? {
        val store = candidate.storeName?.let { TextNormalizer.key(it) }
        var purchaseMatch: DuplicateMatch? = null
        for (e in existing) {
            if (candidate.imageHash != null && e.imageHash != null &&
                java.lang.Long.bitCount(candidate.imageHash xor e.imageHash) <= IMAGE_HASH_THRESHOLD
            ) return DuplicateMatch(e, DuplicateKind.SAME_RECEIPT)

            if (e.amountCents != candidate.amountCents || e.date != candidate.date) continue
            val otherStore = e.storeName?.let { TextNormalizer.key(it) }
            val storeCompatible = store == null || otherStore == null || store == otherStore ||
                store.contains(otherStore) || otherStore.contains(store)
            if (!storeCompatible) continue
            if (e.isReceipt) {
                val timeCompatible = candidate.time == null || e.time == null ||
                    abs(candidate.time.toSecondOfDay() - e.time.toSecondOfDay()) <= 120
                if (timeCompatible) return DuplicateMatch(e, DuplicateKind.SAME_RECEIPT)
            } else if (purchaseMatch == null) {
                purchaseMatch = DuplicateMatch(e, DuplicateKind.SAME_PURCHASE)
            }
        }
        return purchaseMatch
    }
}
