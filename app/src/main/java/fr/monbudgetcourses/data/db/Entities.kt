package fr.monbudgetcourses.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable
import java.util.UUID

/** Identifiant global d'un enregistrement, identique sur tous les appareils synchronisés. */
fun newUid(): String = UUID.randomUUID().toString().replace("-", "")

/** Origine d'une dépense. Toutes alimentent le même système comptable (table expenses). */
enum class ExpenseSource { QUICK, LIST, RECEIPT }

@Entity(tableName = "categories", indices = [Index(value = ["key"], unique = true), Index(value = ["uid"], unique = true)])
@Serializable
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Clé stable pour les catégories par défaut ; null pour les catégories créées par l'utilisateur. */
    val key: String? = null,
    val iconKey: String,
    val colorArgb: Long,
    val position: Int,
    val monthlyBudgetCents: Long? = null,
    /** Catégories par défaut : "cat-<clé>" (identique sur tous les appareils). */
    @ColumnInfo(defaultValue = "") val uid: String = key?.let { "cat-$it" } ?: newUid(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(tableName = "shopping_lists", indices = [Index(value = ["uid"], unique = true)])
@Serializable
data class ShoppingListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val budgetCents: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** Date de fin des courses (dépense créée). */
    val completedAt: Long? = null,
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
)

@Entity(
    tableName = "list_items",
    foreignKeys = [
        ForeignKey(entity = ShoppingListEntity::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("listId"), Index("categoryId")],
)
@Serializable
data class ListItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val name: String,
    val categoryId: Long?,
    val quantityMilli: Long = 1000,
    /** 0 = prix non renseigné. */
    val unitPriceCents: Long = 0,
    val checked: Boolean = false,
    val position: Int = 0,
    val createdAt: Long,
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = ShoppingListEntity::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("dateMillis"), Index("categoryId"), Index(value = ["listId"], unique = true), Index(value = ["uid"], unique = true)],
)
@Serializable
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Montant réellement payé, en centimes. */
    val amountCents: Long,
    val dateMillis: Long,
    val storeName: String? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val source: ExpenseSource,
    /** Liste de courses à l'origine de la dépense (au plus une dépense par liste : index unique). */
    val listId: Long? = null,
    /** Réductions obtenues (valeur positive, informative : déjà déduites du montant payé). */
    val discountCents: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
)

@Entity(
    tableName = "expense_items",
    foreignKeys = [
        ForeignKey(entity = ExpenseEntity::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("expenseId"), Index("categoryId"), Index("productKey")],
)
@Serializable
data class ExpenseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expenseId: Long,
    val name: String,
    val productKey: String,
    val categoryId: Long?,
    val quantityMilli: Long,
    val unitPriceCents: Long,
    val totalCents: Long,
    val isDiscount: Boolean = false,
    val position: Int,
)

@Entity(
    tableName = "receipts",
    foreignKeys = [
        ForeignKey(entity = ExpenseEntity::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["expenseId"], unique = true)],
)
@Serializable
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expenseId: Long,
    /** Nom du fichier de la photo dans le stockage privé de l'application (filesDir/receipts). */
    val imageFile: String?,
    val storeAddress: String? = null,
    /** Vrai si l'heure figurait sur le ticket. */
    val hasTime: Boolean = false,
    val totalHtCents: Long? = null,
    val totalTtcCents: Long? = null,
    val paidCents: Long? = null,
    val rawText: String = "",
    /** Empreinte perceptuelle de la photo (dHash), pour détecter un même ticket importé deux fois. */
    val imageHash: Long? = null,
    val createdAt: Long,
)

@Entity(tableName = "products", indices = [Index(value = ["key"], unique = true), Index(value = ["uid"], unique = true)])
@Serializable
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val name: String,
    val categoryId: Long?,
    val lastUnitPriceCents: Long? = null,
    val defaultQuantityMilli: Long = 1000,
    /** Produit habituel, proposé pour les prochaines listes. */
    val isFavorite: Boolean = false,
    val usageCount: Int = 0,
    val lastUsedAt: Long = 0,
    /** "prod-<clé>" : un même produit a le même identifiant sur tous les appareils. */
    @ColumnInfo(defaultValue = "") val uid: String = "prod-$key",
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/** Trace d'une suppression, pour la propager aux autres appareils lors de la synchronisation. */
@Entity(tableName = "tombstones")
@Serializable
data class TombstoneEntity(
    @PrimaryKey val uid: String,
    val kind: String,
    val deletedAt: Long,
)

data class ExpenseWithItems(
    @Embedded val expense: ExpenseEntity,
    @Relation(parentColumn = "id", entityColumn = "expenseId") val items: List<ExpenseItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "expenseId") val receipt: ReceiptEntity?,
)

data class ReceiptWithExpense(
    @Embedded val receipt: ReceiptEntity,
    @Relation(parentColumn = "expenseId", entityColumn = "id") val expense: ExpenseEntity?,
    @Relation(parentColumn = "expenseId", entityColumn = "expenseId") val items: List<ExpenseItemEntity>,
)

data class StoreCount(
    @ColumnInfo(name = "storeName") val storeName: String,
    @ColumnInfo(name = "uses") val uses: Int,
)
