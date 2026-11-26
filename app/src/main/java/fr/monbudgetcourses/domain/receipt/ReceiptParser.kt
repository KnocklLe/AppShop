package fr.monbudgetcourses.domain.receipt

import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.core.text.TextNormalizer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * Analyse d'un ticket de caisse français à partir du texte OCR.
 *
 * Extrait : magasin, adresse, date/heure, articles (quantité, prix unitaire, total),
 * remises, sous-total, total HT, total TTC et montant réellement payé.
 * Les informations douteuses sont signalées dans [ParsedReceipt.uncertainFields]
 * pour être vérifiées par l'utilisateur avant validation.
 */
object ReceiptParser {

    fun parse(lines: List<OcrLine>, today: LocalDate = LocalDate.now()): ParsedReceipt =
        parseRows(OcrRowAssembler.assemble(lines), today)

    fun parseText(raw: String, today: LocalDate = LocalDate.now()): ParsedReceipt =
        parseRows(raw.lines().map { ReceiptRow(it) }, today)

    // ---------------------------------------------------------------- expressions

    /** Montant en fin de ligne, suivi éventuellement de €, d'un code TVA (A, B, 1, *…). */
    private val priceEnd = Regex(
        """(?<![\d.,])(-\s?)?(\d{1,5})\s?[,.]\s?(\d{2})(?!\d)\s*(-)?\s*(?:€|EUR|EU)?\s*(?:[A-Z]{1,2}|[0-9]|\*{1,2}|[A-Z][0-9])?\s*$"""
    )
    private val anyPrice = Regex("""(?<![\d.,])(\d{1,5})\s?[,.]\s?(\d{2})(?![\d%])""")

    /** "2 x 1,25", "2X1,25 €", "0,532 kg x 3,99 €/kg". */
    private val qtyTimesPrice = Regex(
        """(?<![\d,.])(\d{1,3}(?:[,.]\d{1,3})?)\s*(KG|G|L)?\s*[X*@]\s*(\d{1,4})\s?[,.]\s?(\d{2})\s*(?:€|EUR|E)?\s*(?:/\s*(?:KG|U|UN|UNITE|L|PCE|P))?"""
    )
    /** "2 X LAIT ..." : quantité en tête de libellé. */
    private val qtyPrefix = Regex("""^(\d{1,2})\s*[X*]\s+(?=[A-Z])""")

    private val dateNumeric = Regex("""(?<!\d)(\d{1,2})\s?[/.\-]\s?(\d{1,2})\s?[/.\-]\s?(\d{4}|\d{2})(?!\d)""")
    private val dateText = Regex("""(?<!\d)(\d{1,2})\s+(JANV?|FEVR?|MARS?|AVRI?L?|MAI|JUIN|JUIL|AOUT|SEPT?|OCTO?|NOVE?|DECE?)[A-Z]*\.?\s+(\d{4})""")
    private val timeRegex = Regex("""(?<![\d,.])([01]?\d|2[0-3])\s?[:H]\s?([0-5]\d)(?:\s?:\s?([0-5]\d))?(?![\d,])""")

    private val street = Regex(
        """\b(RUE|AVENUE|AV|AVE|BD|BLD|BOULEVARD|CHEMIN|ROUTE|RTE|PLACE|PL|ALLEE|IMPASSE|QUAI|COURS|FAUBOURG|FBG|ZAC|ZA|ZI|CENTRE COMMERCIAL|CENTRE CIAL|C\.C\.|LIEU DIT|PARC|PROMENADE|RN|RD)\b"""
    )
    private val postalCity = Regex("""\b\d{5}\s+[A-Z][A-Z' \-]{2,}""")
    private val phone = Regex("""\b0\d([ .]?\d{2}){4}\b""")

    private val ignoreRow = Regex(
        """\b(TVA|TAUX|SIRET|SIREN|NAF|APE|RCS|TEL|FAX|WWW|HTTP|HTTPS|MERCI|BIENVENUE|BIENTOT|REVOIR|CAISSE|CAISSIER|CAISSIERE|HOTESSE|VENDEUR|TRANSACTION|AUTORISATION|TERMINAL|CONTRAT|AID|NB ART|ARTICLES?|POINTS?|SOLDE|CLIENT|OUVERT|HORAIRES?|CONSERVEZ|ECHANGES?|REMBOURSEMENT|SERVI|MAGASIN N|TICKET N|TICKET|FACTURE|DUPLICATA|COMMERCANT|PORTEUR|CRYPTO|NUMERO|EMV|ACCEPTE|QUANTITE|IDENTIFIANT|CAPITAL|SAS|SARL)\b|\.FR\b|\.COM\b|N°|\bA0000"""
    )
    private val tvaRow = Regex("""\b(TVA|TAUX|BASE)\b|\d\s?%""")
    private val savingsRow = Regex("""ECONOMI|TOTAL\s+(DES\s+)?REMISES?|DONT\s+REMISES?|VOS\s+REMISES?|TOTAL\s+AVANTAGES?|TOTAL\s+REDUCTIONS?""")
    private val subtotalRow = Regex("""SOUS[ \-]?TOTAL|\bS\s?/\s?TOT|\bSOUS TOT\b|\bSTOTAL\b""")
    private val htRow = Regex("""TOTAL\s*H\.?T|MONTANT\s*H\.?T|\bH\.?T\.?\b""")
    private val discountRow = Regex("""REMISE|REDUC|PROMO|RABAIS|BON\s+(DE\s+|D'?\s?)?(REDUCTION|ACHAT)|COUPON|AVANTAGE|OFFRE|IMMEDIATE|FIDELITE|CAGNOTTE|LOT\s+DE|\d\s?EME\s+A|GRATUIT|ANNULATION|ANNUL""")
    /** Mots-clés indiquant une remise même si le montant est imprimé sans signe moins. */
    private val strongDiscountRow = Regex("""REMISE|REDUC|RABAIS|BON\s+(DE\s+|D'?\s?)?(REDUCTION|ACHAT)|COUPON|AVANTAGE|IMMEDIATE|CAGNOTTE|ANNULATION""")
    private val voucherPayment = Regex("""BON\s+(D'?\s?)?ACHAT|CAGNOTTE|FIDELITE|AVOIR|CARTE\s+CADEAU""")
    private val changeRow = Regex("""\bRENDU\b|A\s+RENDRE|MONNAIE|RENDU\s+MONNAIE""")
    private val cardPayment = Regex("""\bCB\b|CARTE\s+BANCAIRE|CARTE\s+BLEUE|\bCARTE\b|\bVISA\b|MASTERCARD|MAESTRO|AMEX|AMERICAN\s+EXPRESS|APPLE\s?PAY|GOOGLE\s?PAY|PAIEMENT|REGLEMENT|\bREGLE\b|\bPAYE\b|SANS\s+CONTACT""")
    private val cashPayment = Regex("""ESPECES|\bESP\b|\bCASH\b""")
    private val chequePayment = Regex("""CHEQUE|\bCHQ\b""")
    private val mealPayment = Regex("""TICKETS?\s+RESTAURANT|TITRES?\s+RESTAURANT|TITRES?\s+RESTO|\bTR\b|SWILE|CHEQUE\s+DEJEUNER|UP\s+DEJEUNER|EDENRED""")
    private val slipAmount = Regex("""^\s*MONTANT\b|\bDEBIT\b""")

    private enum class Phase { HEADER, ITEMS, FOOTER }
    private enum class Pending { TOTAL, SUBTOTAL, HT, PAYMENT_CARD, PAYMENT_CASH, CHANGE }

    private data class TotalCandidate(val cents: Long, val priority: Int, val confidence: Float?)
    private data class PendingQty(val qtyMilli: Long, val unitCents: Long, val totalCents: Long?)

    private val knownStores: List<Pair<String, String>> = listOf(
        "carrefour market" to "Carrefour Market", "carrefour city" to "Carrefour City",
        "carrefour express" to "Carrefour Express", "carrefour contact" to "Carrefour Contact",
        "carrefour" to "Carrefour", "e leclerc" to "E.Leclerc", "leclerc" to "E.Leclerc",
        "auchan supermarche" to "Auchan Supermarché", "my auchan" to "My Auchan", "auchan" to "Auchan",
        "intermarche" to "Intermarché", "itm" to "Intermarché", "lidl" to "Lidl", "aldi" to "Aldi",
        "monoprix" to "Monoprix", "monop" to "Monop'", "franprix" to "Franprix", "geant casino" to "Géant Casino",
        "casino shop" to "Casino Shop", "petit casino" to "Petit Casino", "casino" to "Casino",
        "hyper u" to "Hyper U", "super u" to "Super U", "u express" to "U Express", "systeme u" to "Système U",
        "netto" to "Netto", "picard" to "Picard", "biocoop" to "Biocoop", "grand frais" to "Grand Frais",
        "cora" to "Cora", "spar" to "Spar", "naturalia" to "Naturalia", "leader price" to "Leader Price",
        "action" to "Action", "norma" to "Norma", "g20" to "G20", "vival" to "Vival", "proxi" to "Proxi",
        "8 a huit" to "8 à Huit", "la vie claire" to "La Vie Claire", "thiriet" to "Thiriet",
        "colruyt" to "Colruyt", "bio c bon" to "Bio c' Bon", "nicolas" to "Nicolas", "metro" to "Metro",
        "promocash" to "Promocash", "costco" to "Costco", "marie blachere" to "Marie Blachère",
        "match" to "Match", "atac" to "Atac", "simply market" to "Simply Market", "dia" to "Dia",
        "supermarche match" to "Supermarché Match", "o marche frais" to "O'Marché Frais", "satoriz" to "Satoriz",
    ).sortedByDescending { it.first.length }

    // ---------------------------------------------------------------- analyse

    fun parseRows(rows: List<ReceiptRow>, today: LocalDate = LocalDate.now()): ParsedReceipt {
        val rawText = rows.joinToString("\n") { it.text }
        val cleaned = rows.map { it.copy(text = clean(it.text)) }.filter { it.text.isNotBlank() }
        if (cleaned.isEmpty()) return ParsedReceipt.empty(rawText)

        var phase = Phase.HEADER
        val headerRows = mutableListOf<String>()
        val items = mutableListOf<ParsedItem>()
        val totals = mutableListOf<TotalCandidate>()
        var subtotal: Long? = null
        var totalHt: Long? = null
        var savingsSummary: Long? = null
        val cardPayments = mutableListOf<Long>()
        val slipPayments = mutableListOf<Long>()
        var cash = 0L
        var cheque = 0L
        var meal = 0L
        var change = 0L
        var pendingLabel: Pair<String, Float?>? = null
        var pendingQty: PendingQty? = null
        var pendingKeyword: Pending? = null
        val warnings = mutableListOf<String>()

        for (row in cleaned) {
            val t = row.text
            val u = upper(t)
            val priceMatch = priceEnd.find(u)
            val price = priceMatch?.let { amountOf(it) }

            // Mots-clés isolés dont le montant est sur la ligne suivante (photo inclinée).
            if (price == null && pendingKeyword == null) {
                pendingKeyword = when {
                    savingsRow.containsMatchIn(u) || tvaRow.containsMatchIn(u) -> null
                    subtotalRow.containsMatchIn(u) -> Pending.SUBTOTAL
                    totalPriority(u) > 0 && !htRow.containsMatchIn(u) -> Pending.TOTAL
                    phase != Phase.HEADER && changeRow.containsMatchIn(u) -> Pending.CHANGE
                    phase != Phase.HEADER && cashPayment.containsMatchIn(u) -> Pending.PAYMENT_CASH
                    phase != Phase.HEADER && cardPayment.containsMatchIn(u) && !ignoreRow.containsMatchIn(u) -> Pending.PAYMENT_CARD
                    else -> null
                }
                if (pendingKeyword != null) {
                    if (pendingKeyword == Pending.TOTAL) phase = Phase.FOOTER
                    continue
                }
            }
            if (price != null && pendingKeyword != null && letterCount(labelBefore(t, priceMatch)) < 2) {
                when (pendingKeyword) {
                    Pending.TOTAL -> { totals += TotalCandidate(abs(price), 3, row.confidence); phase = Phase.FOOTER }
                    Pending.SUBTOTAL -> subtotal = abs(price)
                    Pending.HT -> totalHt = abs(price)
                    Pending.PAYMENT_CARD -> cardPayments += abs(price)
                    Pending.PAYMENT_CASH -> cash += abs(price)
                    Pending.CHANGE -> change += abs(price)
                }
                pendingKeyword = null
                continue
            }
            pendingKeyword = null

            if (price != null) {
                when {
                    savingsRow.containsMatchIn(u) -> { savingsSummary = abs(price); continue }
                    subtotalRow.containsMatchIn(u) -> { subtotal = abs(price); continue }
                    htRow.containsMatchIn(u) && !u.contains("TTC") -> { if (!tvaRowWithRates(u)) totalHt = abs(price); continue }
                    totalPriority(u) > 0 && !tvaRow.containsMatchIn(u) -> {
                        totals += TotalCandidate(abs(price), totalPriority(u), row.confidence)
                        phase = Phase.FOOTER
                        continue
                    }
                    changeRow.containsMatchIn(u) -> { change += abs(price); continue }
                    phase == Phase.FOOTER && voucherPayment.containsMatchIn(u) -> continue
                    mealPayment.containsMatchIn(u) -> { meal += abs(price); phase = Phase.FOOTER; continue }
                    cashPayment.containsMatchIn(u) -> { cash += abs(price); phase = Phase.FOOTER; continue }
                    chequePayment.containsMatchIn(u) -> { cheque += abs(price); phase = Phase.FOOTER; continue }
                    slipAmount.containsMatchIn(u) && (phase == Phase.FOOTER || totals.isNotEmpty()) -> { slipPayments += abs(price); continue }
                    cardPayment.containsMatchIn(u) && (phase != Phase.HEADER || items.isNotEmpty()) -> {
                        cardPayments += abs(price); phase = Phase.FOOTER; continue
                    }
                }
            }

            if (phase == Phase.FOOTER) continue

            val isDiscount = price != null && (price < 0 || strongDiscountRow.containsMatchIn(u)) && !tvaRowWithRates(u)
            if (price != null && isDiscount) {
                val label = cleanLabel(labelBefore(t, priceMatch)).ifBlank { "Remise" }
                val value = -abs(price)
                items += ParsedItem(TextNormalizer.prettify(label), Quantity.ONE, value, value, isDiscount = true, uncertain = isLowConfidence(row.confidence))
                phase = Phase.ITEMS
                pendingLabel = null
                continue
            }

            if (ignoreRow.containsMatchIn(u) || (tvaRow.containsMatchIn(u) && price != null)) {
                if (phase == Phase.HEADER) headerRows += t
                continue
            }

            // Quantité × prix unitaire, ignorée si incohérente avec le total imprimé (ex. "EAU 6X1,50L   3,20").
            val qty = qtyTimesPrice.find(u)?.takeIf { m ->
                val lt = if (priceMatch != null && priceMatch.range.first >= m.range.last) price else null
                val c = Money.lineTotal(m.groupValues[3].toLong() * 100 + m.groupValues[4].toLong(), parseQuantity(m.groupValues[1], m.groupValues[2]))
                lt == null || abs(lt - c) <= 1
            }
            if (qty != null) {
                val qtyMilli = parseQuantity(qty.groupValues[1], qty.groupValues[2])
                val unit = qty.groupValues[3].toLong() * 100 + qty.groupValues[4].toLong()
                val lineTotal = if (priceMatch != null && priceMatch.range.first >= qty.range.last) price else null
                val computed = Money.lineTotal(unit, qtyMilli)
                val total = lineTotal ?: computed
                val mismatch = false
                val labelHere = cleanLabel(t.substring(0, qty.range.first.coerceAtMost(t.length)))
                val previous = items.lastOrNull()
                when {
                    letterCount(labelHere) >= 2 -> {
                        items += ParsedItem(TextNormalizer.prettify(labelHere), qtyMilli, unit, total, uncertain = mismatch || isLowConfidence(row.confidence))
                        pendingLabel = null
                    }
                    pendingLabel != null -> {
                        items += ParsedItem(TextNormalizer.prettify(pendingLabel.first), qtyMilli, unit, total, uncertain = mismatch || isLowConfidence(pendingLabel.second))
                        if (phase == Phase.HEADER && headerRows.isNotEmpty()) headerRows.removeAt(headerRows.lastIndex)
                        pendingLabel = null
                    }
                    previous != null && !previous.isDiscount && previous.quantityMilli == Quantity.ONE && abs(previous.totalCents - computed) <= 1 -> {
                        items[items.lastIndex] = previous.copy(quantityMilli = qtyMilli, unitPriceCents = unit)
                    }
                    else -> pendingQty = PendingQty(qtyMilli, unit, lineTotal ?: computed)
                }
                phase = Phase.ITEMS
                continue
            }

            if (price != null) {
                val rawLabel = labelBefore(t, priceMatch)
                var label = cleanLabel(rawLabel)
                if (letterCount(label) >= 2) {
                    var qtyMilli = Quantity.ONE
                    var unit = price
                    var uncertain = isLowConfidence(row.confidence) || letterCount(label) < 3 || noisy(label)
                    val prefix = qtyPrefix.find(upper(label))
                    val pq = pendingQty
                    if (prefix != null) {
                        qtyMilli = prefix.groupValues[1].toLong() * Quantity.ONE
                        label = label.substring(prefix.range.last + 1).trim()
                        unit = Money.unitFromTotal(price, qtyMilli)
                    } else if (pq != null && abs((pq.totalCents ?: 0) - price) <= 1) {
                        qtyMilli = pq.qtyMilli
                        unit = pq.unitCents
                    } else {
                        // "LAIT 0,95 1,90" : prix unitaire puis total sur la même ligne.
                        val inner = anyPrice.findAll(upper(rawLabel)).toList()
                        if (inner.size == 1) {
                            val u1 = inner[0].groupValues[1].toLong() * 100 + inner[0].groupValues[2].toLong()
                            if (u1 in 1 until price && price % u1 == 0L && price / u1 in 2..99) {
                                qtyMilli = (price / u1) * Quantity.ONE
                                unit = u1
                                label = cleanLabel(rawLabel.substring(0, inner[0].range.first.coerceAtMost(rawLabel.length)))
                                if (letterCount(label) < 2) { label = cleanLabel(rawLabel); uncertain = true }
                            }
                        }
                    }
                    pendingQty = null
                    pendingLabel = null
                    items += ParsedItem(TextNormalizer.prettify(label), qtyMilli, unit, price, uncertain = uncertain)
                    phase = Phase.ITEMS
                } else if (phase == Phase.ITEMS) {
                    val pl = pendingLabel
                    if (pl != null) {
                        items += ParsedItem(TextNormalizer.prettify(pl.first), Quantity.ONE, price, price, uncertain = isLowConfidence(pl.second) || isLowConfidence(row.confidence))
                        pendingLabel = null
                        phase = Phase.ITEMS
                    } else if (price > 0) {
                        items += ParsedItem("Article non reconnu", Quantity.ONE, price, price, uncertain = true)
                    }
                } else if (phase == Phase.HEADER) {
                    headerRows += t
                }
                continue
            }

            // Ligne sans montant.
            if (phase == Phase.HEADER) {
                headerRows += t
                // Peut être le libellé d'un premier article dont la quantité suit sur la ligne suivante.
                pendingLabel = if (letterCount(t) >= 2) cleanLabel(t) to row.confidence else null
            } else if (letterCount(t) >= 2 && !t.trim().startsWith(">")) {
                pendingLabel = cleanLabel(t) to row.confidence
            } else {
                pendingLabel = null
            }
        }

        // ------------------------------------------------------------ synthèse
        val allTexts = cleaned.map { it.text }
        val (date, time) = findDateTime(allTexts, today)
        val store = findStore(headerRows.ifEmpty { allTexts.take(6) }, allTexts)
        val address = findAddress(headerRows.ifEmpty { allTexts.take(10) })

        val total = totals.sortedWith(compareBy<TotalCandidate> { it.priority }).lastOrNull()
            ?.let { best -> totals.filter { it.priority == best.priority }.last() }
        val totalTtc = total?.cents

        val lineDiscounts = -items.filter { it.isDiscount }.sumOf { it.totalCents }
        val discount = if (lineDiscounts > 0) lineDiscounts else savingsSummary ?: 0

        val uncertain = mutableSetOf<ReceiptField>()
        if (store == null || store.second) uncertain += ReceiptField.STORE
        if (date == null) uncertain += ReceiptField.DATE
        if (date != null && date.isBefore(today.minusYears(1))) uncertain += ReceiptField.DATE

        // Montant payé : paiements réels (carte, espèces – rendu, chèque, titres-restaurant).
        val cards = when {
            cardPayments.isNotEmpty() -> {
                if (totalTtc != null && cardPayments.sum() > totalTtc + 1) cardPayments.distinct() else cardPayments
            }
            slipPayments.isNotEmpty() -> listOf(slipPayments.max())
            else -> emptyList()
        }
        var paid: Long? = (cards.sum() + cash - change + cheque + meal).takeIf { it > 0 }
        if (paid != null && totalTtc != null && paid > totalTtc + 1) {
            warnings += "Le montant payé détecté (${Money.format(paid)}) dépasse le total : vérifiez le paiement."
            uncertain += ReceiptField.PAID
            paid = totalTtc
        }

        val reference = totalTtc ?: subtotal
        val itemsSum = items.sumOf { it.totalCents }
        if (items.isEmpty()) {
            uncertain += ReceiptField.ITEMS
            warnings += "Aucun article n'a pu être lu : vous pouvez les ajouter ou enregistrer seulement le total."
        } else if (reference != null && abs(itemsSum - reference) > 1) {
            uncertain += ReceiptField.ITEMS
            warnings += "La somme des articles (${Money.format(itemsSum)}) diffère du total (${Money.format(reference)})."
        }
        if (items.any { it.uncertain }) uncertain += ReceiptField.ITEMS
        if (totalTtc == null || isLowConfidence(total?.confidence)) {
            uncertain += ReceiptField.TOTAL
            if (totalTtc == null) warnings += "Le total du ticket n'a pas été trouvé : vérifiez le montant."
        }

        return ParsedReceipt(
            storeName = store?.first,
            storeAddress = address,
            date = date,
            time = time,
            items = items,
            subtotalCents = subtotal,
            totalHtCents = totalHt,
            totalTtcCents = totalTtc ?: subtotal?.let { it - lineDiscounts }?.takeIf { it > 0 },
            paidCents = paid,
            discountCents = discount,
            uncertainFields = uncertain,
            warnings = warnings,
            rawText = rawText,
        )
    }

    // ---------------------------------------------------------------- utilitaires

    /** Corrige les confusions OCR courantes dans les nombres et uniformise les espaces. */
    internal fun clean(text: String): String {
        var s = text.replace('\t', ' ').replace('−', '-').replace('–', '-')
            .replace(' ', ' ').replace(' ', ' ')
        // O/o lus à la place de 0 entre chiffres ou après la virgule : "1,O5" -> "1,05".
        s = s.replace(Regex("""(?<=\d)[Oo](?=\d)|(?<=[,.])[Oo](?=\d)|(?<=\d[,.])[Oo]|(?<=\d[,.]\d)[Oo]"""), "0")
        // "O, 95" (O isolé devant une virgule et des chiffres) -> "0, 95"
        s = s.replace(Regex("""(?<![A-Za-z])[Oo](?=\s?[,.]\s?\d)"""), "0")
        s = s.replace('×', 'x')
        // S lu à la place de 5, l/I à la place de 1 dans les décimales : "3,4S" -> "3,45".
        s = s.replace(Regex("""(?<=\d[,.])[Ss](?=\d)|(?<=\d[,.]\d)[Ss](?![A-Za-z])"""), "5")
        s = s.replace(Regex("""(?<=\d[,.])[lI](?=\d)|(?<=\d[,.]\d)[lI](?![A-Za-z])"""), "1")
        // "1 ,50" / "1, 50" -> "1,50"
        s = s.replace(Regex("""(\d)\s+([,.])\s*(\d{2})(?!\d)"""), "$1$2$3")
        s = s.replace(Regex("""(\d)([,.])\s+(\d{2})(?!\d)"""), "$1$2$3")
        return s.replace(Regex("""\s{2,}"""), "   ").trim()
    }

    private fun upper(s: String) = TextNormalizer.stripAccents(s).uppercase()

    private fun amountOf(m: MatchResult): Long {
        val cents = m.groupValues[2].toLong() * 100 + m.groupValues[3].toLong()
        val negative = m.groupValues[1].isNotEmpty() || m.groupValues[4].isNotEmpty()
        return if (negative) -cents else cents
    }

    private fun labelBefore(t: String, m: MatchResult?): String =
        if (m == null) t else t.substring(0, m.range.first.coerceAtMost(t.length))

    private fun cleanLabel(s: String): String =
        s.replace(Regex("""^\s*\d{5,}\s*"""), "")          // code EAN en tête
            .replace(Regex("""\d+[,.]\d{2}\s*(€|EUR)?\s*/\s*(KG|L|U|UN|PCE)\b.*$""", RegexOption.IGNORE_CASE), "") // prix au kilo
            .replace(Regex("""(?<=[A-Za-z])0(?=[A-Za-z])"""), "O")   // "JAMB0N" -> "JAMBON"
            .replace(Regex("""[€*_=|>]+"""), " ")
            .replace(Regex("""\.{2,}"""), " ")
            .replace(Regex("""\s+-\s*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', ':', '.', ',')

    private fun letterCount(s: String) = s.count { it.isLetter() }

    private fun noisy(s: String): Boolean {
        val significant = s.filter { !it.isWhitespace() }
        if (significant.isEmpty()) return true
        val odd = significant.count { !it.isLetterOrDigit() && it !in "'%/.,-()&+" }
        return odd * 10 > significant.length * 3
    }

    private fun isLowConfidence(c: Float?) = c != null && c < 0.6f

    private fun tvaRowWithRates(u: String) = Regex("""\d[,.]?\d*\s?%""").containsMatchIn(u) && !discountRow.containsMatchIn(u)

    private fun totalPriority(u: String): Int = when {
        Regex("""NET\s+A\s+PAYER""").containsMatchIn(u) -> 5
        Regex("""TOTAL\s+A\s+PAYER""").containsMatchIn(u) -> 5
        Regex("""\bA\s+PAYER\b""").containsMatchIn(u) -> 4
        Regex("""TOTAL\s+T\.?T\.?C|MONTANT\s+T\.?T\.?C""").containsMatchIn(u) -> 4
        Regex("""\bTOTAL\b""").containsMatchIn(u) && !Regex("""TOTAL\s+(TVA|HT|POINTS?|ARTICLES?|REMISES?|ECONOMIES?)""").containsMatchIn(u) -> 3
        Regex("""MONTANT\s+DU\b""").containsMatchIn(u) -> 3
        Regex("""\bT\.?T\.?C\b""").containsMatchIn(u) -> 2
        else -> 0
    }

    private fun parseQuantity(number: String, unit: String): Long {
        val bd = BigDecimal(number.replace(',', '.'))
        val milli = when (unit) {
            "G" -> bd.setScale(0, RoundingMode.HALF_UP)                         // grammes -> millièmes de kg
            else -> bd.movePointRight(3).setScale(0, RoundingMode.HALF_UP)
        }.toLong()
        return milli.coerceAtLeast(1)
    }

    private fun findDateTime(rows: List<String>, today: LocalDate): Pair<LocalDate?, LocalTime?> {
        data class Candidate(val date: LocalDate, val time: LocalTime?)
        val candidates = mutableListOf<Candidate>()
        var looseTime: LocalTime? = null
        for (r in rows) {
            val u = upper(r)
            val date = dateNumeric.find(u)?.let { m ->
                val d = m.groupValues[1].toInt()
                val mo = m.groupValues[2].toInt()
                var y = m.groupValues[3].toInt()
                if (y < 100) y += 2000
                runCatching { LocalDate.of(y, mo, d) }.getOrNull()
            } ?: dateText.find(u)?.let { m ->
                val month = monthFromText(m.groupValues[2]) ?: return@let null
                runCatching { LocalDate.of(m.groupValues[3].toInt(), month, m.groupValues[1].toInt()) }.getOrNull()
            }
            val time = timeRegex.find(u.replace(dateNumeric, " "))?.let { m ->
                runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt()) }.getOrNull()
            }
            if (date != null && !date.isAfter(today.plusDays(1)) && date.isAfter(today.minusYears(10))) {
                candidates += Candidate(date, time)
            } else if (time != null && looseTime == null && priceEnd.find(u) == null) {
                looseTime = time
            }
        }
        val best = candidates.firstOrNull { it.time != null } ?: candidates.firstOrNull()
        return (best?.date) to (best?.time ?: if (best != null) looseTime else null)
    }

    private fun monthFromText(s: String): Int? = when {
        s.startsWith("JAN") -> 1; s.startsWith("FEV") -> 2; s.startsWith("MAR") -> 3
        s.startsWith("AVR") -> 4; s == "MAI" -> 5; s == "JUIN" -> 6; s.startsWith("JUIL") -> 7
        s.startsWith("AOU") -> 8; s.startsWith("SEP") -> 9; s.startsWith("OCT") -> 10
        s.startsWith("NOV") -> 11; s.startsWith("DEC") -> 12; else -> null
    }

    /** Retourne (nom, incertain). */
    private fun findStore(header: List<String>, all: List<String>): Pair<String, Boolean>? {
        fun match(rows: List<String>): String? {
            for (r in rows) {
                val key = " " + TextNormalizer.key(r) + " "
                knownStores.firstOrNull { (k, _) -> key.contains(" $k ") }?.let { return it.second }
            }
            return null
        }
        match(header.take(10))?.let { return it to false }
        match(all)?.let { return it to true }
        val fallback = header.take(5).firstOrNull { r ->
            val u = upper(r)
            letterCount(r) >= 3 && !ignoreRow.containsMatchIn(u) && dateNumeric.find(u) == null &&
                !street.containsMatchIn(u) && !postalCity.containsMatchIn(u) && priceEnd.find(u) == null &&
                !u.contains("BIENVENUE")
        } ?: return null
        return TextNormalizer.titleCase(cleanLabel(fallback)) to true
    }

    private fun findAddress(header: List<String>): String? {
        val parts = mutableListOf<String>()
        for (r in header.take(12)) {
            val u = upper(r)
            if (phone.containsMatchIn(u) || u.contains("TEL")) continue
            if (street.containsMatchIn(u) || postalCity.containsMatchIn(u)) {
                parts += TextNormalizer.titleCase(r.replace(Regex("""[*_=|>]+"""), " ").trim())
                if (parts.size == 2) break
            } else if (parts.isNotEmpty()) break
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}
