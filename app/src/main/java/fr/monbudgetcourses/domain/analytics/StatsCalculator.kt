package fr.monbudgetcourses.domain.analytics

import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Vue analytique d'une dépense (un passage en magasin), indépendante de la base de données. */
data class SpendEntry(
    val expenseId: Long,
    val dateMillis: Long,
    val amountCents: Long,
    val storeName: String?,
    val source: String,
    /** Répartition du montant payé par catégorie ; la somme vaut exactement [amountCents]. */
    val categoryShares: Map<Long?, Long>,
    val discountCents: Long,
    val items: List<ItemPoint> = emptyList(),
)

data class ItemPoint(val key: String, val name: String, val unitPriceCents: Long, val storeName: String?)

data class CategoryTotal(val categoryId: Long?, val totalCents: Long, val share: Float)
data class StoreTotal(val name: String?, val totalCents: Long, val visits: Int) {
    val averageCents: Long get() = Money.average(totalCents, visits)
}
data class MonthTotal(val month: YearMonth, val totalCents: Long, val visits: Int)
data class DayTotal(val date: LocalDate, val totalCents: Long)

data class PeriodStats(
    val totalCents: Long,
    val visits: Int,
    val averageCents: Long,
    val discountCents: Long,
    val byCategory: List<CategoryTotal>,
    val byStore: List<StoreTotal>,
    val byMonth: List<MonthTotal>,
    val byDay: List<DayTotal>,
    val bySource: Map<String, Long>,
) {
    companion object {
        val EMPTY = PeriodStats(0, 0, 0, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())
    }
}

object StatsCalculator {

    fun inRange(entries: List<SpendEntry>, range: TimeRange) = entries.filter { it.dateMillis in range }

    fun total(entries: List<SpendEntry>, range: TimeRange): Long = entries.filter { it.dateMillis in range }.sumOf { it.amountCents }

    fun compute(entries: List<SpendEntry>, range: TimeRange, zone: ZoneId = Periods.zone): PeriodStats {
        val list = entries.filter { it.dateMillis in range }
        if (list.isEmpty()) return PeriodStats.EMPTY.copy(byMonth = months(range, zone).map { MonthTotal(it, 0, 0) })
        val total = list.sumOf { it.amountCents }

        val catMap = HashMap<Long?, Long>()
        list.forEach { e -> e.categoryShares.forEach { (k, v) -> catMap[k] = (catMap[k] ?: 0) + v } }
        val byCategory = catMap.filterValues { it != 0L }
            .map { (k, v) -> CategoryTotal(k, v, if (total > 0) v.toFloat() / total else 0f) }
            .sortedByDescending { it.totalCents }

        val byStore = list.groupBy { e -> e.storeName?.trim()?.takeIf { it.isNotEmpty() }?.let(::canonicalStore) }
            .map { (key, es) ->
                val display = if (key == null) null else es.firstNotNullOf { it.storeName?.trim()?.takeIf { s -> s.isNotEmpty() } }
                StoreTotal(display, es.sumOf { it.amountCents }, es.size)
            }
            .sortedByDescending { it.totalCents }

        val monthMap = list.groupBy { YearMonth.from(Periods.toLocalDate(it.dateMillis, zone)) }
        val byMonth = months(range, zone).map { m ->
            val es = monthMap[m].orEmpty()
            MonthTotal(m, es.sumOf { it.amountCents }, es.size)
        }

        val dayMap = list.groupBy { Periods.toLocalDate(it.dateMillis, zone) }
        val firstDay = Periods.toLocalDate(range.start, zone)
        val lastDay = Periods.toLocalDate(range.endExclusive - 1, zone)
        val byDay = if (java.time.temporal.ChronoUnit.DAYS.between(firstDay, lastDay) <= 62) {
            generateSequence(firstDay) { it.plusDays(1) }.takeWhile { !it.isAfter(lastDay) }
                .map { d -> DayTotal(d, dayMap[d].orEmpty().sumOf { it.amountCents }) }.toList()
        } else emptyList()

        return PeriodStats(
            totalCents = total,
            visits = list.size,
            averageCents = Money.average(total, list.size),
            discountCents = list.sumOf { it.discountCents },
            byCategory = byCategory,
            byStore = byStore,
            byMonth = byMonth,
            byDay = byDay,
            bySource = list.groupBy { it.source }.mapValues { (_, es) -> es.sumOf { it.amountCents } },
        )
    }

    /** Totaux mensuels pour une liste de mois (comparaison entre plusieurs mois). */
    fun monthlySeries(entries: List<SpendEntry>, months: List<YearMonth>, zone: ZoneId = Periods.zone): List<MonthTotal> {
        val byMonth = entries.groupBy { YearMonth.from(Periods.toLocalDate(it.dateMillis, zone)) }
        return months.map { m -> byMonth[m].orEmpty().let { es -> MonthTotal(m, es.sumOf { it.amountCents }, es.size) } }
    }

    fun lastMonths(count: Int, endInclusive: YearMonth): List<YearMonth> =
        (count - 1 downTo 0).map { endInclusive.minusMonths(it.toLong()) }

    private fun months(range: TimeRange, zone: ZoneId): List<YearMonth> {
        val first = YearMonth.from(Periods.toLocalDate(range.start, zone))
        val last = YearMonth.from(Periods.toLocalDate(range.endExclusive - 1, zone))
        val out = mutableListOf<YearMonth>()
        var m = first
        while (!m.isAfter(last) && out.size < 120) { out += m; m = m.plusMonths(1) }
        return out
    }

    /** Regroupe "CARREFOUR MARKET" et "Carrefour Market". */
    fun canonicalStore(name: String): String = fr.monbudgetcourses.core.text.TextNormalizer.key(name)
}
