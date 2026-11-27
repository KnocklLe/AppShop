package fr.monbudgetcourses.data.repo

import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.DefaultCategories
import fr.monbudgetcourses.data.db.TombstoneEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CategoryRepository(private val db: AppDatabase) {
    private val dao = db.categoryDao()
    private val seedLock = Mutex()

    fun observeAll(): Flow<List<CategoryEntity>> = dao.observeAll()

    suspend fun getAll(): List<CategoryEntity> = dao.getAll()

    /** Crée les catégories par défaut à la première ouverture. */
    suspend fun ensureDefaults() = seedLock.withLock {
        if (dao.count() == 0) dao.insertAll(DefaultCategories.all)
    }

    suspend fun idForKey(key: String): Long? = dao.getByKey(key)?.id

    suspend fun add(name: String, iconKey: String, colorArgb: Long): Long =
        dao.insert(CategoryEntity(name = name.trim(), iconKey = iconKey, colorArgb = colorArgb, position = dao.maxPosition() + 1, updatedAt = System.currentTimeMillis()))

    suspend fun update(category: CategoryEntity) = dao.update(category.copy(name = category.name.trim(), updatedAt = System.currentTimeMillis()))

    /** Supprime une catégorie : les articles et dépenses associés deviennent « non classés ». */
    suspend fun delete(category: CategoryEntity) {
        dao.delete(category)
        db.tombstoneDao().upsertAll(listOf(TombstoneEntity(category.uid, "category", System.currentTimeMillis())))
    }

    suspend fun move(categories: List<CategoryEntity>) =
        System.currentTimeMillis().let { now -> dao.updateAll(categories.mapIndexed { i, c -> c.copy(position = i, updatedAt = now) }) }

    suspend fun setBudget(id: Long, cents: Long?) = dao.setBudget(id, cents?.takeIf { it > 0 }, System.currentTimeMillis())
}
