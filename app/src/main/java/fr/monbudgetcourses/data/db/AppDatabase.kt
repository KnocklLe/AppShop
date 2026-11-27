package fr.monbudgetcourses.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import fr.monbudgetcourses.domain.products.CategoryKeys

@Database(
    entities = [
        CategoryEntity::class,
        ShoppingListEntity::class,
        ListItemEntity::class,
        ExpenseEntity::class,
        ExpenseItemEntity::class,
        ReceiptEntity::class,
        ProductEntity::class,
        TombstoneEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun receiptDao(): ReceiptDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun productDao(): ProductDao
    abstract fun tombstoneDao(): TombstoneDao

    companion object {
        const val NAME = "mon_budget_courses.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .build()

        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}

/**
 * Version 2 : identifiants de synchronisation (uid) et dates de modification, plus la table des
 * suppressions. Les données existantes reçoivent un uid ; catégories par défaut et produits ont un uid
 * déterministe pour se retrouver d'un appareil à l'autre.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val random = "lower(hex(randomblob(16)))"
        db.execSQL("ALTER TABLE categories ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE categories ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE categories SET uid = CASE WHEN `key` IS NOT NULL THEN 'cat-' || `key` ELSE $random END")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_categories_uid ON categories (uid)")

        db.execSQL("ALTER TABLE shopping_lists ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE shopping_lists SET uid = $random")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_shopping_lists_uid ON shopping_lists (uid)")

        db.execSQL("ALTER TABLE expenses ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE expenses SET uid = $random")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_expenses_uid ON expenses (uid)")

        db.execSQL("ALTER TABLE products ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE products SET uid = 'prod-' || `key`, updatedAt = lastUsedAt")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_products_uid ON products (uid)")

        db.execSQL("CREATE TABLE IF NOT EXISTS tombstones (uid TEXT NOT NULL, kind TEXT NOT NULL, deletedAt INTEGER NOT NULL, PRIMARY KEY(uid))")
    }
}

/** Catégories proposées à la première ouverture (modifiables dans les paramètres). */
object DefaultCategories {
    val all: List<CategoryEntity> = listOf(
        CategoryEntity(name = "Fruits et légumes", key = CategoryKeys.FRUITS_LEGUMES, iconKey = "eco", colorArgb = 0xFF43A047, position = 0),
        CategoryEntity(name = "Viandes et poissons", key = CategoryKeys.VIANDES_POISSONS, iconKey = "meat", colorArgb = 0xFFE5735F, position = 1),
        CategoryEntity(name = "Produits laitiers", key = CategoryKeys.PRODUITS_LAITIERS, iconKey = "dairy", colorArgb = 0xFF5B9BD5, position = 2),
        CategoryEntity(name = "Boulangerie", key = CategoryKeys.BOULANGERIE, iconKey = "bakery", colorArgb = 0xFFC99A5B, position = 3),
        CategoryEntity(name = "Boissons", key = CategoryKeys.BOISSONS, iconKey = "drink", colorArgb = 0xFF26A6B8, position = 4),
        CategoryEntity(name = "Épicerie", key = CategoryKeys.EPICERIE, iconKey = "grocery", colorArgb = 0xFFF0A030, position = 5),
        CategoryEntity(name = "Surgelés", key = CategoryKeys.SURGELES, iconKey = "frozen", colorArgb = 0xFF7FB8E6, position = 6),
        CategoryEntity(name = "Hygiène", key = CategoryKeys.HYGIENE, iconKey = "hygiene", colorArgb = 0xFFAB6FC9, position = 7),
        CategoryEntity(name = "Entretien", key = CategoryKeys.ENTRETIEN, iconKey = "cleaning", colorArgb = 0xFF7E949F, position = 8),
        CategoryEntity(name = "Autres", key = CategoryKeys.AUTRES, iconKey = "other", colorArgb = 0xFF9E8576, position = 9),
    )
}
