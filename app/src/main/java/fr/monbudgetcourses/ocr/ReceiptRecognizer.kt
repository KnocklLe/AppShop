package fr.monbudgetcourses.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import fr.monbudgetcourses.domain.receipt.OcrLine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reconnaissance de texte 100 % locale (ML Kit, modèle latin intégré à l'application) :
 * aucune image ni aucun texte ne quitte le téléphone, fonctionne hors connexion.
 */
class ReceiptRecognizer {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(bitmap: Bitmap): List<OcrLine> {
        val text = process(InputImage.fromBitmap(bitmap, 0))
        return text.textBlocks.flatMap { block ->
            block.lines.map { line ->
                val box = line.boundingBox
                OcrLine(
                    text = line.text,
                    left = box?.left?.toFloat() ?: 0f,
                    top = box?.top?.toFloat() ?: 0f,
                    right = box?.right?.toFloat() ?: 0f,
                    bottom = box?.bottom?.toFloat() ?: 0f,
                    confidence = line.confidence.takeIf { it > 0f },
                    angle = line.angle,
                )
            }
        }
    }

    private suspend fun process(image: InputImage): Text = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }
}
