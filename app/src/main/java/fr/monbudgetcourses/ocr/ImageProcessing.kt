package fr.monbudgetcourses.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max
import kotlin.math.roundToInt

/** Préparation des photos de tickets : orientation, réduction, recadrage, amélioration de lisibilité. */
object ImageProcessing {
    /** Taille maximale du plus grand côté : suffisant pour l'OCR, raisonnable en mémoire. */
    private const val MAX_SIDE = 2600

    fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // En mode inJustDecodeBounds, decodeStream renvoie toujours null : seules les dimensions comptent.
        val opened = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); true } ?: false
        if (!opened || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        }.getOrNull() ?: 0
        return scaleDown(rotate(decoded, rotation))
    }

    fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return bitmap
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val side = max(bitmap.width, bitmap.height)
        if (side <= MAX_SIDE) return bitmap
        val f = MAX_SIDE.toFloat() / side
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).roundToInt(), (bitmap.height * f).roundToInt(), true)
    }

    /** Recadre selon un rectangle exprimé en fractions (0..1) de l'image. */
    fun crop(bitmap: Bitmap, rect: RectF): Bitmap {
        val l = (rect.left.coerceIn(0f, 1f) * bitmap.width).roundToInt()
        val t = (rect.top.coerceIn(0f, 1f) * bitmap.height).roundToInt()
        val r = (rect.right.coerceIn(0f, 1f) * bitmap.width).roundToInt()
        val b = (rect.bottom.coerceIn(0f, 1f) * bitmap.height).roundToInt()
        val w = (r - l).coerceAtLeast(16)
        val h = (b - t).coerceAtLeast(16)
        if (l == 0 && t == 0 && w >= bitmap.width && h >= bitmap.height) return bitmap
        return Bitmap.createBitmap(bitmap, l.coerceAtMost(bitmap.width - w), t.coerceAtMost(bitmap.height - h), w, h)
    }

    /**
     * Améliore la lisibilité : niveaux de gris, étirement du contraste selon l'histogramme
     * (fond du ticket blanchi, encre renforcée). Améliore nettement l'OCR des tickets thermiques pâles.
     */
    fun enhance(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        for (i in pixels.indices) {
            val p = pixels[i]
            val lum = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
            pixels[i] = lum
            hist[lum]++
        }
        val total = pixels.size
        var acc = 0
        var low = 0
        while (low < 255 && acc + hist[low] < total * 0.01) { acc += hist[low]; low++ }
        acc = 0
        var high = 255
        while (high > 0 && acc + hist[high] < total * 0.08) { acc += hist[high]; high-- }
        if (high - low < 30) { low = 0; high = 255 }
        val range = (high - low).coerceAtLeast(1)
        val lut = IntArray(256) { v ->
            val n = ((v - low) * 255f / range).coerceIn(0f, 255f)
            // légère courbe pour foncer l'encre
            val g = (Math.pow(n / 255.0, 1.35) * 255).toInt().coerceIn(0, 255)
            g
        }
        for (i in pixels.indices) {
            val g = lut[pixels[i]]
            pixels[i] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Version en niveaux de gris rapide (aperçu). */
    fun grayscale(bitmap: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        Canvas(out).drawBitmap(bitmap, 0f, 0f, paint)
        return out
    }

    /**
     * Empreinte perceptuelle (dHash 64 bits) : deux photos du même ticket donnent des empreintes
     * proches (distance de Hamming faible), ce qui permet de détecter un ticket importé deux fois.
     */
    fun dHash(bitmap: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val a = lum(small.getPixel(x, y))
                val b = lum(small.getPixel(x + 1, y))
                if (a > b) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    private fun lum(p: Int) = ((p shr 16) and 0xFF) * 3 + ((p shr 8) and 0xFF) * 6 + (p and 0xFF)

    fun thumbnail(path: String, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
