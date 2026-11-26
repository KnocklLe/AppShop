package fr.monbudgetcourses.core.text

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {
    private val marks = Regex("\\p{M}+")
    private val nonAlnum = Regex("[^a-z0-9]+")

    /** "Lait Demi-Écrémé 1L" -> "lait demi ecreme 1l" (clé de comparaison). */
    fun key(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase(Locale.ROOT)
            .replace(nonAlnum, " ")
            .trim()

    /** Supprime les accents en conservant la casse et la ponctuation. */
    fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "")

    /**
     * Rend lisible un libellé OCR souvent en majuscules :
     * "LAIT DEMI ECREME 1L" -> "Lait demi ecreme 1L".
     */
    fun prettify(raw: String): String {
        val s = raw.trim().replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return s
        val letters = s.count { it.isLetter() }
        val upper = s.count { it.isUpperCase() }
        val mostlyUpper = letters > 0 && upper * 10 >= letters * 7
        val base = if (mostlyUpper) {
            s.split(' ').joinToString(" ") { token ->
                if (token.firstOrNull()?.isDigit() == true) token else token.lowercase(Locale.FRANCE)
            }
        } else s
        return base.replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }

    /** Met en forme un nom de magasin ou d'adresse : "CARREFOUR MARKET" -> "Carrefour Market". */
    fun titleCase(raw: String): String {
        val small = setOf("de", "du", "des", "la", "le", "les", "et", "en", "sur", "au", "aux", "d", "l")
        return raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.FRANCE)
            .split(' ')
            .mapIndexed { i, w ->
                if (i > 0 && w in small) w
                else w.split('-').joinToString("-") { part -> part.replaceFirstChar { it.titlecase(Locale.FRANCE) } }
            }
            .joinToString(" ")
    }
}
