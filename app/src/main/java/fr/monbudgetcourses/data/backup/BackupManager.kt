package fr.monbudgetcourses.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseEntity
import fr.monbudgetcourses.data.db.ExpenseItemEntity
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.data.db.ReceiptEntity
import fr.monbudgetcourses.data.db.ShoppingListEntity
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import fr.monbudgetcourses.data.settings.AppSettings
import fr.monbudgetcourses.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupData(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val createdAt: Long,
    val settings: AppSettings,
    val categories: List<CategoryEntity>,
    val lists: List<ShoppingListEntity>,
    val listItems: List<ListItemEntity>,
    val expenses: List<ExpenseEntity>,
    val expenseItems: List<ExpenseItemEntity>,
    val receipts: List<ReceiptEntity>,
    val products: List<ProductEntity>,
) {
    companion object {
        const val FORMAT = "mon-budget-courses-backup"
        const val VERSION = 1
    }
}

data class BackupSummary(val expenses: Int, val receipts: Int, val lists: Int, val images: Int)

/**
 * Sauvegarde complète (données + réglages + photos de tickets) dans un fichier .zip choisi par
 * l'utilisateur : stockage du téléphone, carte SD ou service cloud (Google Drive…) via le
 * sélecteur de fichiers Android. La restauration remplace toutes les données actuelles.
 */
class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val images: ReceiptImageStore,
    private val settings: SettingsRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun backup(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val data = BackupData(
            createdAt = System.currentTimeMillis(),
            settings = settings.current(),
            categories = db.categoryDao().getAll(),
            lists = db.shoppingListDao().getAll(),
            listItems = db.shoppingListDao().getAllItems(),
            expenses = db.expenseDao().getAllWithItems().map { it.expense },
            expenseItems = db.expenseDao().getAllWithItems().flatMap { it.items },
            receipts = db.receiptDao().getAll(),
            products = db.productDao().getAll(),
        )
        val referenced = data.receipts.mapNotNull { it.imageFile }.toSet()
        var imageCount = 0
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Impossible d'écrire le fichier")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(json.encodeToString(BackupData.serializer(), data).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            images.allFiles().filter { it.name in referenced }.forEach { f ->
                zip.putNextEntry(ZipEntry("receipts/${f.name}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                imageCount++
            }
        }
        BackupSummary(data.expenses.size, data.receipts.size, data.lists.size, imageCount)
    }

    /** Lit et vérifie une sauvegarde avant restauration. */
    suspend fun inspect(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val data = readData(uri)
        BackupSummary(data.expenses.size, data.receipts.size, data.lists.size, data.receipts.count { it.imageFile != null })
    }

    suspend fun restore(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val data = readData(uri)
        // Photos d'abord (dans un dossier temporaire), puis remplacement atomique des données.
        val tmp = java.io.File(context.cacheDir, "restore_images").apply { deleteRecursively(); mkdirs() }
        var imageCount = 0
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name.startsWith("receipts/")) {
                        val name = images.safeName(e.name.removePrefix("receipts/"))
                        if (name.isNotBlank()) {
                            java.io.File(tmp, name).outputStream().use { zip.copyTo(it) }
                            imageCount++
                        }
                    }
                    e = zip.nextEntry
                }
            }
        }
        db.withTransaction {
            db.clearAllTables()
            db.categoryDao().insertAll(data.categories)
            data.lists.forEach { db.shoppingListDao().insert(it) }
            db.shoppingListDao().insertItems(data.listItems)
            data.expenses.forEach { db.expenseDao().insert(it) }
            db.expenseDao().insertItems(data.expenseItems)
            data.receipts.forEach { db.receiptDao().insert(it) }
            db.productDao().insertAll(data.products)
        }
        images.deleteAll()
        tmp.listFiles()?.forEach { f -> f.copyTo(images.file(f.name), overwrite = true) }
        tmp.deleteRecursively()
        settings.restore(data.settings)
        BackupSummary(data.expenses.size, data.receipts.size, data.lists.size, imageCount)
    }

    private fun readData(uri: Uri): BackupData {
        val input = context.contentResolver.openInputStream(uri) ?: error("Fichier illisible")
        ZipInputStream(input.buffered()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == "data.json") {
                    val text = zip.readBytes().toString(Charsets.UTF_8)
                    val data = json.decodeFromString(BackupData.serializer(), text)
                    require(data.format == BackupData.FORMAT) { "Ce fichier n'est pas une sauvegarde Mon Budget Courses" }
                    require(data.version <= BackupData.VERSION) { "Sauvegarde créée par une version plus récente de l'application" }
                    return data
                }
                e = zip.nextEntry
            }
        }
        error("Ce fichier n'est pas une sauvegarde Mon Budget Courses")
    }
}
