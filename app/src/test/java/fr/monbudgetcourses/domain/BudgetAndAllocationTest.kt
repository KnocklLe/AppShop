package fr.monbudgetcourses.domain

import fr.monbudgetcourses.domain.allocation.AllocItem
import fr.monbudgetcourses.domain.allocation.CategoryAllocator
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.budget.BudgetLevel
import fr.monbudgetcourses.domain.products.CategoryKeys
import fr.monbudgetcourses.domain.products.ProductCategorizer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BudgetAndAllocationTest {

    @Test fun `exemple du cahier des charges 400 - 250 = 150`() {
        val s = BudgetCalculator.status(40000, 25000)
        assertEquals(15000L, s.remainingCents)
        assertEquals(BudgetLevel.OK, s.level)
        assertEquals(63, s.percentUsed)
    }

    @Test fun `seuils vert orange rouge`() {
        assertEquals(BudgetLevel.OK, BudgetCalculator.status(40000, 31999).level)
        assertEquals(BudgetLevel.WARNING, BudgetCalculator.status(40000, 32000).level)   // 80 % pile
        assertEquals(BudgetLevel.WARNING, BudgetCalculator.status(40000, 40000).level)   // atteint, pas dépassé
        assertEquals(BudgetLevel.EXCEEDED, BudgetCalculator.status(40000, 40001).level)
        assertEquals(BudgetLevel.NONE, BudgetCalculator.status(null, 1000).level)
        assertEquals(1L, BudgetCalculator.status(40000, 40001).overspentCents)
    }

    @Test fun `budget journalier jusqu a la fin du mois`() {
        // 150 € restants le 21 novembre : 10 jours (21 → 30 inclus) → 15 €/jour
        assertEquals(1500L, BudgetCalculator.dailyAllowance(15000, LocalDate.of(2026, 11, 21)))
    }

    @Test fun `repartition par categorie sans perte de centime`() {
        val r = CategoryAllocator.allocate(1001, null, listOf(AllocItem(1, 100), AllocItem(2, 100), AllocItem(3, 100)))
        assertEquals(1001L, r.values.sum())
        assertEquals(setOf(333L, 334L), r.values.toSet())
    }

    @Test fun `repartition avec remise et sans articles`() {
        val r = CategoryAllocator.allocate(900, 9, listOf(AllocItem(1, 500), AllocItem(2, 500), AllocItem(1, -100)))
        assertEquals(mapOf(1L to 450L, 2L to 450L), r)
        assertEquals(mapOf(7L to 3000L), CategoryAllocator.allocate(3000, 7, emptyList()))
    }

    @Test fun `categorisation automatique des produits`() {
        assertEquals(CategoryKeys.PRODUITS_LAITIERS, ProductCategorizer.categorize("LAIT DEMI ECREME 1L"))
        assertEquals(CategoryKeys.SURGELES, ProductCategorizer.categorize("Crème glacée vanille"))
        assertEquals(CategoryKeys.FRUITS_LEGUMES, ProductCategorizer.categorize("POMMES GOLDEN"))
        assertEquals(CategoryKeys.ENTRETIEN, ProductCategorizer.categorize("Lessive Persil 2L"))
        assertEquals(CategoryKeys.BOULANGERIE, ProductCategorizer.categorize("Baguette tradition"))
        assertEquals(CategoryKeys.BOISSONS, ProductCategorizer.categorize("COCA COLA 1,5L"))
        assertEquals(CategoryKeys.EPICERIE, ProductCategorizer.categorize("Tablette chocolat noir"))
        assertEquals(null, ProductCategorizer.categorize("Article mystère"))
    }
}
