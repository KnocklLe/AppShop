package fr.monbudgetcourses.ui.scanner

import android.graphics.Bitmap
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.ExpenseWithItems
import fr.monbudgetcourses.domain.receipt.DraftItem
import fr.monbudgetcourses.domain.receipt.ParsedReceipt
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import fr.monbudgetcourses.domain.receipt.ReceiptField
import fr.monbudgetcourses.domain.receipt.ReceiptParser
import fr.monbudgetcourses.ocr.ImageProcessing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong

private val uidGen = AtomicLong(1)
fun nextUid(): Long = uidGen.getAndIncrement()

/** Analyse OCR d'une photo de ticket et préparation du brouillon à vérifier. */
class ScanProcessor(private val c: AppContainer) {

    suspend fun analyze(bitmap: Bitmap, enhance: Boolean): ReceiptDraft = withContext(Dispatchers.Default) {
        val processed = if (enhance) ImageProcessing.enhance(bitmap) else bitmap
        var parsed = recognizeAndParse(processed)
        // Deuxième essai automatique avec l'image améliorée si la première lecture est inexploitable.
        if (!parsed.isUsable && !enhance) {
            val retry = recognizeAndParse(ImageProcessing.enhance(bitmap))
            if (retry.isUsable || retry.items.size > parsed.items.size) parsed = retry
        }
        val file = withContext(Dispatchers.IO) { c.images.save(processed) }
        toDraft(parsed, file, ImageProcessing.dHash(bitmap))
    }

    private suspend fun recognizeAndParse(bitmap: Bitmap): ParsedReceipt {
        val lines = try {
            c.recognizer.recognize(bitmap)
        } catch (e: Exception) {
            android.util.Log.w("MonBudgetOCR", "Échec de la reconnaissance de texte", e)
            emptyList()
        }
        return if (lines.isEmpty()) ParsedReceipt.empty() else ReceiptParser.parse(lines, Periods.today())
    }

    private suspend fun toDraft(p: ParsedReceipt, file: String?, hash: Long?): ReceiptDraft {
        val items = p.items.map { i ->
            DraftItem(
                uid = nextUid(), name = i.name,
                categoryId = if (i.isDiscount) null else c.products.categoryFor(i.name),
                quantityMilli = i.quantityMilli, unitPriceCents = i.unitPriceCents, totalCents = i.totalCents,
                isDiscount = i.isDiscount, uncertain = i.uncertain,
            )
        }
        return ReceiptDraft(
            imageFile = file, imageHash = hash,
            storeName = p.storeName.orEmpty(), storeAddress = p.storeAddress.orEmpty(),
            date = p.date ?: LocalDate.now(), time = p.time,
            items = items,
            totalHtCents = p.totalHtCents,
            totalTtcCents = p.totalTtcCents ?: p.amountToRecordCents.takeIf { p.paidCents == null },
            paidCents = p.paidCents,
            uncertain = p.uncertainFields,
            warnings = p.warnings,
            rawText = p.rawText,
            ocrFailed = !p.isUsable,
        )
    }

    /** Brouillon vide pour une saisie manuelle (photo éventuelle conservée). */
    fun manualDraft(file: String? = null, hash: Long? = null) = ReceiptDraft(
        imageFile = file, imageHash = hash, uncertain = setOf(ReceiptField.TOTAL), ocrFailed = false,
    )

    /** Brouillon construit à partir d'un ticket déjà enregistré (modification). */
    fun fromExisting(e: ExpenseWithItems): ReceiptDraft {
        val dt = Periods.toLocalDateTime(e.expense.dateMillis)
        val r = e.receipt
        return ReceiptDraft(
            expenseId = e.expense.id,
            imageFile = r?.imageFile, imageHash = r?.imageHash,
            storeName = e.expense.storeName.orEmpty(), storeAddress = r?.storeAddress.orEmpty(),
            date = dt.toLocalDate(), time = if (r?.hasTime == true) dt.toLocalTime().withSecond(0).withNano(0) else null,
            items = e.items.sortedBy { it.position }.map {
                DraftItem(nextUid(), it.name, it.categoryId, it.quantityMilli, it.unitPriceCents, it.totalCents, it.isDiscount)
            },
            totalHtCents = r?.totalHtCents, totalTtcCents = r?.totalTtcCents ?: e.expense.amountCents,
            paidCents = r?.paidCents ?: e.expense.amountCents,
            categoryId = e.expense.categoryId, note = e.expense.note.orEmpty(),
            rawText = r?.rawText.orEmpty(),
        )
    }
}
