package fr.monbudgetcourses.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun receiptDao(): ReceiptDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun productDao(): ProductDao

    companion object {
        const val NAME = "mon_budget_courses.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .build()

        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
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
