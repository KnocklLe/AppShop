package fr.monbudgetcourses.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.products.CategoryKeys
import fr.monbudgetcourses.domain.receipt.DraftItem
import fr.monbudgetcourses.domain.receipt.DuplicateDetector
import fr.monbudgetcourses.domain.receipt.DuplicateKind
import fr.monbudgetcourses.domain.receipt.ReceiptCandidate
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class DataLayerTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var c: AppContainer

    @Before fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = AppDatabase.inMemory(context)
        c = AppContainer(context, db)
        c.categories.ensureDefaults()
    }

    @After fun tearDown() { db.close() }

    private val month get() = Periods.monthRange(YearMonth.now())
    private suspend fun monthSpent() = c.expenses.sumBetween(month)

    @Test fun `achat rapide de 30 euros deduit du budget puis suppression`() = runBlocking {
        val id = c.expenses.addQuick(3000, "Lidl", null, System.currentTimeMillis(), null)
        assertEquals(3000L, monthSpent())
        val status = BudgetCalculator.status(40000, monthSpent())
        assertEquals(37000L, status.remainingCents)
        val saved = c.expenses.get(id)!!
        assertEquals(ExpenseSource.QUICK, saved.expense.source)
        assertEquals("Lidl", saved.expense.storeName)
        c.expenses.delete(id)
        assertEquals(0L, monthSpent())
    }

    @Test fun `categories par defaut creees une seule fois`() = runBlocking {
        c.categories.ensureDefaults()
        assertEquals(10, c.categories.getAll().size)
    }

    @Test fun `liste terminee deux fois ne cree qu une seule depense`() = runBlocking {
        val listId = c.lists.create("Courses semaine", 5000)
        c.lists.addItem(listId, "Lait demi-écrémé", null, 2000, 95)
        c.lists.addItem(listId, "Baguette", null, 1000, 110)
        val items = db.shoppingListDao().getItems(listId)
        // Catégorisation automatique
        assertEquals(c.categories.idForKey(CategoryKeys.PRODUITS_LAITIERS), items.first { it.name.startsWith("Lait") }.categoryId)
        c.lists.setChecked(items[0], true)

        c.lists.finish(listId, 190, "Carrefour", System.currentTimeMillis(), null)
        assertEquals(190L, monthSpent())
        // Modification de la liste puis nouvelle validation : mise à jour, pas de doublon.
        c.lists.setChecked(items[1], true)
        c.lists.finish(listId, 300, "Carrefour", System.currentTimeMillis(), null)
        assertEquals(300L, monthSpent())
        val all = c.expenses.observeAll().first()
        assertEquals(1, all.size)
        assertEquals(2, all.single().items.size)
        assertEquals(ExpenseSource.LIST, all.single().expense.source)

        // Supprimer la liste conserve la dépense dans l'historique.
        c.lists.delete(listId)
        val after = c.expenses.observeAll().first().single()
        assertNull(after.expense.listId)
        assertEquals(300L, monthSpent())
    }

    @Test fun `ticket valide puis detection du doublon et rattachement a un achat rapide`() = runBlocking {
        val today = LocalDate.now()
        val draft = ReceiptDraft(
            storeName = "Carrefour Market", date = today, time = LocalTime.of(18, 42),
            items = listOf(
                DraftItem(1, "Lait", null, 2000, 95, 190),
                DraftItem(2, "Remise", null, 1000, -50, -50, isDiscount = true),
            ),
            totalTtcCents = 140, paidCents = 140, imageHash = 0x0F0FL,
        )
        val id = c.expenses.saveReceipt(draft)
        val saved = c.expenses.get(id)!!
        assertEquals(ExpenseSource.RECEIPT, saved.expense.source)
        assertEquals(50L, saved.expense.discountCents)
        assertNotNull(saved.receipt)
        assertTrue(saved.receipt!!.hasTime)
        assertEquals(1, c.expenses.observeReceipts().first().size)

        val match = DuplicateDetector.find(
            ReceiptCandidate(140, today, LocalTime.of(18, 43), "CARREFOUR MARKET", null),
            c.expenses.duplicateCandidates(today, null),
        )
        assertEquals(DuplicateKind.SAME_RECEIPT, match?.kind)

        // Achat rapide saisi, puis ticket du même achat : rattachement → toujours une seule dépense.
        val quick = c.expenses.addQuick(2500, null, null, Periods.toMillis(today, LocalTime.of(10, 0)), null)
        val m2 = DuplicateDetector.find(ReceiptCandidate(2500, today, LocalTime.of(10, 5), "Lidl", null), c.expenses.duplicateCandidates(today, null))
        assertEquals(DuplicateKind.SAME_PURCHASE, m2?.kind)
        c.expenses.saveReceipt(ReceiptDraft(storeName = "Lidl", date = today, totalTtcCents = 2500), attachToExpenseId = quick)
        assertEquals(2, c.expenses.observeAll().first().size)
        assertEquals(140L + 2500L, monthSpent())
        assertEquals(ExpenseSource.RECEIPT, c.expenses.get(quick)!!.expense.source)
    }

    @Test fun `statistiques par categorie sans double comptage`() = runBlocking {
        val laitiers = c.categories.idForKey(CategoryKeys.PRODUITS_LAITIERS)
        val boissons = c.categories.idForKey(CategoryKeys.BOISSONS)
        c.expenses.saveReceipt(
            ReceiptDraft(
                storeName = "Auchan", date = LocalDate.now(),
                items = listOf(DraftItem(1, "Lait", laitiers, 1000, 600, 600), DraftItem(2, "Eau", boissons, 1000, 400, 400)),
                totalTtcCents = 1000, paidCents = 900, // bon d'achat de 1 €
            )
        )
        val entry = c.expenses.observeAll().first().single().toSpendEntry()
        assertEquals(900L, entry.amountCents)
        assertEquals(900L, entry.categoryShares.values.sum())
        assertEquals(540L, entry.categoryShares[laitiers])
        assertEquals(360L, entry.categoryShares[boissons])
    }

    @Test fun `suppression d une categorie rend les articles non classes`() = runBlocking {
        val listId = c.lists.create("Test", null)
        c.lists.addItem(listId, "Coca cola", null, 1000, 150)
        val cat = c.categories.getAll().first { it.key == CategoryKeys.BOISSONS }
        c.categories.delete(cat)
        assertNull(db.shoppingListDao().getItems(listId).single().categoryId)
    }

    @Test fun `sauvegarde puis restauration completes`() = runBlocking {
        c.settings.setMonthlyBudget(40000)
        c.expenses.addQuick(1234, "Monoprix", null, System.currentTimeMillis(), "test")
        val listId = c.lists.create("Liste", null)
        c.lists.addItem(listId, "Pain", null, 1000, 120)
        val file = File(context.cacheDir, "backup_test.zip")
        val summary = c.backup.backup(Uri.fromFile(file))
        assertEquals(1, summary.expenses)
        assertTrue(file.length() > 0)

        // Données modifiées après la sauvegarde…
        c.expenses.addQuick(9999, "Autre", null, System.currentTimeMillis(), null)
        c.settings.setMonthlyBudget(10000)
        // …puis restauration : retour exact à l'état sauvegardé.
        c.backup.restore(Uri.fromFile(file))
        val all = c.expenses.observeAll().first()
        assertEquals(1, all.size)
        assertEquals(1234L, all.single().expense.amountCents)
        assertEquals("test", all.single().expense.note)
        assertEquals(1, db.shoppingListDao().getItems(listId).size)
        assertEquals(40000L, c.settings.current().monthlyBudgetCents)
    }

    @Test fun `export csv lisible`() = runBlocking {
        c.expenses.addQuick(3050, "Lidl; centre", null, System.currentTimeMillis(), null)
        val file = File(context.cacheDir, "export.csv")
        val n = c.exports.exportExpensesCsv(Uri.fromFile(file), null)
        assertEquals(1, n)
        val text = file.readText(Charsets.UTF_8).removePrefix("﻿")
        val lines = text.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Date;Heure;Magasin"))
        assertTrue(lines[1], lines[1].contains("\"Lidl; centre\";Non classé;Achat rapide;30,50;0,00"))
    }
}
