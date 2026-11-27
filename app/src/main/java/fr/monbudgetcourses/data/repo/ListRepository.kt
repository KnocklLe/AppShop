package fr.monbudgetcourses.data.repo

import androidx.room.withTransaction
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.ExpenseEntity
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.data.db.ShoppingListEntity
import fr.monbudgetcourses.data.db.TombstoneEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class ListSummary(
    val list: ShoppingListEntity,
    val itemCount: Int,
    val checkedCount: Int,
    val totalCents: Long,
    val checkedTotalCents: Long,
    val expense: ExpenseEntity?,
)

fun ListItemEntity.totalCents(): Long = Money.lineTotal(unitPriceCents, quantityMilli)

class ListRepository(
    private val db: AppDatabase,
    private val products: ProductRepository,
    private val expenses: ExpenseRepository,
) {
    private val dao = db.shoppingListDao()
    private val expenseDao = db.expenseDao()

    fun observeSummaries(): Flow<List<ListSummary>> =
        combine(dao.observeAll(), dao.observeAllItems(), expenseDao.observeListExpenses()) { lists, items, exps ->
            val byList = items.groupBy { it.listId }
            val expByList = exps.associateBy { it.listId }
            lists.map { l ->
                val its = byList[l.id].orEmpty()
                ListSummary(
                    list = l,
                    itemCount = its.size,
                    checkedCount = its.count { it.checked },
                    totalCents = its.sumOf { it.totalCents() },
                    checkedTotalCents = its.filter { it.checked }.sumOf { it.totalCents() },
                    expense = expByList[l.id],
                )
            }
        }

    fun observeList(id: Long): Flow<ShoppingListEntity?> = dao.observe(id)
    fun observeItems(listId: Long): Flow<List<ListItemEntity>> = dao.observeItems(listId)
    fun observeExpense(listId: Long): Flow<ExpenseEntity?> = expenseDao.observeForList(listId)

    suspend fun create(name: String, budgetCents: Long?): Long {
        val now = System.currentTimeMillis()
        return dao.insert(ShoppingListEntity(name = name.trim().ifEmpty { "Ma liste" }, budgetCents = budgetCents?.takeIf { it > 0 }, createdAt = now, updatedAt = now))
    }

    suspend fun rename(id: Long, name: String) {
        val l = dao.getById(id) ?: return
        dao.update(l.copy(name = name.trim().ifEmpty { l.name }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setBudget(id: Long, budgetCents: Long?) {
        val l = dao.getById(id) ?: return
        dao.update(l.copy(budgetCents = budgetCents?.takeIf { it > 0 }, updatedAt = System.currentTimeMillis()))
    }

    /** Supprime la liste et ses produits. La dépense éventuelle reste dans l'historique. */
    suspend fun delete(id: Long) {
        val list = dao.getById(id) ?: return
        dao.delete(id)
        db.tombstoneDao().upsertAll(listOf(TombstoneEntity(list.uid, "list", System.currentTimeMillis())))
    }

    /** Crée une nouvelle liste à partir d'une liste existante (produits décochés). */
    suspend fun duplicate(id: Long, newName: String): Long = db.withTransaction {
        val source = dao.getById(id) ?: return@withTransaction -1L
        val now = System.currentTimeMillis()
        val newId = dao.insert(ShoppingListEntity(name = newName.trim().ifEmpty { source.name }, budgetCents = source.budgetCents, createdAt = now, updatedAt = now))
        dao.insertItems(dao.getItems(id).map { it.copy(id = 0, listId = newId, checked = false, createdAt = now) })
        newId
    }

    suspend fun addItem(listId: Long, name: String, categoryId: Long?, quantityMilli: Long, unitPriceCents: Long, favorite: Boolean = false): Long {
        val clean = name.trim()
        require(clean.isNotEmpty())
        val category = categoryId ?: products.categoryFor(clean)
        val price = if (unitPriceCents > 0) unitPriceCents else products.lastPrice(clean) ?: 0
        val now = System.currentTimeMillis()
        val id = dao.insertItem(
            ListItemEntity(
                listId = listId, name = clean, categoryId = category, quantityMilli = quantityMilli.coerceAtLeast(1),
                unitPriceCents = price, position = dao.maxItemPosition(listId) + 1, createdAt = now,
            )
        )
        products.record(clean, category, price.takeIf { it > 0 }, favorite = if (favorite) true else null, quantityMilli = quantityMilli)
        dao.touch(listId, now)
        return id
    }

    suspend fun addProducts(listId: Long, selection: List<ProductEntity>) {
        val existing = dao.getItems(listId).map { it.name.lowercase() }.toSet()
        selection.filter { it.name.lowercase() !in existing }.forEach {
            addItem(listId, it.name, it.categoryId, it.defaultQuantityMilli, it.lastUnitPriceCents ?: 0)
        }
    }

    suspend fun updateItem(item: ListItemEntity, favorite: Boolean?) {
        dao.updateItem(item.copy(name = item.name.trim()))
        products.record(item.name, item.categoryId, item.unitPriceCents.takeIf { it > 0 }, favorite = favorite, quantityMilli = item.quantityMilli)
        dao.touch(item.listId, System.currentTimeMillis())
    }

    suspend fun deleteItem(item: ListItemEntity) {
        dao.deleteItem(item.id)
        dao.touch(item.listId, System.currentTimeMillis())
    }

    suspend fun restoreItem(item: ListItemEntity) {
        dao.insertItem(item)
        dao.touch(item.listId, System.currentTimeMillis())
    }

    suspend fun setChecked(item: ListItemEntity, checked: Boolean) {
        dao.setChecked(item.id, checked)
        dao.touch(item.listId, System.currentTimeMillis())
    }

    suspend fun uncheckAll(listId: Long) {
        dao.uncheckAll(listId)
        dao.touch(listId, System.currentTimeMillis())
    }

    /**
     * Fin des courses : enregistre la dépense correspondant aux produits achetés (cochés,
     * ou tous si aucun n'est coché). Une seule dépense par liste, mise à jour si besoin.
     */
    suspend fun finish(listId: Long, amountCents: Long, storeName: String?, dateMillis: Long, note: String?): Long {
        val all = dao.getItems(listId)
        val bought = all.filter { it.checked }.ifEmpty { all }
        return expenses.saveListExpense(listId, bought, amountCents, storeName, dateMillis, note)
    }
}
