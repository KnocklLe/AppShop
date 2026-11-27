package fr.monbudgetcourses.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.MIGRATION_1_2
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Vérifie qu'une base créée par la version 1.0.0 est migrée sans perte vers le schéma 2. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class MigrationTest {

    @Test fun `migration 1 vers 2 conserve les donnees et attribue des uid`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)

        // Création d'une base « version 1 » à partir du schéma exporté par Room.
        val schema = Json.parseToJsonElement(File("schemas/fr.monbudgetcourses.data.db.AppDatabase/1.json").readText()).jsonObject["database"]!!.jsonObject
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                schema["entities"]!!.jsonArray.forEach { e ->
                    val table = e.jsonObject["tableName"]!!.jsonPrimitive.content
                    db.execSQL(e.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    e.jsonObject["indices"]?.jsonArray?.forEach { i ->
                        db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    }
                }
                schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }).build()
        val v1 = FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
        v1.execSQL("INSERT INTO categories (id, name, `key`, iconKey, colorArgb, position) VALUES (1, 'Boissons', 'boissons', 'drink', 0, 0)")
        v1.execSQL("INSERT INTO categories (id, name, `key`, iconKey, colorArgb, position) VALUES (2, 'Animaux', NULL, 'pets', 0, 1)")
        v1.execSQL("INSERT INTO shopping_lists (id, name, createdAt, updatedAt) VALUES (1, 'Courses', 0, 0)")
        v1.execSQL("INSERT INTO expenses (id, amountCents, dateMillis, categoryId, source, listId, discountCents, createdAt, updatedAt) VALUES (1, 3050, 0, 1, 'LIST', 1, 0, 0, 0)")
        v1.execSQL("INSERT INTO expenses (id, amountCents, dateMillis, source, discountCents, createdAt, updatedAt) VALUES (2, 1200, 0, 'QUICK', 0, 0, 0)")
        v1.execSQL("INSERT INTO products (id, `key`, name, isFavorite, usageCount, lastUsedAt, defaultQuantityMilli) VALUES (1, 'lait', 'Lait', 1, 3, 77, 1000)")
        v1.close()

        // Ouverture par l'application version 2 : Room applique la migration puis valide le schéma.
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2).allowMainThreadQueries().build()
        val cats = db.categoryDao().getAll()
        assertEquals("cat-boissons", cats.first { it.id == 1L }.uid)
        assertEquals(32, cats.first { it.id == 2L }.uid.length)
        val expenses = db.expenseDao().getAllEntities()
        assertEquals(2, expenses.size)
        assertEquals(3050L, expenses.first { it.id == 1L }.amountCents)
        assertEquals(2, expenses.map { it.uid }.toSet().size)
        assertTrue(expenses.all { it.uid.length == 32 })
        val product = db.productDao().getAll().single()
        assertEquals("prod-lait", product.uid)
        assertEquals(77L, product.updatedAt)
        assertTrue(db.tombstoneDao().getAll().isEmpty())
        db.close()
        context.deleteDatabase(name)
        Unit
    }
}
