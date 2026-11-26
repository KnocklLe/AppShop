package fr.monbudgetcourses.domain.analytics

import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightTone { POSITIVE, INFO, WARNING }

enum class InsightKind {
    MONTH_COMPARISON, CATEGORY_INCREASE, CATEGORY_DECREASE, TOP_CATEGORY, UNUSUAL_WEEK, UNUSUAL_PURCHASE,
    FORECAST, DAILY_ALLOWANCE, FREQUENT_TRIPS, PRICE_COMPARISON, SAVINGS, TOP_STORE, CATEGORY_BUDGET, UNCLASSIFIED,
}

data class Insight(val kind: InsightKind, val tone: InsightTone, val title: String, val message: String)

data class AssistantReport(
    val insights: List<Insight>,
    /** Estimation du montant des prochaines courses (médiane des derniers passages). */
    val nextTripEstimateCents: Long?,
    /** Estimation du budget nécessaire pour le mois prochain. */
    val nextMonthEstimateCents: Long?,
    /** Projection de la dépense du mois en cours au rythme actuel. */
    val monthProjectionCents: Long?,
    val basedOnEntries: Int,
) {
    val hasEnoughData: Boolean get() = basedOnEntries >= 2
}

data class InsightsInput(
    val entries: List<SpendEntry>,
    val today: LocalDate,
    val monthlyBudgetCents: Long?,
    val weeklyBudgetCents: Long?,
    val categoryNames: Map<Long, String>,
    val categoryBudgets: Map<Long, Long>,
    val zone: ZoneId = Periods.zone,
)

/**
 * Assistant d'économies. Chaque conseil est calculé exclusivement à partir des dépenses
 * réellement enregistrées : si les données sont insuffisantes, le conseil n'est pas produit.
 */
object InsightsEngine {

    fun analyze(input: InsightsInput): AssistantReport {
        val zone = input.zone
        val today = input.today
        val entries = input.entries.filter { Periods.toLocalDate(it.dateMillis, zone) <= today }
        if (entries.isEmpty()) return AssistantReport(emptyList(), null, null, null, 0)

        val out = mutableListOf<Insight>()
        val month = YearMonth.from(today)
        val prevMonth = month.minusMonths(1)
        val day = today.dayOfMonth

        fun dateOf(e: SpendEntry) = Periods.toLocalDate(e.dateMillis, zone)
        val current = entries.filter { YearMonth.from(dateOf(it)) == month }
        val prevAll = entries.filter { YearMonth.from(dateOf(it)) == prevMonth }
        val prevSameDays = prevAll.filter { dateOf(it).dayOfMonth <= minOf(day, prevMonth.lengthOfMonth()) }
        val currentTotal = current.sumOf { it.amountCents }
        fun catName(id: Long?) = id?.let { input.categoryNames[it] } ?: "Non classé"

        // 1. Comparaison avec le mois précédent à la même date.
        if (prevAll.isNotEmpty() && current.isNotEmpty()) {
            val prevTotal = prevSameDays.sumOf { it.amountCents }
            val diff = currentTotal - prevTotal
            if (abs(diff) >= 100) {
                out += if (diff > 0) Insight(
                    InsightKind.MONTH_COMPARISON, InsightTone.WARNING, "Dépenses en hausse",
                    "Tu as dépensé ${Money.format(diff)} de plus que le mois dernier à la même date " +
                        "(${Money.format(currentTotal)} contre ${Money.format(prevTotal)})."
                ) else Insight(
                    InsightKind.MONTH_COMPARISON, InsightTone.POSITIVE, "Dépenses en baisse",
                    "Tu as dépensé ${Money.format(-diff)} de moins que le mois dernier à la même date " +
                        "(${Money.format(currentTotal)} contre ${Money.format(prevTotal)})."
                )
            }

            // 2. Évolution par catégorie.
            val curCat = sumShares(current)
            val prevCat = sumShares(prevSameDays)
            val diffs = (curCat.keys + prevCat.keys).associateWith { (curCat[it] ?: 0) - (prevCat[it] ?: 0) }
            diffs.filter { (k, d) -> d >= 500 && d * 100 >= (prevCat[k] ?: 0) * 15 }
                .maxByOrNull { it.value }?.let { (k, d) ->
                    out += Insight(
                        InsightKind.CATEGORY_INCREASE, InsightTone.WARNING, "Hausse : ${catName(k)}",
                        "Tu as dépensé ${Money.format(d)} de plus en ${catName(k).lowercase()} ce mois-ci par rapport " +
                            "à la même période du mois précédent."
                    )
                }
            diffs.filter { (k, d) -> d <= -500 && prevCat[k] != null }
                .minByOrNull { it.value }?.let { (k, d) ->
                    out += Insight(
                        InsightKind.CATEGORY_DECREASE, InsightTone.POSITIVE, "Baisse : ${catName(k)}",
                        "Bravo : ${Money.format(-d)} de moins en ${catName(k).lowercase()} que le mois dernier à la même date."
                    )
                }
        }

        // 3. Catégorie la plus coûteuse du mois.
        if (current.size >= 3 && currentTotal > 0) {
            val shares = sumShares(current)
            shares.filterKeys { it != null }.maxByOrNull { it.value }?.let { (k, v) ->
                val pct = (v * 100.0 / currentTotal).roundToInt()
                if (pct >= 25) out += Insight(
                    InsightKind.TOP_CATEGORY, InsightTone.INFO, "Premier poste de dépense",
                    "${catName(k)} représente $pct % de tes dépenses ce mois-ci (${Money.format(v)})."
                )
            }
            val unclassified = shares[null] ?: 0
            val unclassifiedPct = (unclassified * 100.0 / currentTotal).roundToInt()
            if (unclassifiedPct >= 40) out += Insight(
                InsightKind.UNCLASSIFIED, InsightTone.INFO, "Dépenses sans catégorie",
                "$unclassifiedPct % de tes dépenses du mois (${Money.format(unclassified)}) n'ont pas de catégorie. " +
                    "En choisir une lors de l'achat rapide rend l'analyse par poste plus précise."
            )
        }

        // 4. Semaine inhabituelle.
        val weekStart = Periods.startOfWeek(today)
        val thisWeek = entries.filter { !dateOf(it).isBefore(weekStart) }.sumOf { it.amountCents }
        val previousWeeks = (1..4).map { w ->
            val s = weekStart.minusWeeks(w.toLong())
            entries.filter { val d = dateOf(it); !d.isBefore(s) && d.isBefore(s.plusWeeks(1)) }.sumOf { it.amountCents }
        }
        if (previousWeeks.count { it > 0 } >= 3) {
            val avg = previousWeeks.sum() / 4
            if (avg > 0 && thisWeek * 2 >= avg * 3 && thisWeek - avg >= 1000) {
                out += Insight(
                    InsightKind.UNUSUAL_WEEK, InsightTone.WARNING, "Semaine inhabituelle",
                    "Cette semaine, tu as déjà dépensé ${Money.format(thisWeek)}, contre ${Money.format(avg)} " +
                        "en moyenne les 4 semaines précédentes."
                )
            }
        }

        // 5. Achat inhabituellement élevé (7 derniers jours).
        val history = entries.sortedBy { it.dateMillis }
        if (history.size >= 6) {
            val recent = history.filter { ChronoUnit.DAYS.between(dateOf(it), today) in 0..6 }
            val older = history.filter { ChronoUnit.DAYS.between(dateOf(it), today) > 6 }
            if (older.size >= 5) {
                val median = median(older.map { it.amountCents })
                recent.filter { median > 0 && it.amountCents * 10 >= median * 25 }.maxByOrNull { it.amountCents }?.let { e ->
                    val ratio = BigDecimal.valueOf(e.amountCents).divide(BigDecimal.valueOf(median), 1, RoundingMode.HALF_UP)
                        .toPlainString().replace('.', ',')
                    val where = e.storeName?.let { " chez $it" } ?: ""
                    out += Insight(
                        InsightKind.UNUSUAL_PURCHASE, InsightTone.INFO, "Achat inhabituel",
                        "Ton achat du ${DateFormats.dayMonth(dateOf(e))}$where (${Money.format(e.amountCents)}) est $ratio fois " +
                            "plus élevé que ton panier habituel (${Money.format(median)})."
                    )
                }
            }
        }

        // 6. Projection de fin de mois et budget journalier.
        var projection: Long? = null
        val daysInMonth = month.lengthOfMonth()
        if (current.size >= 3 && (day >= 5 || prevAll.isNotEmpty())) {
            projection = BigDecimal.valueOf(currentTotal).multiply(BigDecimal.valueOf(daysInMonth.toLong()))
                .divide(BigDecimal.valueOf(day.toLong()), 0, RoundingMode.HALF_UP).toLong()
            val budget = input.monthlyBudgetCents
            if (budget != null && budget > 0 && day < daysInMonth) {
                out += if (projection > budget) Insight(
                    InsightKind.FORECAST, InsightTone.WARNING, "Projection de fin de mois",
                    "À ce rythme, tu dépenseras environ ${Money.formatRounded(projection)} ce mois-ci, soit " +
                        "${Money.formatRounded(projection - budget)} au-dessus de ton budget."
                ) else Insight(
                    InsightKind.FORECAST, InsightTone.POSITIVE, "Projection de fin de mois",
                    "À ce rythme, tu termineras le mois autour de ${Money.formatRounded(projection)}, dans ton budget de ${Money.formatRounded(budget)}."
                )
            }
        }
        input.monthlyBudgetCents?.takeIf { it > 0 }?.let { budget ->
            val remaining = budget - currentTotal
            val daysLeft = ChronoUnit.DAYS.between(today, month.atEndOfMonth()) + 1
            if (remaining > 0 && current.isNotEmpty()) {
                out += Insight(
                    InsightKind.DAILY_ALLOWANCE, InsightTone.INFO, "Reste à dépenser",
                    "Il te reste ${Money.format(remaining)} pour ce mois, soit ${Money.format(remaining / daysLeft)} par jour " +
                        "pendant $daysLeft jour${if (daysLeft > 1) "s" else ""}."
                )
            }
        }

        // 7. Nombreux petits passages.
        if (current.size >= 8) {
            val med = median(current.map { it.amountCents })
            if (med < 2000) out += Insight(
                InsightKind.FREQUENT_TRIPS, InsightTone.INFO, "Beaucoup de petits passages",
                "Tu as fait ${current.size} passages en magasin ce mois-ci pour un panier médian de ${Money.format(med)}. " +
                    "Regrouper tes achats en moins de passages limite les achats imprévus."
            )
        }

        // 8. Comparaison de prix entre magasins (articles des tickets, 90 derniers jours).
        val recentItems = entries.filter { ChronoUnit.DAYS.between(dateOf(it), today) <= 90 }.flatMap { it.items }
            .filter { it.storeName != null && it.unitPriceCents > 0 }
        recentItems.groupBy { it.key }.mapNotNull { (_, points) ->
            val byStore = points.groupBy { it.storeName!!.trim().lowercase() }.mapValues { (_, ps) -> ps.minOf { it.unitPriceCents } }
            if (byStore.size < 2) return@mapNotNull null
            val cheap = byStore.minBy { it.value }
            val dear = byStore.maxBy { it.value }
            val diff = dear.value - cheap.value
            if (diff >= 20 && diff * 10 >= dear.value) Triple(points, cheap, dear) else null
        }.sortedByDescending { (_, c, d) -> d.value - c.value }.take(2).forEach { (points, cheap, dear) ->
            fun display(storeKey: String) = points.first { it.storeName!!.trim().lowercase() == storeKey }.storeName!!.trim()
            out += Insight(
                InsightKind.PRICE_COMPARISON, InsightTone.INFO, "Comparaison de prix",
                "${points.first().name} : ${Money.format(cheap.value)} chez ${display(cheap.key)} contre " +
                    "${Money.format(dear.value)} chez ${display(dear.key)}."
            )
        }

        // 9. Économies réalisées grâce aux promotions.
        val savings = current.sumOf { it.discountCents }
        if (savings > 0) out += Insight(
            InsightKind.SAVINGS, InsightTone.POSITIVE, "Promotions",
            "Tu as économisé ${Money.format(savings)} grâce aux remises ce mois-ci."
        )

        // 10. Magasin principal.
        current.filter { !it.storeName.isNullOrBlank() }.groupBy { StatsCalculator.canonicalStore(it.storeName!!) }
            .maxByOrNull { (_, es) -> es.sumOf { it.amountCents } }?.let { (_, es) ->
                if (es.size >= 2) out += Insight(
                    InsightKind.TOP_STORE, InsightTone.INFO, "Magasin principal",
                    "Tu dépenses le plus chez ${es.first().storeName!!.trim()} : ${Money.format(es.sumOf { it.amountCents })} " +
                        "ce mois-ci en ${es.size} passages."
                )
            }

        // 11. Budgets par catégorie.
        val curCat = sumShares(current)
        input.categoryBudgets.forEach { (catId, budget) ->
            val spent = curCat[catId] ?: 0
            if (budget > 0 && spent > budget) out += Insight(
                InsightKind.CATEGORY_BUDGET, InsightTone.WARNING, "Budget ${catName(catId)} dépassé",
                "${Money.format(spent)} dépensés pour un budget de ${Money.format(budget)} (+${Money.format(spent - budget)})."
            ) else if (budget > 0 && spent * 100 >= budget * 80) out += Insight(
                InsightKind.CATEGORY_BUDGET, InsightTone.WARNING, "Budget ${catName(catId)} presque atteint",
                "${Money.format(spent)} dépensés sur ${Money.format(budget)} (${(spent * 100 / budget)} %)."
            )
        }

        // Estimations.
        val last = history.takeLast(10).map { it.amountCents }
        val nextTrip = if (last.size >= 3) median(last) else null
        val fullMonths = (1..3).map { month.minusMonths(it.toLong()) }
            .map { m -> entries.filter { YearMonth.from(dateOf(it)) == m }.sumOf { it.amountCents } }
            .filter { it > 0 }
        val nextMonth = if (fullMonths.isNotEmpty()) Money.average(fullMonths.sum(), fullMonths.size) else projection

        val order = listOf(InsightTone.WARNING, InsightTone.POSITIVE, InsightTone.INFO)
        return AssistantReport(
            insights = out.sortedBy { order.indexOf(it.tone) },
            nextTripEstimateCents = nextTrip,
            nextMonthEstimateCents = nextMonth,
            monthProjectionCents = projection,
            basedOnEntries = entries.size,
        )
    }

    private fun sumShares(entries: List<SpendEntry>): Map<Long?, Long> {
        val m = HashMap<Long?, Long>()
        entries.forEach { e -> e.categoryShares.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v } }
        return m
    }

    fun median(values: List<Long>): Long {
        if (values.isEmpty()) return 0
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
