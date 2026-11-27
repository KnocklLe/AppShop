package fr.monbudgetcourses.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergerTest {
    private fun exp(uid: String, amount: Long, updated: Long, list: String? = null) =
        SyncExpense(uid = uid, amountCents = amount, dateMillis = 1000, source = "QUICK", listUid = list, createdAt = 0, updatedAt = updated)

    private fun list(uid: String, name: String, updated: Long) = SyncList(uid = uid, name = name, createdAt = 0, updatedAt = updated)

    @Test fun `union des enregistrements des deux appareils`() {
        val m = SyncMerger.merge(SyncFile(expenses = listOf(exp("a", 100, 1))), SyncFile(expenses = listOf(exp("b", 200, 1))))
        assertEquals(setOf("a", "b"), m.expenses.map { it.uid }.toSet())
    }

    @Test fun `la modification la plus recente l emporte quel que soit le sens`() {
        val local = SyncFile(lists = listOf(list("l", "Courses", 10)))
        val remote = SyncFile(lists = listOf(list("l", "Courses du samedi", 20)))
        assertEquals("Courses du samedi", SyncMerger.merge(local, remote).lists.single().name)
        assertEquals("Courses du samedi", SyncMerger.merge(remote, local).lists.single().name)
    }

    @Test fun `une suppression efface les versions anterieures mais pas une modification posterieure`() {
        val deleted = SyncFile(tombstones = listOf(SyncTombstone("a", "expense", 50)))
        assertTrue(SyncMerger.merge(SyncFile(expenses = listOf(exp("a", 100, 40))), deleted).expenses.isEmpty())
        assertEquals(1, SyncMerger.merge(SyncFile(expenses = listOf(exp("a", 100, 60))), deleted).expenses.size)
        assertEquals(1, SyncMerger.merge(SyncFile(expenses = listOf(exp("a", 100, 40))), deleted).tombstones.size)
    }

    @Test fun `egalite de date resolue de facon identique sur tous les appareils`() {
        val x = SyncFile(expenses = listOf(exp("a", 100, 5)))
        val y = SyncFile(expenses = listOf(exp("a", 999, 5)))
        assertEquals(SyncMerger.merge(x, y), SyncMerger.merge(y, x))
    }

    @Test fun `une liste ne garde qu une seule depense rattachee`() {
        val a = SyncFile(lists = listOf(list("l", "L", 1)), expenses = listOf(exp("e1", 100, 10, "l")))
        val b = SyncFile(lists = listOf(list("l", "L", 1)), expenses = listOf(exp("e2", 120, 20, "l")))
        val m = SyncMerger.merge(a, b)
        assertEquals("l", m.expenses.first { it.uid == "e2" }.listUid)
        assertNull(m.expenses.first { it.uid == "e1" }.listUid)
    }

    @Test fun `reference vers une categorie supprimee retiree`() {
        val a = SyncFile(
            categories = listOf(SyncCategory("c", "Bio", null, "eco", 0, 0, null, 1)),
            expenses = listOf(SyncExpense(uid = "e", amountCents = 1, dateMillis = 0, categoryUid = "c", source = "QUICK", createdAt = 0, updatedAt = 1)),
        )
        val m = SyncMerger.merge(a, SyncFile(tombstones = listOf(SyncTombstone("c", "category", 5))))
        assertTrue(m.categories.isEmpty())
        assertNull(m.expenses.single().categoryUid)
    }

    @Test fun `budgets les plus recents conserves`() {
        val m = SyncMerger.merge(SyncFile(budgets = SyncBudgets(40000, null, 10)), SyncFile(budgets = SyncBudgets(35000, 9000, 20)))
        assertEquals(SyncBudgets(35000, 9000, 20), m.budgets)
    }

    @Test fun `fichier encode puis relu a l identique`() {
        val f = SyncFile(expenses = listOf(exp("a", 100, 1)), tombstones = listOf(SyncTombstone("z", "list", 3)))
        assertEquals(f, SyncJson.decode(SyncJson.encode(f)))
    }
}
