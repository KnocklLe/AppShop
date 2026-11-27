package fr.monbudgetcourses.sync

import androidx.room.withTransaction
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseEntity
import fr.monbudgetcourses.data.db.ExpenseItemEntity
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.data.db.ReceiptEntity
import fr.monbudgetcourses.data.db.ShoppingListEntity
import fr.monbudgetcourses.data.db.TombstoneEntity
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Accès aux budgets mensuel / hebdomadaire (réglages) pour les synchroniser. */
interface BudgetStore {
    suspend fun read(): SyncBudgets
    suspend fun write(budgets: SyncBudgets)
}

data class SyncReport(
    val received: Int,
    val sent: Int,
    val deleted: Int,
    val imagesDownloaded: Int,
    val imagesUploaded: Int,
) {
    val summary: String
        get() = when {
            received == 0 && sent == 0 && deleted == 0 && imagesDownloaded == 0 && imagesUploaded == 0 -> "Déjà à jour"
            else -> buildList {
                if (received > 0) add("$received reçu${if (received > 1) "s" else ""}")
                if (sent > 0) add("$sent envoyé${if (sent > 1) "s" else ""}")
                if (deleted > 0) add("$deleted supprimé${if (deleted > 1) "s" else ""}")
                val photos = imagesDownloaded + imagesUploaded
                if (photos > 0) add("$photos photo${if (photos > 1) "s" else ""}")
            }.joinToString(" · ")
        }
}

/**
 * Synchronisation : lecture du fichier distant, fusion avec les données locales, application du
 * résultat en base (dans une transaction), échange des photos manquantes, puis écriture du fichier
 * fusionné. Si un autre appareil a écrit entre-temps, tout recommence à partir de sa version.
 */
class SyncEngine(
    private val db: AppDatabase,
    private val images: ReceiptImageStore,
    private val budgets: BudgetStore,
) {
    suspend fun sync(remote: SyncRemote, maxAttempts: Int = 4): SyncReport = withContext(Dispatchers.IO) {
        remote.checkAccess()
        repeat(maxAttempts) {
            val remoteFile = remote.readData()
            val remoteState = remoteFile?.let { SyncJson.decode(it.text) } ?: SyncFile()
            val local = export()
            val merged = SyncMerger.merge(local, remoteState)
            val applied = apply(merged, local)

            // Photos : on envoie d'abord celles qui manquent, pour que les autres appareils les trouvent.
            val remoteImages = remote.listImages()
            val wanted = merged.expenses.mapNotNull { it.receipt?.imageFile }.map(images::safeName).toSet()
            var uploaded = 0
            var downloaded = 0
            wanted.filter { it !in remoteImages && images.exists(it) }.forEach { name ->
                remote.uploadImage(name, images.file(name).readBytes()); uploaded++
            }
            wanted.filter { it in remoteImages && !images.exists(it) }.forEach { name ->
                remote.downloadImage(name)?.let { bytes -> images.file(name).writeBytes(bytes); downloaded++ }
            }

            val text = SyncJson.encode(merged)
            val sent = countDifferences(merged, remoteState)
            val written = if (remoteFile != null && remoteFile.text == text) true else remote.writeData(text, remoteFile?.sha)
            if (written) {
                return@withContext SyncReport(applied.received, sent, applied.deleted, downloaded, uploaded)
            }
        }
        throw SyncException("D'autres appareils synchronisent en même temps : réessaie dans un instant.")
    }

    // ------------------------------------------------------------------ export

    suspend fun export(): SyncFile = db.withTransaction {
        val categories = db.categoryDao().getAll()
        val catUid = categories.associate { it.id to it.uid }
        val lists = db.shoppingListDao().getAll()
        val listUid = lists.associate { it.id to it.uid }
        val listItems = db.shoppingListDao().getAllItems().groupBy { it.listId }
        val expenses = db.expenseDao().getAllWithItems()
        SyncFile(
            budgets = budgets.read(),
            categories = categories.map {
                SyncCategory(it.uid, it.name, it.key, it.iconKey, it.colorArgb, it.position, it.monthlyBudgetCents, it.updatedAt)
            },
            products = db.productDao().getAll().map {
                SyncProduct(
                    it.uid, it.key, it.name, it.categoryId?.let(catUid::get), it.lastUnitPriceCents, it.defaultQuantityMilli,
                    it.isFavorite, it.usageCount, it.lastUsedAt, it.updatedAt,
                )
            },
            lists = lists.map { l ->
                SyncList(
                    l.uid, l.name, l.budgetCents, l.createdAt, l.updatedAt, l.completedAt,
                    listItems[l.id].orEmpty().sortedWith(compareBy<ListItemEntity> { it.position }.thenBy { it.id }).map {
                        SyncListItem(it.name, it.categoryId?.let(catUid::get), it.quantityMilli, it.unitPriceCents, it.checked, it.position, it.createdAt)
                    },
                )
            },
            expenses = expenses.map { e ->
                val x = e.expense
                SyncExpense(
                    uid = x.uid, amountCents = x.amountCents, dateMillis = x.dateMillis, storeName = x.storeName,
                    categoryUid = x.categoryId?.let(catUid::get), note = x.note, source = x.source.name,
                    listUid = x.listId?.let(listUid::get), discountCents = x.discountCents,
                    createdAt = x.createdAt, updatedAt = x.updatedAt,
                    items = e.items.sortedWith(compareBy<ExpenseItemEntity> { it.position }.thenBy { it.id }).map {
                        SyncExpenseItem(it.name, it.productKey, it.categoryId?.let(catUid::get), it.quantityMilli, it.unitPriceCents, it.totalCents, it.isDiscount, it.position)
                    },
                    receipt = e.receipt?.let { r ->
                        SyncReceipt(r.imageFile, r.storeAddress, r.hasTime, r.totalHtCents, r.totalTtcCents, r.paidCents, r.rawText, r.imageHash, r.createdAt)
                    },
                )
            },
            tombstones = db.tombstoneDao().getAll().map { SyncTombstone(it.uid, it.kind, it.deletedAt) },
        )
    }

    // ------------------------------------------------------------------ application

    private class Applied(val received: Int, val deleted: Int)

    /** Applique en base les enregistrements fusionnés qui diffèrent de l'état local. */
    private suspend fun apply(merged: SyncFile, local: SyncFile): Applied = db.withTransaction {
        var received = 0
        var deleted = 0
        val catDao = db.categoryDao()
        val listDao = db.shoppingListDao()
        val expDao = db.expenseDao()
        val prodDao = db.productDao()

        // Catégories
        val localCats = catDao.getAll().associateBy { it.uid }
        val mergedCatUids = merged.categories.map { it.uid }.toSet()
        localCats.values.filter { it.uid !in mergedCatUids }.forEach { catDao.delete(it); deleted++ }
        merged.categories.forEach { c ->
            val l = localCats[c.uid]
            val entity = CategoryEntity(
                id = l?.id ?: 0, name = c.name, key = c.key, iconKey = c.iconKey, colorArgb = c.colorArgb,
                position = c.position, monthlyBudgetCents = c.monthlyBudgetCents, uid = c.uid, updatedAt = c.updatedAt,
            )
            if (l == null) { catDao.insert(entity); received++ }
            else if (l != entity) { catDao.update(entity); received++ }
        }
        val catId = catDao.getAll().associate { it.uid to it.id }

        // Produits
        val localProducts = prodDao.getAll().associateBy { it.uid }
        merged.products.forEach { p ->
            val l = localProducts[p.uid]
            val entity = ProductEntity(
                id = l?.id ?: 0, key = p.key, name = p.name, categoryId = p.categoryUid?.let(catId::get),
                lastUnitPriceCents = p.lastUnitPriceCents, defaultQuantityMilli = p.defaultQuantityMilli, isFavorite = p.isFavorite,
                usageCount = p.usageCount, lastUsedAt = p.lastUsedAt, uid = p.uid, updatedAt = p.updatedAt,
            )
            if (l == null) {
                prodDao.getByKey(p.key)?.let { prodDao.delete(it.id) } // même produit créé avant la migration
                prodDao.insert(entity); received++
            } else if (l != entity) { prodDao.update(entity); received++ }
        }

        // Listes
        val localListsByUid = local.lists.associateBy { it.uid }
        val localListEntities = listDao.getAll().associateBy { it.uid }
        val mergedListUids = merged.lists.map { it.uid }.toSet()
        localListEntities.values.filter { it.uid !in mergedListUids }.forEach { listDao.delete(it.id); deleted++ }
        merged.lists.forEach { m ->
            if (localListsByUid[m.uid] == m) return@forEach
            val existing = localListEntities[m.uid]
            val entity = ShoppingListEntity(
                id = existing?.id ?: 0, name = m.name, budgetCents = m.budgetCents, createdAt = m.createdAt,
                updatedAt = m.updatedAt, completedAt = m.completedAt, uid = m.uid,
            )
            val id = if (existing == null) listDao.insert(entity) else { listDao.update(entity); existing.id }
            listDao.deleteItemsOfList(id)
            listDao.insertItems(m.items.map {
                ListItemEntity(
                    listId = id, name = it.name, categoryId = it.categoryUid?.let(catId::get), quantityMilli = it.quantityMilli,
                    unitPriceCents = it.unitPriceCents, checked = it.checked, position = it.position, createdAt = it.createdAt,
                )
            })
            received++
        }
        val listId = listDao.getAll().associate { it.uid to it.id }

        // Dépenses (avec articles et ticket)
        val localExpByUid = local.expenses.associateBy { it.uid }
        val localExpEntities = expDao.getAllEntities().associateBy { it.uid }
        val mergedExpUids = merged.expenses.map { it.uid }.toSet()
        localExpEntities.values.filter { it.uid !in mergedExpUids }.forEach { e ->
            expDao.getWithItems(e.id)?.receipt?.imageFile?.let { images.delete(it) }
            expDao.delete(e.id); deleted++
        }
        // Libère d'abord les rattachements de listes qui changent, pour respecter l'unicité expense.listId.
        merged.expenses.forEach { m ->
            val existing = localExpEntities[m.uid] ?: return@forEach
            val target = m.listUid?.let(listId::get)
            if (localExpByUid[m.uid] != m && existing.listId != null && existing.listId != target) {
                expDao.update(existing.copy(listId = null))
            }
        }
        merged.expenses.forEach { m ->
            if (localExpByUid[m.uid] == m) return@forEach
            val existing = localExpEntities[m.uid]
            val entity = ExpenseEntity(
                id = existing?.id ?: 0, amountCents = m.amountCents, dateMillis = m.dateMillis, storeName = m.storeName,
                categoryId = m.categoryUid?.let(catId::get), note = m.note,
                source = runCatching { ExpenseSource.valueOf(m.source) }.getOrDefault(ExpenseSource.QUICK),
                listId = m.listUid?.let(listId::get), discountCents = m.discountCents,
                createdAt = m.createdAt, updatedAt = m.updatedAt, uid = m.uid,
            )
            val id = if (existing == null) expDao.insert(entity) else { expDao.update(entity); existing.id }
            expDao.deleteItems(id)
            expDao.insertItems(m.items.map {
                ExpenseItemEntity(
                    expenseId = id, name = it.name, productKey = it.productKey, categoryId = it.categoryUid?.let(catId::get),
                    quantityMilli = it.quantityMilli, unitPriceCents = it.unitPriceCents, totalCents = it.totalCents,
                    isDiscount = it.isDiscount, position = it.position,
                )
            })
            expDao.deleteReceipt(id)
            m.receipt?.let { r ->
                expDao.insertReceipt(
                    ReceiptEntity(
                        expenseId = id, imageFile = r.imageFile?.let(images::safeName), storeAddress = r.storeAddress, hasTime = r.hasTime,
                        totalHtCents = r.totalHtCents, totalTtcCents = r.totalTtcCents, paidCents = r.paidCents,
                        rawText = r.rawText, imageHash = r.imageHash, createdAt = r.createdAt,
                    )
                )
            }
            received++
        }

        db.tombstoneDao().upsertAll(merged.tombstones.map { TombstoneEntity(it.uid, it.kind, it.deletedAt) })
        if (merged.budgets != local.budgets && merged.budgets.updatedAt >= local.budgets.updatedAt) {
            budgets.write(merged.budgets)
            received++
        }
        Applied(received, deleted)
    }

    /** Nombre d'enregistrements locaux que le fichier distant ne contenait pas encore (envois). */
    private fun countDifferences(merged: SyncFile, remote: SyncFile): Int {
        fun <T> diff(a: List<T>, b: List<T>) = (a.toSet() - b.toSet()).size
        return diff(merged.categories, remote.categories) + diff(merged.products, remote.products) +
            diff(merged.lists, remote.lists) + diff(merged.expenses, remote.expenses) +
            diff(merged.tombstones, remote.tombstones) + if (merged.budgets != remote.budgets) 1 else 0
    }
}
