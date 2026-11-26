package fr.monbudgetcourses.ui.scanner

import android.graphics.Bitmap
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * État partagé du parcours de scan (photo → recadrage → analyse → vérification).
 * Conservé en mémoire pendant le parcours uniquement.
 */
class ScanSession {
    /** Photo d'origine, avant recadrage. */
    @Volatile var source: Bitmap? = null

    /** Ticket à vérifier (nouveau scan, saisie manuelle ou modification d'un ticket existant). */
    val draft = MutableStateFlow<ReceiptDraft?>(null)

    fun clear() {
        source = null
        draft.value = null
    }
}
