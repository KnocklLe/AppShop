package fr.monbudgetcourses.domain

import fr.monbudgetcourses.domain.receipt.OcrLine
import fr.monbudgetcourses.domain.receipt.OcrRowAssembler
import fr.monbudgetcourses.domain.receipt.ReceiptField
import fr.monbudgetcourses.domain.receipt.ReceiptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ReceiptParserTest {
    private val today = LocalDate.of(2026, 11, 26)

    @Test fun `ticket carrefour complet avec quantites poids et remise`() {
        val text = """
            CARREFOUR MARKET
            12 RUE DE LA REPUBLIQUE
            69002 LYON
            TEL 04 78 00 00 00
            26/11/2026 18:42
            LAIT DEMI ECREME 1L
               2 x 0,95 €               1,90 €
            BAGUETTE TRADITION          1,10 A
            POMMES GOLDEN
               1,250 kg x 2,49 €/kg     3,11
            REMISE IMMEDIATE           -0,50
            YAOURT NATURE X8            2,35
            SOUS TOTAL                  7,96
            TOTAL                       7,96
            CB                          7,96
            TVA 5,5%  7,55  0,41  7,96
            MERCI DE VOTRE VISITE
        """.trimIndent()
        val r = ReceiptParser.parseText(text, today)
        assertEquals("Carrefour Market", r.storeName)
        assertEquals("12 Rue de la Republique, 69002 Lyon", r.storeAddress)
        assertEquals(LocalDate.of(2026, 11, 26), r.date)
        assertEquals(LocalTime.of(18, 42), r.time)
        assertEquals(5, r.items.size)
        val lait = r.items[0]
        assertEquals("Lait demi ecreme 1L", lait.name)
        assertEquals(2000L, lait.quantityMilli)
        assertEquals(95L, lait.unitPriceCents)
        assertEquals(190L, lait.totalCents)
        val pommes = r.items[2]
        assertEquals(1250L, pommes.quantityMilli)
        assertEquals(249L, pommes.unitPriceCents)
        assertEquals(311L, pommes.totalCents)
        assertTrue(r.items[3].isDiscount)
        assertEquals(-50L, r.items[3].totalCents)
        assertEquals(796L, r.totalTtcCents)
        assertEquals(796L, r.subtotalCents)
        assertEquals(796L, r.paidCents)
        assertEquals(50L, r.discountCents)
        assertEquals(796L, r.itemsSumCents)
        assertTrue("Rien d'incertain attendu : ${r.uncertainFields}", r.uncertainFields.isEmpty())
    }

    @Test fun `texte OCR reel ML Kit avec espaces et lettres parasites`() {
        // Texte réellement produit par ML Kit sur l'émulateur (photo du ticket Carrefour).
        val text = """
            CARREFOUR MARKET
            12 RUE DE LA REPUBLIQUE
            69002 LYON
            TEL 4 78 00 00 00
            26/11/ 2026   18:42
            LAIT DEMI   ECREME 1L
            2 x O, 95 EUR   1,90
            BAGUETTE TRADITION   1, 10 A
            POMMES GOLDEN
            1,250 kg x 2, 49 EUR/kg   3,11
            YAOURT NATURE X8   2,35
            COCA COLA 1,5L   1,79
            LESSIVE PERSIL 2L   8,99
            REMISE IMMEDIATE   -0,50
            TOTAL   18,74
            CB   18,74
            TVA 5, 5% 12,97   0,71
            TVA 20%   4,23   0, 85
            MERCI DE VOTRE VISITE
        """.trimIndent()
        val r = ReceiptParser.parseText(text, today)
        assertEquals("Carrefour Market", r.storeName)
        assertEquals(LocalDate.of(2026, 11, 26), r.date)
        assertEquals(LocalTime.of(18, 42), r.time)
        assertEquals(7, r.items.size)
        assertEquals("Lait demi ecreme 1L", r.items[0].name)
        assertEquals(2000L, r.items[0].quantityMilli)
        assertEquals(95L, r.items[0].unitPriceCents)
        assertEquals(110L, r.items[1].totalCents)
        assertEquals(1250L, r.items[2].quantityMilli)
        assertEquals(1874L, r.itemsSumCents)
        assertEquals(1874L, r.totalTtcCents)
        assertEquals(1874L, r.paidCents)
    }

    @Test fun `ticket lidl avec quantite sous l article et date en pied`() {
        val text = """
            LIDL
            Rue du Commerce 5
            75015 Paris
            Lait demi-écrémé          1,90 A
            2 x 0,95
            Bananes                    1,49 A
            Pain complet               0,99 A
            Total                      4,38
            Payé CB                    4,38
            Rendu                      0,00
            20.11.26 10:15
        """.trimIndent()
        val r = ReceiptParser.parseText(text, today)
        assertEquals("Lidl", r.storeName)
        assertEquals(LocalDate.of(2026, 11, 20), r.date)
        assertEquals(LocalTime.of(10, 15), r.time)
        assertEquals(3, r.items.size)
        assertEquals(2000L, r.items[0].quantityMilli)
        assertEquals(95L, r.items[0].unitPriceCents)
        assertEquals("Lait demi-écrémé", r.items[0].name)
        assertEquals(438L, r.totalTtcCents)
        assertEquals(438L, r.paidCents)
        assertFalse(ReceiptField.ITEMS in r.uncertainFields)
    }

    @Test fun `ticket partiellement illisible signale les incertitudes`() {
        val text = """
            E.LECLERC
            ZAC DES PRES
            C0CA C0LA 1,5L      1,8O
            @#!! %%             2,15
            JAMB0N BLANC X4     3,4S
                     ,,,        1,05
            TOTAL A PAYER       8,4O
            CARTE BANCAIRE      8,40
        """.trimIndent()
        val r = ReceiptParser.parseText(text, today)
        assertEquals("E.Leclerc", r.storeName)
        assertEquals(840L, r.totalTtcCents)
        assertEquals(840L, r.paidCents)
        assertEquals(4, r.items.size)
        assertEquals(180L, r.items[0].totalCents)
        assertEquals(345L, r.items[2].totalCents)
        assertEquals("Jambon blanc x4", r.items[2].name)
        assertTrue(r.items[1].uncertain)
        assertTrue(ReceiptField.ITEMS in r.uncertainFields)        // somme 8,45 ≠ 8,40
        assertTrue(ReceiptField.DATE in r.uncertainFields)         // pas de date lisible
        assertTrue(r.warnings.any { it.contains("diffère du total") })
        assertTrue(r.isUsable)
    }

    @Test fun `total absent mais paiement carte present`() {
        val r = ReceiptParser.parseText("SUPER U\nPAIN 1,20\nLAIT 0,99\nCB 2,19", today)
        assertEquals("Super U", r.storeName)
        assertNull(r.totalTtcCents)
        assertEquals(219L, r.paidCents)
        assertEquals(219L, r.amountToRecordCents)
        assertTrue(ReceiptField.TOTAL in r.uncertainFields)
    }

    @Test fun `especes avec rendu monnaie`() {
        val r = ReceiptParser.parseText("FRANPRIX\nPOULET ROTI 9,90\nEAU 6X1,50L 2,40\nTOTAL 12,30\nESPECES 20,00\nRENDU 7,70", today)
        assertEquals(1230L, r.totalTtcCents)
        assertEquals(1230L, r.paidCents)
        assertEquals(2, r.items.size)
        assertEquals(1000L, r.items[1].quantityMilli)   // "6X1,50L" n'est pas une quantité
        assertEquals(240L, r.items[1].totalCents)
    }

    @Test fun `bon d achat apres le total reduit le montant paye`() {
        val r = ReceiptParser.parseText("MONOPRIX\nFROMAGE 4,50\nVIN ROUGE 8,00\nTOTAL 12,50\nBON D'ACHAT 5,00\nCB 7,50", today)
        assertEquals(1250L, r.totalTtcCents)
        assertEquals(750L, r.paidCents)
        assertEquals(750L, r.amountToRecordCents)
    }

    @Test fun `ticket illisible inexploitable`() {
        val r = ReceiptParser.parseText("x#@!\n~~~~\n", today)
        assertFalse(r.isUsable)
        assertTrue(ReceiptField.TOTAL in r.uncertainFields)
    }

    @Test fun `date future rejetee`() {
        val r = ReceiptParser.parseText("AUCHAN\n12/01/2031\nPAIN 1,00\nTOTAL 1,00", today)
        assertNull(r.date)
    }

    @Test fun `reconstitution des lignes a partir des colonnes OCR`() {
        // Colonne des libellés et colonne des prix séparées, légère inclinaison.
        val lines = listOf(
            OcrLine("INTERMARCHE", 100f, 10f, 400f, 40f),
            OcrLine("BEURRE DOUX", 20f, 100f, 220f, 130f),
            OcrLine("OEUFS X12", 20f, 150f, 200f, 180f),
            OcrLine("TOTAL", 20f, 200f, 120f, 230f),
            OcrLine("2,15", 420f, 104f, 480f, 134f),
            OcrLine("3,20", 420f, 155f, 480f, 185f),
            OcrLine("5,35", 420f, 204f, 480f, 234f),
        )
        val rows = OcrRowAssembler.assemble(lines)
        assertEquals(listOf("INTERMARCHE", "BEURRE DOUX   2,15", "OEUFS X12   3,20", "TOTAL   5,35"), rows.map { it.text })
        val r = ReceiptParser.parse(lines, today)
        assertEquals("Intermarché", r.storeName)
        assertEquals(535L, r.totalTtcCents)
        assertEquals(2, r.items.size)
        assertTrue(ReceiptField.ITEMS !in r.uncertainFields)
    }

    @Test fun `faible confiance OCR marque l article comme incertain`() {
        val lines = listOf(
            OcrLine("LIDL", 0f, 0f, 100f, 30f, confidence = 0.95f),
            OcrLine("SAUMON FUME", 0f, 50f, 200f, 80f, confidence = 0.42f),
            OcrLine("4,99", 300f, 50f, 360f, 80f, confidence = 0.9f),
            OcrLine("TOTAL", 0f, 100f, 100f, 130f, confidence = 0.95f),
            OcrLine("4,99", 300f, 100f, 360f, 130f, confidence = 0.95f),
        )
        val r = ReceiptParser.parse(lines, today)
        assertTrue(r.items.single().uncertain)
        assertTrue(ReceiptField.ITEMS in r.uncertainFields)
    }
}
