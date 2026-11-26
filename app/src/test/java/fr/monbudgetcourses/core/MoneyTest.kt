package fr.monbudgetcourses.core

import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    private val nbsp = ' '
    private val nnbsp = ' '

    @Test fun `format en euros a la francaise`() {
        assertEquals("30,00${nbsp}€", Money.format(3000))
        assertEquals("0,05${nbsp}€", Money.format(5))
        assertEquals("1${nnbsp}234,56${nbsp}€", Money.format(123456))
        assertEquals("-2,50${nbsp}€", Money.format(-250))
        assertEquals("+4,00${nbsp}€", Money.format(400, showPlus = true))
        assertEquals("30${nbsp}€", Money.formatShort(3000))
        assertEquals("30,50${nbsp}€", Money.formatShort(3050))
    }

    @Test fun `saisie utilisateur`() {
        assertEquals(3000L, Money.parse("30"))
        assertEquals(3050L, Money.parse("30,5"))
        assertEquals(3050L, Money.parse("30.50"))
        assertEquals(123456L, Money.parse("1 234,56 €"))
        assertEquals(-200L, Money.parse("-2,00"))
        assertEquals(1235L, Money.parse("12,345"))   // arrondi au centime supérieur (HALF_UP)
        assertEquals(50L, Money.parse(",5"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("12,3,4a"))
    }

    @Test fun `pas d erreur d arrondi sur les sommes`() {
        // 0,10 € ajouté 10 fois = exactement 1,00 € (contrairement aux Double).
        var total = 0L
        repeat(10) { total += Money.parse("0,10")!! }
        assertEquals(100L, total)
        // 3 × 0,333 kg à 2,99 €/kg
        assertEquals(100L, Money.lineTotal(299, 333) + Money.lineTotal(299, 333) + Money.lineTotal(299, 333) - 200)
    }

    @Test fun `total de ligne et prix unitaire`() {
        assertEquals(190L, Money.lineTotal(95, 2000))
        assertEquals(311L, Money.lineTotal(249, 1250))   // 3,1125 -> 3,11
        assertEquals(212L, Money.lineTotal(399, 532))    // 2,12268 -> 2,12
        assertEquals(95L, Money.unitFromTotal(190, 2000))
        assertEquals(333L, Money.average(1000, 3))
    }

    @Test fun quantites() {
        assertEquals("1", Quantity.format(1000))
        assertEquals("0,532", Quantity.format(532))
        assertEquals("1,5", Quantity.format(1500))
        assertEquals(1500L, Quantity.parse("1,5"))
        assertEquals(2000L, Quantity.parse("2"))
        assertNull(Quantity.parse("0"))
        assertNull(Quantity.parse("-1"))
    }
}
