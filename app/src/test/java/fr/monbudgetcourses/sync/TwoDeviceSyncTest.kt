package fr.monbudgetcourses.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.repo.CategoryRepository
import fr.monbudgetcourses.data.repo.ExpenseRepository
import fr.monbudgetcourses.data.repo.ListRepository
import fr.monbudgetcourses.data.repo.ProductRepository
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import fr.monbudgetcourses.domain.receipt.DraftItem
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Dépôt distant en mémoire, avec possibilité de simuler un autre appareil qui écrit au même moment. */
class MemoryRemote : SyncRemote {
    var text: String? = null
    var version = 0
    var writes = 0
    val images = HashMap<String, ByteArray>()
    var interfereOnce: (() -> Unit)? = null

    override suspend fun checkAccess() {}
    override suspend fun readData() = text?.let { RemoteFile(it, version.toString()) }
    override suspend fun writeData(text: String, previousSha: String?): Boolean {
        interfereOnce?.let { interfereOnce = null; it() }
        if ((this.text == null && previousSha != null) || (this.text != null && previousSha != version.toString())) return false
        this.text = text; version++; writes++
        return true
    }
    override suspend fun listImages() = images.keys.toSet()
    override suspend fun uploadImage(name: String, bytes: ByteArray) { images[name] = bytes }
    override suspend fun downloadImage(name: String) = images[name]
}

class MemoryBudgets : BudgetStore {
    var value = SyncBudgets()
    override suspend fun read() = value
    override suspend fun write(budgets: SyncBudgets) { value = budgets }
}

/** Un « téléphone » : sa propre base, ses photos, ses budgets. */
class Device(context: Context, name: String) {
    val db = AppDatabase.inMemory(context)
    val images = ReceiptImageStore(File(context.cacheDir, "images_$name").apply { deleteRecursively() })
    val budgets = MemoryBudgets()
    val categories = CategoryRepository(db)
    val products = ProductRepository(db, categories)
    val expenses = ExpenseRepository(db, images, products) {}
    val lists = ListRepository(db, products, expenses)
    val engine = SyncEngine(db, images, budgets)

    suspend fun sync(remote: SyncRemote) = engine.sync(remote)
    suspend fun all() = expenses.observeAll().first()
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class TwoDeviceSyncTest {
    private lateinit var a: Device
    private lateinit var b: Device
    private val remote = MemoryRemote()

    @Before fun setUp() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        a = Device(ctx, "a"); b = Device(ctx, "b")
        a.categories.ensureDefaults(); b.categories.ensureDefaults()
    }

    @After fun tearDown() { a.db.close(); b.db.close() }

    private fun pause() = Thread.sleep(5)

    @Test fun `les donnees d un appareil arrivent sur l autre sans doublon`() = runBlocking {
        a.expenses.addQuick(3000, "Lidl", null, System.currentTimeMillis(), "rapide")
        val listId = a.lists.create("Courses", 5000)
        a.lists.addItem(listId, "Lait demi-écrémé", null, 2000, 95)
        a.lists.addItem(listId, "Baguette", null, 1000, 110)
        a.lists.finish(listId, 300, "Carrefour", System.currentTimeMillis(), null)
        val photo = a.images.file("ticket_x.jpg").apply { writeBytes(ByteArray(500) { it.toByte() }) }
        a.expenses.saveReceipt(
            ReceiptDraft(
                storeName = "Auchan", date = LocalDate.now(), imageFile = "ticket_x.jpg",
                items = listOf(DraftItem(1, "Pommes", a.categories.idForKey("fruits_legumes"), 1000, 249, 249)), totalTtcCents = 249,
            )
        )
        a.sync(remote)
        val report = b.sync(remote)

        assertEquals(3, b.all().size)
        assertEquals(3549L, b.expenses.sumBetween(Periods.monthRange(YearMonth.now())))
        assertEquals(10, b.categories.getAll().size) // catégories par défaut fusionnées, pas dupliquées
        val bList = b.lists.observeSummaries().first().single()
        assertEquals("Courses", bList.list.name)
        assertEquals(2, bList.itemCount)
        assertEquals(300L, bList.expense!!.amountCents) // lien liste ↔ dépense conservé
        val receipt = b.all().first { it.receipt != null }
        assertEquals("Fruits et légumes", b.categories.getAll().first { it.id == receipt.items.single().categoryId }.name)
        assertArrayEquals(photo.readBytes(), b.images.file("ticket_x.jpg").readBytes())
        assertTrue(report.received > 0)
    }

    @Test fun `modification puis suppression propagees`() = runBlocking {
        val id = a.expenses.addQuick(1000, "Monoprix", null, System.currentTimeMillis(), null)
        a.sync(remote); b.sync(remote)
        val onB = b.all().single()
        pause()
        b.expenses.updateBasic(onB.expense.id, 1250, "Monoprix", null, onB.expense.dateMillis, "corrigé")
        b.sync(remote); a.sync(remote)
        assertEquals(1250L, a.all().single().expense.amountCents)
        assertEquals("corrigé", a.all().single().expense.note)

        pause()
        a.expenses.delete(id)
        a.sync(remote); b.sync(remote)
        assertTrue(b.all().isEmpty())
        // Une resynchronisation ne fait pas revenir la dépense supprimée.
        b.sync(remote); a.sync(remote)
        assertTrue(a.all().isEmpty() && b.all().isEmpty())
    }

    @Test fun `modifications concurrentes la plus recente gagne`() = runBlocking {
        val listId = a.lists.create("Courses", null)
        a.sync(remote); b.sync(remote)
        val bListId = b.lists.observeSummaries().first().single().list.id
        a.lists.rename(listId, "Version A")
        pause()
        b.lists.rename(bListId, "Version B (plus récente)")
        // B synchronise avant A : la version la plus récente doit quand même gagner partout.
        b.sync(remote); a.sync(remote); b.sync(remote)
        assertEquals("Version B (plus récente)", a.lists.observeSummaries().first().single().list.name)
        assertEquals("Version B (plus récente)", b.lists.observeSummaries().first().single().list.name)
    }

    @Test fun `budgets et categories synchronises`() = runBlocking {
        a.budgets.value = SyncBudgets(40000, 9000, System.currentTimeMillis())
        val newCat = a.categories.add("Animaux", "pets", 0xFF123456)
        a.sync(remote); b.sync(remote)
        assertEquals(40000L, b.budgets.value.monthlyCents)
        assertTrue(b.categories.getAll().any { it.name == "Animaux" })
        pause()
        a.categories.delete(a.categories.getAll().first { it.id == newCat })
        a.sync(remote); b.sync(remote)
        assertTrue(b.categories.getAll().none { it.name == "Animaux" })
    }

    @Test fun `ecriture simultanee d un autre appareil puis nouvel essai`() = runBlocking {
        b.expenses.addQuick(500, "Boulangerie", null, System.currentTimeMillis(), null)
        a.expenses.addQuick(700, "Picard", null, System.currentTimeMillis(), null)
        a.sync(remote)
        // Pendant que B synchronise, A réécrit le fichier : B doit relire et refusionner.
        remote.interfereOnce = { runBlocking { a.expenses.addQuick(900, "Lidl", null, System.currentTimeMillis(), null); a.sync(remote) } }
        b.sync(remote)
        a.sync(remote)
        assertEquals(setOf(500L, 700L, 900L), a.all().map { it.expense.amountCents }.toSet())
        assertEquals(setOf(500L, 700L, 900L), b.all().map { it.expense.amountCents }.toSet())
    }

    @Test fun `deuxieme synchronisation sans changement n ecrit rien`() = runBlocking {
        a.expenses.addQuick(1500, null, null, System.currentTimeMillis(), null)
        a.sync(remote)
        val writes = remote.writes
        val report = a.sync(remote)
        assertEquals(writes, remote.writes)
        assertEquals("Déjà à jour", report.summary)
        assertNull(null)
    }
}
