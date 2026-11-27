package fr.monbudgetcourses.sync

/**
 * Fusion de deux états (local et distant), enregistrement par enregistrement :
 * - la version la plus récemment modifiée l'emporte ;
 * - une suppression l'emporte sur toute modification antérieure (et s'efface devant une modification postérieure) ;
 * - en cas d'égalité stricte de date, le choix est déterministe, pour que tous les appareils convergent.
 *
 * Le résultat est identique quel que soit l'ordre des arguments (fusion commutative).
 */
object SyncMerger {

    fun merge(a: SyncFile, b: SyncFile): SyncFile {
        val tombstones = (a.tombstones + b.tombstones)
            .groupBy { it.uid }
            .map { (_, ts) -> ts.maxWith(compareBy<SyncTombstone> { it.deletedAt }.thenBy { it.kind }) }
            .sortedBy { it.uid }
        val deletedAt = tombstones.associate { it.uid to it.deletedAt }

        val categories = mergeRecords(a.categories, b.categories, deletedAt, { it.uid }, { it.updatedAt })
            .sortedWith(compareBy<SyncCategory> { it.position }.thenBy { it.uid })
        val products = mergeRecords(a.products, b.products, deletedAt, { it.uid }, { it.updatedAt }).sortedBy { it.uid }
        val lists = mergeRecords(a.lists, b.lists, deletedAt, { it.uid }, { it.updatedAt }).sortedBy { it.uid }
        val listUids = lists.map { it.uid }.toSet()
        val categoryUids = categories.map { it.uid }.toSet()

        // Une liste ne peut produire qu'une dépense : si deux appareils l'ont validée hors ligne,
        // seule la dépense la plus récente reste rattachée à la liste.
        val expenses = mergeRecords(a.expenses, b.expenses, deletedAt, { it.uid }, { it.updatedAt })
            .sortedWith(compareByDescending<SyncExpense> { it.updatedAt }.thenBy { it.uid })
            .let { sorted ->
                val usedLists = HashSet<String>()
                sorted.map { e ->
                    val list = e.listUid?.takeIf { it in listUids && usedLists.add(it) }
                    val cat = e.categoryUid?.takeIf { it in categoryUids }
                    if (list != e.listUid || cat != e.categoryUid) e.copy(listUid = list, categoryUid = cat) else e
                }
            }
            .sortedWith(compareBy<SyncExpense> { it.dateMillis }.thenBy { it.uid })

        val budgets = listOf(a.budgets, b.budgets).maxWith(compareBy<SyncBudgets> { it.updatedAt }.thenBy { it.toString() })

        return SyncFile(
            budgets = budgets,
            categories = categories,
            products = products.map { p -> if (p.categoryUid != null && p.categoryUid !in categoryUids) p.copy(categoryUid = null) else p },
            lists = lists,
            expenses = expenses,
            tombstones = tombstones,
        )
    }

    private fun <T : Any> mergeRecords(
        a: List<T>,
        b: List<T>,
        deletedAt: Map<String, Long>,
        uid: (T) -> String,
        updatedAt: (T) -> Long,
    ): List<T> {
        val byUid = LinkedHashMap<String, T>()
        (a + b).forEach { r ->
            val current = byUid[uid(r)]
            byUid[uid(r)] = if (current == null) r else newer(current, r, updatedAt)
        }
        return byUid.values.filter { r -> deletedAt[uid(r)]?.let { it < updatedAt(r) } ?: true }
    }

    private fun <T : Any> newer(x: T, y: T, updatedAt: (T) -> Long): T = when {
        updatedAt(x) > updatedAt(y) -> x
        updatedAt(y) > updatedAt(x) -> y
        else -> if (x.toString() >= y.toString()) x else y
    }
}
