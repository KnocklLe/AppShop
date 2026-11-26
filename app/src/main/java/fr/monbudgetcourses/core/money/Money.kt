package fr.monbudgetcourses.core.money

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Tous les montants de l'application sont stockés en **centimes d'euro** (Long).
 * Aucun calcul monétaire n'utilise Float/Double : seules les conversions d'affichage
 * et les ratios (pourcentages) passent par des nombres à virgule.
 */
object Money {
    private const val NBSP = ' '   // espace insécable avant le symbole €
    private const val NNBSP = ' '  // espace fine insécable : séparateur de milliers (fr-FR)

    /** 123456 -> "1 234,56 €" */
    fun format(cents: Long, showPlus: Boolean = false): String = buildString {
        if (cents < 0) append('-') else if (showPlus && cents > 0) append('+')
        val a = abs(cents)
        append(group(a / 100))
        append(',')
        append((a % 100).toString().padStart(2, '0'))
        append(NBSP)
        append('€')
    }

    /** Format court pour les graphiques : "30 €", "30,50 €", "1,2 k€". */
    fun formatShort(cents: Long): String {
        val a = abs(cents)
        val sign = if (cents < 0) "-" else ""
        return when {
            a >= 1_000_000 -> {
                val k = BigDecimal.valueOf(a).divide(BigDecimal.valueOf(100_000), 1, RoundingMode.HALF_UP)
                sign + k.toPlainString().replace('.', ',').removeSuffix(",0") + NBSP + "k€"
            }
            a % 100 == 0L -> sign + group(a / 100) + NBSP + "€"
            else -> format(cents)
        }
    }

    /** Montant entier arrondi à l'euro : "1 235 €". */
    fun formatRounded(cents: Long): String {
        val euros = BigDecimal.valueOf(cents).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).toLong()
        val sign = if (euros < 0) "-" else ""
        return sign + group(abs(euros)) + NBSP + "€"
    }

    /** Valeur à placer dans un champ de saisie : 1250 -> "12,50". */
    fun toInput(cents: Long): String {
        val a = abs(cents)
        val s = "${a / 100},${(a % 100).toString().padStart(2, '0')}"
        return if (cents < 0) "-$s" else s
    }

    /**
     * Analyse une saisie utilisateur ou OCR : "30", "30,5", "30.50", "1 234,56 €", "-2,00".
     * Retourne null si la saisie n'est pas un montant valide.
     */
    fun parse(input: String?): Long? {
        if (input == null) return null
        var s = input.trim()
            .replace("€", "")
            .replace("EUR", "", ignoreCase = true)
            .replace(NBSP.toString(), "")
            .replace(NNBSP.toString(), "")
            .replace(" ", "")
            .replace('−', '-')
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("-")) { negative = true; s = s.substring(1) }
        else if (s.endsWith("-")) { negative = true; s = s.dropLast(1) }
        if (s.isEmpty()) return null
        val decIdx = maxOf(s.lastIndexOf(','), s.lastIndexOf('.'))
        val normalized = if (decIdx >= 0) {
            val intPart = s.substring(0, decIdx).replace(",", "").replace(".", "")
            val frac = s.substring(decIdx + 1)
            "${intPart.ifEmpty { "0" }}.${frac.ifEmpty { "0" }}"
        } else s
        if (!normalized.matches(Regex("""\d{1,10}(\.\d+)?"""))) return null
        val cents = try {
            BigDecimal(normalized).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            return null
        }
        return if (negative) -cents else cents
    }

    /** Total d'une ligne : prix unitaire (centimes) × quantité (millièmes), arrondi au centime. */
    fun lineTotal(unitPriceCents: Long, quantityMilli: Long): Long =
        BigDecimal.valueOf(unitPriceCents)
            .multiply(BigDecimal.valueOf(quantityMilli))
            .divide(BigDecimal.valueOf(Quantity.ONE), 0, RoundingMode.HALF_UP)
            .toLong()

    /** Prix unitaire déduit d'un total et d'une quantité. */
    fun unitFromTotal(totalCents: Long, quantityMilli: Long): Long {
        if (quantityMilli <= 0) return totalCents
        return BigDecimal.valueOf(totalCents)
            .multiply(BigDecimal.valueOf(Quantity.ONE))
            .divide(BigDecimal.valueOf(quantityMilli), 0, RoundingMode.HALF_UP)
            .toLong()
    }

    /** Moyenne arrondie au centime (0 si aucun élément). */
    fun average(totalCents: Long, count: Int): Long =
        if (count <= 0) 0 else BigDecimal.valueOf(totalCents)
            .divide(BigDecimal.valueOf(count.toLong()), 0, RoundingMode.HALF_UP).toLong()

    private fun group(value: Long): String {
        val s = value.toString()
        val sb = StringBuilder(s.length + s.length / 3)
        s.forEachIndexed { i, c ->
            if (i > 0 && (s.length - i) % 3 == 0) sb.append(NNBSP)
            sb.append(c)
        }
        return sb.toString()
    }
}

/** Quantités stockées en millièmes (1000 = 1 unité, 532 = 0,532 kg). */
object Quantity {
    const val ONE = 1000L

    fun format(milli: Long): String {
        val whole = milli / 1000
        val frac = abs(milli % 1000)
        if (frac == 0L) return whole.toString()
        return "$whole," + frac.toString().padStart(3, '0').trimEnd('0')
    }

    fun parse(input: String?): Long? {
        val s = input?.trim()?.replace(',', '.')?.replace(" ", "") ?: return null
        if (!s.matches(Regex("""\d{1,6}(\.\d{0,3})?"""))) return null
        val v = BigDecimal(s.trimEnd('.')).movePointRight(3).setScale(0, RoundingMode.HALF_UP).toLong()
        return if (v > 0) v else null
    }
}
