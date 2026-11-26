package fr.monbudgetcourses.data.repo

import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.DefaultCategories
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
        dao.insert(CategoryEntity(name = name.trim(), iconKey = iconKey, colorArgb = colorArgb, position = dao.maxPosition() + 1))

    suspend fun update(category: CategoryEntity) = dao.update(category.copy(name = category.name.trim()))

    /** Supprime une catégorie : les articles et dépenses associés deviennent « non classés ». */
    suspend fun delete(category: CategoryEntity) = dao.delete(category)

    suspend fun move(categories: List<CategoryEntity>) =
        dao.updateAll(categories.mapIndexed { i, c -> c.copy(position = i) })

    suspend fun setBudget(id: Long, cents: Long?) = dao.setBudget(id, cents?.takeIf { it > 0 })
}
