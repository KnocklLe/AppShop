package fr.monbudgetcourses.data.repo

import fr.monbudgetcourses.core.text.TextNormalizer
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.domain.products.ProductCategorizer
import kotlinx.coroutines.flow.Flow

/**
 * Mémoire des produits : catégories apprises, dernier prix connu et produits habituels.
 * Les choix de l'utilisateur priment sur la catégorisation automatique.
 */
class ProductRepository(db: AppDatabase, private val categories: CategoryRepository) {
    private val dao = db.productDao()

    fun observeFavorites(): Flow<List<ProductEntity>> = dao.observeFavorites()
    fun observeFrequent(limit: Int = 30): Flow<List<ProductEntity>> = dao.observeFrequent(limit)

    suspend fun suggestions(query: String): List<ProductEntity> {
        val key = TextNormalizer.key(query)
        return if (key.length < 2) emptyList() else dao.search(key)
    }

    /** Catégorie d'un produit : mémoire utilisateur, sinon heuristique sur le libellé. */
    suspend fun categoryFor(name: String): Long? {
        val key = TextNormalizer.key(name)
        dao.getByKey(key)?.categoryId?.let { return it }
        return ProductCategorizer.categorize(name)?.let { categories.idForKey(it) }
    }

    suspend fun lastPrice(name: String): Long? = dao.getByKey(TextNormalizer.key(name))?.lastUnitPriceCents

    /** Enregistre l'utilisation d'un produit (ajout dans une liste, ticket validé…). */
    suspend fun record(name: String, categoryId: Long?, unitPriceCents: Long?, favorite: Boolean? = null, quantityMilli: Long? = null) {
        val key = TextNormalizer.key(name)
        if (key.isBlank()) return
        val now = System.currentTimeMillis()
        val existing = dao.getByKey(key)
        val updated = if (existing == null) {
            ProductEntity(
                key = key, name = name.trim(), categoryId = categoryId,
                lastUnitPriceCents = unitPriceCents?.takeIf { it > 0 },
                defaultQuantityMilli = quantityMilli ?: 1000,
                isFavorite = favorite ?: false, usageCount = 1, lastUsedAt = now, updatedAt = now,
            )
        } else {
            existing.copy(
                name = name.trim(),
                categoryId = categoryId ?: existing.categoryId,
                lastUnitPriceCents = unitPriceCents?.takeIf { it > 0 } ?: existing.lastUnitPriceCents,
                defaultQuantityMilli = quantityMilli ?: existing.defaultQuantityMilli,
                isFavorite = favorite ?: existing.isFavorite,
                usageCount = existing.usageCount + 1,
                lastUsedAt = now,
                updatedAt = now,
            )
        }
        dao.upsert(updated)
    }

    suspend fun setFavorite(product: ProductEntity, favorite: Boolean) = dao.setFavorite(product.id, favorite, System.currentTimeMillis())

    suspend fun setFavoriteByName(name: String, categoryId: Long?, favorite: Boolean, unitPriceCents: Long?) {
        val existing = dao.getByKey(TextNormalizer.key(name))
        if (existing == null) record(name, categoryId, unitPriceCents, favorite) else dao.setFavorite(existing.id, favorite, System.currentTimeMillis())
    }

    suspend fun isFavorite(name: String): Boolean = dao.getByKey(TextNormalizer.key(name))?.isFavorite == true
}
