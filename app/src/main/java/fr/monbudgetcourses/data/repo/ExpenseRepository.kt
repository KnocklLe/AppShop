package fr.monbudgetcourses.data.repo

import androidx.room.withTransaction
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.text.TextNormalizer
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.ExpenseEntity
import fr.monbudgetcourses.data.db.ExpenseItemEntity
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.data.db.ExpenseWithItems
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ReceiptEntity
import fr.monbudgetcourses.data.db.TombstoneEntity
import fr.monbudgetcourses.domain.allocation.AllocItem
import fr.monbudgetcourses.domain.allocation.CategoryAllocator
import fr.monbudgetcourses.domain.analytics.ItemPoint
import fr.monbudgetcourses.domain.analytics.SpendEntry
import fr.monbudgetcourses.domain.receipt.ExistingExpense
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime

/**
 * Point d'entrée unique du système comptable : achats rapides, listes de courses et tickets
 * scannés produisent tous une ligne dans la table des dépenses, et une seule.
 */
class ExpenseRepository(
    private val db: AppDatabase,
    private val images: ReceiptImageStore,
    private val products: ProductRepository,
    private val onChanged: suspend () -> Unit,
) {
    private val dao = db.expenseDao()
    private val receiptDao = db.receiptDao()
    private val listDao = db.shoppingListDao()

    fun observeAll(): Flow<List<ExpenseWithItems>> = dao.observeAll()
    fun observeRecent(limit: Int): Flow<List<ExpenseWithItems>> = dao.observeRecent(limit)
    fun observeBetween(range: TimeRange): Flow<List<ExpenseWithItems>> = dao.observeBetween(range.start, range.endExclusive)
    fun observe(id: Long): Flow<ExpenseWithItems?> = dao.observeWithItems(id)
    fun observeSpendEntries(): Flow<List<SpendEntry>> = dao.observeAll().map { list -> list.map { it.toSpendEntry() } }
    fun observeRecentStores(): Flow<List<String>> = dao.observeRecentStores(10).map { l -> l.map { it.storeName.trim() } }
    fun observeReceipts() = receiptDao.observeAll()

    suspend fun get(id: Long): ExpenseWithItems? = dao.getWithItems(id)
    suspend fun sumBetween(range: TimeRange): Long = dao.sumBetween(range.start, range.endExclusive)

    /** Achat rapide : un montant, éventuellement un magasin, une catégorie, une date et un commentaire. */
    suspend fun addQuick(amountCents: Long, storeName: String?, categoryId: Long?, dateMillis: Long, note: String?): Long {
        require(amountCents > 0) { "Le montant doit être positif" }
        val now = System.currentTimeMillis()
        val id = dao.insert(
            ExpenseEntity(
                amountCents = amountCents, dateMillis = dateMillis, storeName = storeName.clean(),
                categoryId = categoryId, note = note.clean(), source = ExpenseSource.QUICK,
                createdAt = now, updatedAt = now,
            )
        )
        onChanged()
        return id
    }

    /** Modification des informations générales d'une dépense (montant, magasin, catégorie, date, note). */
    suspend fun updateBasic(id: Long, amountCents: Long, storeName: String?, categoryId: Long?, dateMillis: Long, note: String?) {
        require(amountCents > 0)
        val e = dao.getById(id) ?: return
        dao.update(
            e.copy(
                amountCents = amountCents, storeName = storeName.clean(), categoryId = categoryId,
                dateMillis = dateMillis, note = note.clean(), updatedAt = System.currentTimeMillis(),
            )
        )
        onChanged()
    }

    /** Supprime définitivement une dépense, ses articles, son ticket et la photo associée. */
    suspend fun delete(id: Long) {
        val existing = dao.getWithItems(id) ?: return
        db.withTransaction {
            dao.delete(id)
            db.tombstoneDao().upsertAll(listOf(TombstoneEntity(existing.expense.uid, "expense", System.currentTimeMillis())))
            existing.expense.listId?.let { listId ->
                listDao.getById(listId)?.let { listDao.update(it.copy(completedAt = null, updatedAt = System.currentTimeMillis())) }
            }
        }
        existing.receipt?.imageFile?.let { images.delete(it) }
        onChanged()
    }

    /**
     * Enregistre (ou met à jour) la dépense d'une liste de courses. Une liste ne génère jamais
     * plus d'une dépense : si elle a déjà été validée, la dépense existante est mise à jour.
     */
    suspend fun saveListExpense(
        listId: Long,
        items: List<ListItemEntity>,
        amountCents: Long,
        storeName: String?,
        dateMillis: Long,
        note: String?,
    ): Long {
        require(amountCents > 0)
        val now = System.currentTimeMillis()
        val expenseId = db.withTransaction {
            val existing = dao.getForList(listId)
            val itemsTotal = items.sumOf { Money.lineTotal(it.unitPriceCents, it.quantityMilli) }
            val discount = (itemsTotal - amountCents).coerceAtLeast(0).takeIf { itemsTotal > 0 } ?: 0
            val id = if (existing != null) {
                dao.update(
                    existing.copy(
                        amountCents = amountCents, storeName = storeName.clean(), dateMillis = dateMillis,
                        note = note.clean(), discountCents = discount, updatedAt = now,
                    )
                )
                existing.id
            } else {
                dao.insert(
                    ExpenseEntity(
                        amountCents = amountCents, dateMillis = dateMillis, storeName = storeName.clean(),
                        categoryId = null, note = note.clean(), source = ExpenseSource.LIST, listId = listId,
                        discountCents = discount, createdAt = now, updatedAt = now,
                    )
                )
            }
            dao.deleteItems(id)
            dao.insertItems(items.mapIndexed { i, it ->
                ExpenseItemEntity(
                    expenseId = id, name = it.name, productKey = TextNormalizer.key(it.name), categoryId = it.categoryId,
                    quantityMilli = it.quantityMilli, unitPriceCents = it.unitPriceCents,
                    totalCents = Money.lineTotal(it.unitPriceCents, it.quantityMilli), position = i,
                )
            })
            listDao.getById(listId)?.let { listDao.update(it.copy(completedAt = now, updatedAt = now)) }
            id
        }
        items.forEach { products.record(it.name, it.categoryId, it.unitPriceCents.takeIf { p -> p > 0 }) }
        onChanged()
        return expenseId
    }

    /**
     * Valide un ticket. Selon le cas : création d'une dépense, mise à jour d'un ticket existant
     * ([ReceiptDraft.expenseId]) ou rattachement du ticket à une dépense déjà saisie ([attachToExpenseId])
     * pour ne pas compter deux fois le même achat.
     */
    suspend fun saveReceipt(draft: ReceiptDraft, attachToExpenseId: Long? = null): Long {
        val amount = draft.amountCents
        require(amount > 0) { "Montant du ticket invalide" }
        val now = System.currentTimeMillis()
        val dateMillis = Periods.toMillis(draft.date, draft.time ?: LocalTime.NOON)
        val store = draft.storeName.clean()
        val expenseId = db.withTransaction {
            val targetId = draft.expenseId ?: attachToExpenseId
            val existing = targetId?.let { dao.getById(it) }
            val id = if (existing != null) {
                dao.update(
                    existing.copy(
                        amountCents = amount, dateMillis = dateMillis, storeName = store,
                        categoryId = draft.categoryId ?: existing.categoryId, note = draft.note.clean() ?: existing.note,
                        source = ExpenseSource.RECEIPT, discountCents = draft.discountCents, updatedAt = now,
                    )
                )
                existing.id
            } else {
                dao.insert(
                    ExpenseEntity(
                        amountCents = amount, dateMillis = dateMillis, storeName = store, categoryId = draft.categoryId,
                        note = draft.note.clean(), source = ExpenseSource.RECEIPT, discountCents = draft.discountCents,
                        createdAt = now, updatedAt = now,
                    )
                )
            }
            dao.deleteItems(id)
            dao.insertItems(draft.items.filter { it.name.isNotBlank() || it.totalCents != 0L }.mapIndexed { i, it ->
                ExpenseItemEntity(
                    expenseId = id, name = it.name.trim().ifEmpty { "Article" }, productKey = TextNormalizer.key(it.name),
                    categoryId = it.categoryId, quantityMilli = it.quantityMilli, unitPriceCents = it.unitPriceCents,
                    totalCents = it.totalCents, isDiscount = it.isDiscount || it.totalCents < 0, position = i,
                )
            })
            val receipt = receiptDao.getByExpense(id)
            val entity = ReceiptEntity(
                id = receipt?.id ?: 0, expenseId = id,
                imageFile = draft.imageFile ?: receipt?.imageFile,
                storeAddress = draft.storeAddress.clean(), hasTime = draft.time != null,
                totalHtCents = draft.totalHtCents, totalTtcCents = draft.totalTtcCents, paidCents = draft.paidCents,
                rawText = draft.rawText.ifEmpty { receipt?.rawText.orEmpty() },
                imageHash = draft.imageHash ?: receipt?.imageHash,
                createdAt = receipt?.createdAt ?: now,
            )
            if (receipt == null) receiptDao.insert(entity) else receiptDao.update(entity)
            id
        }
        draft.items.filter { !it.isDiscount && it.totalCents > 0 && it.name.isNotBlank() && it.name != "Article non reconnu" }
            .forEach { products.record(it.name, it.categoryId, it.unitPriceCents) }
        onChanged()
        return expenseId
    }

    /** Dépenses à comparer pour détecter un doublon de ticket. */
    suspend fun duplicateCandidates(date: LocalDate, excludeExpenseId: Long?): List<ExistingExpense> {
        val near = dao.getBetween(
            Periods.startMillis(date.minusDays(1)), Periods.startMillis(date.plusDays(2))
        )
        val withHash = dao.getAllWithItems().filter { it.receipt?.imageHash != null }
        return (near + withHash).distinctBy { it.expense.id }
            .filter { it.expense.id != excludeExpenseId }
            .map { e ->
                val dt = Periods.toLocalDateTime(e.expense.dateMillis)
                ExistingExpense(
                    expenseId = e.expense.id,
                    amountCents = e.expense.amountCents,
                    date = dt.toLocalDate(),
                    time = if (e.receipt?.hasTime == true) dt.toLocalTime() else null,
                    storeName = e.expense.storeName,
                    isReceipt = e.receipt != null,
                    imageHash = e.receipt?.imageHash,
                    label = listOfNotNull(e.expense.storeName, Money.format(e.expense.amountCents)).joinToString(" · "),
                )
            }
    }

    private fun String?.clean(): String? = this?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }
}

/** Projection analytique d'une dépense (répartition par catégorie sans double comptage). */
fun ExpenseWithItems.toSpendEntry(): SpendEntry = SpendEntry(
    expenseId = expense.id,
    dateMillis = expense.dateMillis,
    amountCents = expense.amountCents,
    storeName = expense.storeName,
    source = expense.source.name,
    categoryShares = CategoryAllocator.allocate(
        expense.amountCents, expense.categoryId, items.map { AllocItem(it.categoryId, it.totalCents) }
    ),
    discountCents = expense.discountCents,
    items = items.filter { !it.isDiscount && it.unitPriceCents > 0 && it.productKey.isNotBlank() }
        .map { ItemPoint(it.productKey, it.name, it.unitPriceCents, expense.storeName) },
)
