package fr.monbudgetcourses.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY position, id")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE `key` = :key")
    suspend fun getByKey(key: String): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(position), 0) FROM categories")
    suspend fun maxPosition(): Int

    @Insert suspend fun insert(category: CategoryEntity): Long
    @Insert suspend fun insertAll(categories: List<CategoryEntity>)
    @Update suspend fun update(category: CategoryEntity)
    @Update suspend fun updateAll(categories: List<CategoryEntity>)
    @Delete suspend fun delete(category: CategoryEntity)

    @Query("UPDATE categories SET monthlyBudgetCents = :budget, updatedAt = :now WHERE id = :id")
    suspend fun setBudget(id: Long, budget: Long?, now: Long)
}

@Dao
interface ExpenseDao {
    @Insert suspend fun insert(expense: ExpenseEntity): Long
    @Update suspend fun update(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: Long): ExpenseEntity?

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :id")
    fun observeWithItems(id: Long): Flow<ExpenseWithItems?>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getWithItems(id: Long): ExpenseWithItems?

    @Transaction
    @Query("SELECT * FROM expenses WHERE dateMillis >= :start AND dateMillis < :end ORDER BY dateMillis DESC, id DESC")
    fun observeBetween(start: Long, end: Long): Flow<List<ExpenseWithItems>>

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY dateMillis DESC, id DESC")
    fun observeAll(): Flow<List<ExpenseWithItems>>

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY dateMillis DESC, id DESC")
    suspend fun getAllWithItems(): List<ExpenseWithItems>

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY dateMillis DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ExpenseWithItems>>

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE dateMillis >= :start AND dateMillis < :end")
    suspend fun sumBetween(start: Long, end: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE dateMillis >= :start AND dateMillis < :end")
    fun observeSumBetween(start: Long, end: Long): Flow<Long>

    @Transaction
    @Query("SELECT * FROM expenses WHERE dateMillis >= :start AND dateMillis < :end")
    suspend fun getBetween(start: Long, end: Long): List<ExpenseWithItems>

    @Query("SELECT * FROM expenses WHERE listId = :listId LIMIT 1")
    suspend fun getForList(listId: Long): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE listId = :listId LIMIT 1")
    fun observeForList(listId: Long): Flow<ExpenseEntity?>

    @Query("SELECT * FROM expenses WHERE listId IS NOT NULL")
    fun observeListExpenses(): Flow<List<ExpenseEntity>>

    @Query(
        """SELECT storeName, COUNT(*) AS uses FROM expenses
           WHERE storeName IS NOT NULL AND TRIM(storeName) != ''
           GROUP BY LOWER(TRIM(storeName)) ORDER BY MAX(dateMillis) DESC LIMIT :limit"""
    )
    fun observeRecentStores(limit: Int): Flow<List<StoreCount>>

    @Insert suspend fun insertItems(items: List<ExpenseItemEntity>)

    @Query("SELECT * FROM expenses")
    suspend fun getAllEntities(): List<ExpenseEntity>

    @Insert suspend fun insertReceipt(receipt: ReceiptEntity): Long

    @Query("DELETE FROM receipts WHERE expenseId = :expenseId")
    suspend fun deleteReceipt(expenseId: Long)

    @Query("DELETE FROM expense_items WHERE expenseId = :expenseId")
    suspend fun deleteItems(expenseId: Long)

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()
}

@Dao
interface ReceiptDao {
    @Insert suspend fun insert(receipt: ReceiptEntity): Long
    @Update suspend fun update(receipt: ReceiptEntity)

    @Query("SELECT * FROM receipts WHERE expenseId = :expenseId")
    suspend fun getByExpense(expenseId: Long): ReceiptEntity?

    @Transaction
    @Query("SELECT receipts.* FROM receipts INNER JOIN expenses ON expenses.id = receipts.expenseId ORDER BY expenses.dateMillis DESC, receipts.id DESC")
    fun observeAll(): Flow<List<ReceiptWithExpense>>

    @Query("SELECT * FROM receipts")
    suspend fun getAll(): List<ReceiptEntity>

    @Query("SELECT imageFile FROM receipts WHERE imageFile IS NOT NULL")
    suspend fun allImageFiles(): List<String>
}

@Dao
interface ShoppingListDao {
    @Query("SELECT * FROM shopping_lists ORDER BY (completedAt IS NOT NULL), updatedAt DESC")
    fun observeAll(): Flow<List<ShoppingListEntity>>

    @Query("SELECT * FROM shopping_lists ORDER BY id")
    suspend fun getAll(): List<ShoppingListEntity>

    @Query("SELECT * FROM shopping_lists WHERE id = :id")
    fun observe(id: Long): Flow<ShoppingListEntity?>

    @Query("SELECT * FROM shopping_lists WHERE id = :id")
    suspend fun getById(id: Long): ShoppingListEntity?

    @Insert suspend fun insert(list: ShoppingListEntity): Long
    @Update suspend fun update(list: ShoppingListEntity)

    @Query("DELETE FROM shopping_lists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE shopping_lists SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("SELECT * FROM list_items ORDER BY listId, position, id")
    fun observeAllItems(): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items ORDER BY listId, position, id")
    suspend fun getAllItems(): List<ListItemEntity>

    @Query("SELECT * FROM list_items WHERE listId = :listId ORDER BY position, id")
    fun observeItems(listId: Long): Flow<List<ListItemEntity>>

    @Query("SELECT * FROM list_items WHERE listId = :listId ORDER BY position, id")
    suspend fun getItems(listId: Long): List<ListItemEntity>

    @Query("SELECT * FROM list_items WHERE id = :id")
    suspend fun getItem(id: Long): ListItemEntity?

    @Query("SELECT COALESCE(MAX(position), 0) FROM list_items WHERE listId = :listId")
    suspend fun maxItemPosition(listId: Long): Int

    @Insert suspend fun insertItem(item: ListItemEntity): Long
    @Insert suspend fun insertItems(items: List<ListItemEntity>)
    @Update suspend fun updateItem(item: ListItemEntity)

    @Query("DELETE FROM list_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("UPDATE list_items SET checked = :checked WHERE id = :id")
    suspend fun setChecked(id: Long, checked: Boolean)

    @Query("UPDATE list_items SET checked = 0 WHERE listId = :listId")
    suspend fun uncheckAll(listId: Long)

    @Query("DELETE FROM list_items WHERE listId = :listId")
    suspend fun deleteItemsOfList(listId: Long)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE `key` = :key")
    suspend fun getByKey(key: String): ProductEntity?

    @Query("SELECT * FROM products WHERE isFavorite = 1 ORDER BY usageCount DESC, name")
    fun observeFavorites(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY usageCount DESC, lastUsedAt DESC LIMIT :limit")
    fun observeFrequent(limit: Int): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE `key` LIKE :prefix || '%' OR `key` LIKE '% ' || :prefix || '%' ORDER BY isFavorite DESC, usageCount DESC LIMIT 8")
    suspend fun search(prefix: String): List<ProductEntity>

    @Query("SELECT * FROM products")
    suspend fun getAll(): List<ProductEntity>

    @Upsert suspend fun upsert(product: ProductEntity)
    @Insert suspend fun insertAll(products: List<ProductEntity>)

    @Query("UPDATE products SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long)

    @Update suspend fun update(product: ProductEntity)
    @Insert suspend fun insert(product: ProductEntity): Long

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TombstoneDao {
    @Query("SELECT * FROM tombstones")
    suspend fun getAll(): List<TombstoneEntity>

    @Upsert suspend fun upsertAll(items: List<TombstoneEntity>)
}
