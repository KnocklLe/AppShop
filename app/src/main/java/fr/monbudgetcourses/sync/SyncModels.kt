package fr.monbudgetcourses.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Contenu du fichier partagé entre appareils (sync.json dans le dépôt GitHub).
 * Les liens entre enregistrements utilisent des identifiants globaux (uid), jamais les identifiants
 * locaux de la base, qui diffèrent d'un téléphone à l'autre.
 */
@Serializable
data class SyncFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val budgets: SyncBudgets = SyncBudgets(),
    val categories: List<SyncCategory> = emptyList(),
    val products: List<SyncProduct> = emptyList(),
    val lists: List<SyncList> = emptyList(),
    val expenses: List<SyncExpense> = emptyList(),
    val tombstones: List<SyncTombstone> = emptyList(),
) {
    companion object {
        const val FORMAT = "mon-budget-courses-sync"
        const val VERSION = 1
    }
}

@Serializable
data class SyncBudgets(val monthlyCents: Long? = null, val weeklyCents: Long? = null, val updatedAt: Long = 0)

@Serializable
data class SyncCategory(
    val uid: String,
    val name: String,
    val key: String? = null,
    val iconKey: String,
    val colorArgb: Long,
    val position: Int,
    val monthlyBudgetCents: Long? = null,
    val updatedAt: Long,
)

@Serializable
data class SyncProduct(
    val uid: String,
    val key: String,
    val name: String,
    val categoryUid: String? = null,
    val lastUnitPriceCents: Long? = null,
    val defaultQuantityMilli: Long = 1000,
    val isFavorite: Boolean = false,
    val usageCount: Int = 0,
    val lastUsedAt: Long = 0,
    val updatedAt: Long,
)

@Serializable
data class SyncList(
    val uid: String,
    val name: String,
    val budgetCents: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val items: List<SyncListItem> = emptyList(),
)

@Serializable
data class SyncListItem(
    val name: String,
    val categoryUid: String? = null,
    val quantityMilli: Long,
    val unitPriceCents: Long,
    val checked: Boolean,
    val position: Int,
    val createdAt: Long,
)

@Serializable
data class SyncExpense(
    val uid: String,
    val amountCents: Long,
    val dateMillis: Long,
    val storeName: String? = null,
    val categoryUid: String? = null,
    val note: String? = null,
    val source: String,
    val listUid: String? = null,
    val discountCents: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val items: List<SyncExpenseItem> = emptyList(),
    val receipt: SyncReceipt? = null,
)

@Serializable
data class SyncExpenseItem(
    val name: String,
    val productKey: String,
    val categoryUid: String? = null,
    val quantityMilli: Long,
    val unitPriceCents: Long,
    val totalCents: Long,
    val isDiscount: Boolean = false,
    val position: Int,
)

@Serializable
data class SyncReceipt(
    val imageFile: String? = null,
    val storeAddress: String? = null,
    val hasTime: Boolean = false,
    val totalHtCents: Long? = null,
    val totalTtcCents: Long? = null,
    val paidCents: Long? = null,
    val rawText: String = "",
    val imageHash: Long? = null,
    val createdAt: Long,
)

@Serializable
data class SyncTombstone(val uid: String, val kind: String, val deletedAt: Long)

object SyncJson {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(file: SyncFile): String = json.encodeToString(SyncFile.serializer(), file)

    fun decode(text: String): SyncFile {
        val file = json.decodeFromString(SyncFile.serializer(), text)
        require(file.format == SyncFile.FORMAT) { "Le fichier distant n'est pas un fichier de synchronisation Mon Budget Courses" }
        require(file.version <= SyncFile.VERSION) { "Fichier créé par une version plus récente de l'application : mets-la à jour" }
        return file
    }
}
