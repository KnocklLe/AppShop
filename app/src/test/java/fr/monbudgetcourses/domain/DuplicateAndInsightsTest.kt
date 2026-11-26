package fr.monbudgetcourses.domain

import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.domain.analytics.InsightKind
import fr.monbudgetcourses.domain.analytics.InsightsEngine
import fr.monbudgetcourses.domain.analytics.InsightsInput
import fr.monbudgetcourses.domain.analytics.ItemPoint
import fr.monbudgetcourses.domain.analytics.SpendEntry
import fr.monbudgetcourses.domain.analytics.StatsCalculator
import fr.monbudgetcourses.domain.receipt.DuplicateDetector
import fr.monbudgetcourses.domain.receipt.DuplicateKind
import fr.monbudgetcourses.domain.receipt.ExistingExpense
import fr.monbudgetcourses.domain.receipt.ReceiptCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class DuplicateAndInsightsTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val day = LocalDate.of(2026, 11, 20)

    private fun existing(id: Long, amount: Long, store: String?, receipt: Boolean, time: LocalTime? = null, hash: Long? = null) =
        ExistingExpense(id, amount, day, time, store, receipt, hash, "dépense $id")

    @Test fun `meme ticket scanne deux fois`() {
        val m = DuplicateDetector.find(
            ReceiptCandidate(3250, day, LocalTime.of(18, 42), "Carrefour", null),
            listOf(existing(1, 3250, "CARREFOUR", true, LocalTime.of(18, 42)))
        )
        assertEquals(DuplicateKind.SAME_RECEIPT, m?.kind)
    }

    @Test fun `meme photo detectee par empreinte d image`() {
        val m = DuplicateDetector.find(
            ReceiptCandidate(1000, day.plusDays(3), null, null, 0b1011L),
            listOf(existing(1, 999, "Lidl", true, hash = 0b1001L))
        )
        assertEquals(DuplicateKind.SAME_RECEIPT, m?.kind)
    }

    @Test fun `achat rapide deja saisi pour le meme montant`() {
        val m = DuplicateDetector.find(
            ReceiptCandidate(3000, day, LocalTime.of(10, 0), "Lidl", null),
            listOf(existing(5, 3000, null, false))
        )
        assertEquals(DuplicateKind.SAME_PURCHASE, m?.kind)
        assertEquals(5L, m?.existing?.expenseId)
    }

    @Test fun `pas de doublon si magasin ou montant differents`() {
        assertNull(DuplicateDetector.find(ReceiptCandidate(3000, day, null, "Lidl", null), listOf(existing(1, 3000, "Auchan", true))))
        assertNull(DuplicateDetector.find(ReceiptCandidate(3001, day, null, "Lidl", null), listOf(existing(1, 3000, "Lidl", true))))
        assertNull(DuplicateDetector.find(
            ReceiptCandidate(3000, day, LocalTime.of(9, 0), "Lidl", null),
            listOf(existing(1, 3000, "Lidl", true, LocalTime.of(19, 0)))
        ))
    }

    private fun entry(id: Long, date: LocalDate, amount: Long, cat: Long?, store: String? = null, items: List<ItemPoint> = emptyList(), discount: Long = 0) =
        SpendEntry(id, Periods.toMillis(date, LocalTime.NOON, zone), amount, store, "QUICK", mapOf(cat to amount), discount, items)

    @Test fun `conseil hausse de categorie comme dans le cahier des charges`() {
        val today = LocalDate.of(2026, 11, 20)
        val entries = listOf(
            entry(1, LocalDate.of(2026, 10, 5), 10000, 2),     // viandes : 100 € en octobre avant le 20
            entry(2, LocalDate.of(2026, 10, 25), 5000, 2),     // après le 20 : non comparé
            entry(3, LocalDate.of(2026, 11, 3), 8000, 2),
            entry(4, LocalDate.of(2026, 11, 12), 6500, 2),     // 145 € en novembre
            entry(5, LocalDate.of(2026, 11, 12), 2000, 1),
        )
        val report = InsightsEngine.analyze(InsightsInput(entries, today, 40000, null, mapOf(1L to "Épicerie", 2L to "Viandes et poissons"), emptyMap(), zone))
        val increase = report.insights.first { it.kind == InsightKind.CATEGORY_INCREASE }
        assertTrue(increase.message, increase.message.startsWith("Tu as dépensé 45,00 € de plus en viandes et poissons ce mois-ci"))
        assertNotNull(report.insights.firstOrNull { it.kind == InsightKind.MONTH_COMPARISON })
        assertNotNull(report.insights.firstOrNull { it.kind == InsightKind.FORECAST })
    }

    @Test fun `non classe jamais presente comme premier poste`() {
        val today = LocalDate.of(2026, 11, 20)
        val entries = listOf(
            entry(1, LocalDate.of(2026, 11, 2), 5000, null),
            entry(2, LocalDate.of(2026, 11, 5), 4000, null),
            entry(3, LocalDate.of(2026, 11, 8), 2000, 3),
        )
        val report = InsightsEngine.analyze(InsightsInput(entries, today, null, null, mapOf(3L to "Boissons"), emptyMap(), zone))
        val top = report.insights.firstOrNull { it.kind == InsightKind.TOP_CATEGORY }
        assertTrue(top == null || top.message.startsWith("Boissons"))
        assertNotNull(report.insights.firstOrNull { it.kind == InsightKind.UNCLASSIFIED })
    }

    @Test fun `aucun conseil sans donnees`() {
        val report = InsightsEngine.analyze(InsightsInput(emptyList(), day, 40000, null, emptyMap(), emptyMap(), zone))
        assertTrue(report.insights.isEmpty())
        assertNull(report.nextTripEstimateCents)
    }

    @Test fun `comparaison de prix entre magasins et estimation des prochaines courses`() {
        val today = LocalDate.of(2026, 11, 20)
        val lait = { store: String, price: Long -> ItemPoint("lait demi ecreme", "Lait demi-écrémé", price, store) }
        val entries = listOf(
            entry(1, today.minusDays(10), 3000, 1, "Lidl", listOf(lait("Lidl", 99))),
            entry(2, today.minusDays(5), 4000, 1, "Carrefour", listOf(lait("Carrefour", 125))),
            entry(3, today.minusDays(2), 5000, 1, "Lidl"),
        )
        val report = InsightsEngine.analyze(InsightsInput(entries, today, null, null, mapOf(1L to "Épicerie"), emptyMap(), zone))
        val price = report.insights.first { it.kind == InsightKind.PRICE_COMPARISON }
        assertEquals("Lait demi-écrémé : 0,99 € chez Lidl contre 1,25 € chez Carrefour.", price.message)
        assertEquals(4000L, report.nextTripEstimateCents)
    }

    @Test fun `statistiques par magasin categorie et mois`() {
        val entries = listOf(
            entry(1, LocalDate.of(2026, 11, 2), 3000, 1, "Lidl"),
            entry(2, LocalDate.of(2026, 11, 9), 5000, 2, "LIDL"),
            entry(3, LocalDate.of(2026, 11, 10), 2000, 2, "Auchan"),
            entry(4, LocalDate.of(2026, 10, 10), 9999, 2, "Auchan"),
        )
        val s = StatsCalculator.compute(entries, Periods.monthRange(YearMonth.of(2026, 11), zone), zone)
        assertEquals(10000L, s.totalCents)
        assertEquals(3, s.visits)
        assertEquals(3333L, s.averageCents)
        assertEquals("Lidl", s.byStore.first().name)
        assertEquals(8000L, s.byStore.first().totalCents)
        assertEquals(2L, s.byCategory.first().categoryId)
        assertEquals(30, s.byDay.size)
    }
}
