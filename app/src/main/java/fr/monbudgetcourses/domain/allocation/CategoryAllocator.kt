package fr.monbudgetcourses.domain.allocation

data class AllocItem(val categoryId: Long?, val totalCents: Long)

/**
 * Répartit le montant réellement payé d'une dépense entre catégories.
 *
 * - Sans articles : tout va dans la catégorie de la dépense (ou « non classé » = null).
 * - Avec articles : répartition proportionnelle au montant des articles positifs
 *   (les remises réduisent globalement le montant payé), méthode du plus fort reste
 *   pour que la somme des parts soit exactement égale au montant payé.
 *
 * Garantit qu'une dépense n'est jamais comptée deux fois dans les statistiques par catégorie.
 */
object CategoryAllocator {
    fun allocate(amountCents: Long, fallbackCategoryId: Long?, items: List<AllocItem>): Map<Long?, Long> {
        val weights = LinkedHashMap<Long?, Long>()
        items.filter { it.totalCents > 0 }.forEach { weights[it.categoryId] = (weights[it.categoryId] ?: 0) + it.totalCents }
        if (weights.isEmpty() || amountCents == 0L) return mapOf(fallbackCategoryId to amountCents)
        val totalWeight = weights.values.sum()
        val keys = weights.keys.toList()
        val base = LongArray(keys.size)
        val remainders = LongArray(keys.size)
        keys.forEachIndexed { i, k ->
            val num = amountCents * weights.getValue(k)
            base[i] = Math.floorDiv(num, totalWeight)
            remainders[i] = Math.floorMod(num, totalWeight)
        }
        var left = amountCents - base.sum()
        val order = keys.indices.sortedByDescending { remainders[it] }
        var idx = 0
        while (left > 0 && order.isNotEmpty()) {
            base[order[idx % order.size]] += 1
            left--
            idx++
        }
        return keys.withIndex().associate { (i, k) -> k to base[i] }
    }
}
