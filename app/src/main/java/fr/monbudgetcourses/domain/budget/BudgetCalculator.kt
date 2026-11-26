package fr.monbudgetcourses.domain.budget

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class BudgetLevel { NONE, OK, WARNING, EXCEEDED }

/**
 * État d'un budget. Seuils : vert < 80 %, orange de 80 % à 100 % inclus, rouge au-delà.
 * Les comparaisons se font en entiers (centimes) pour éviter toute erreur d'arrondi.
 */
data class BudgetStatus(val budgetCents: Long?, val spentCents: Long) {
    val hasBudget: Boolean get() = budgetCents != null && budgetCents > 0
    val remainingCents: Long? get() = if (hasBudget) budgetCents!! - spentCents else null
    val overspentCents: Long get() = if (hasBudget) maxOf(0, spentCents - budgetCents!!) else 0
    val ratio: Float get() = if (hasBudget) spentCents.toFloat() / budgetCents!!.toFloat() else 0f
    val percentUsed: Int get() = if (hasBudget) ((spentCents * 100 + budgetCents!! / 2) / budgetCents).toInt() else 0
    val level: BudgetLevel
        get() = when {
            !hasBudget -> BudgetLevel.NONE
            spentCents > budgetCents!! -> BudgetLevel.EXCEEDED
            spentCents * 100 >= budgetCents * 80 -> BudgetLevel.WARNING
            else -> BudgetLevel.OK
        }
}

object BudgetCalculator {
    fun status(budgetCents: Long?, spentCents: Long) = BudgetStatus(budgetCents, spentCents)

    /** Montant disponible par jour jusqu'à la fin du mois (jour courant inclus). */
    fun dailyAllowance(remainingCents: Long, today: LocalDate): Long? {
        if (remainingCents <= 0) return null
        val end = YearMonth.from(today).atEndOfMonth()
        val days = ChronoUnit.DAYS.between(today, end) + 1
        return if (days <= 0) null else remainingCents / days
    }

    /** Message court associé à un niveau d'alerte. */
    fun label(status: BudgetStatus): String = when (status.level) {
        BudgetLevel.NONE -> "Aucun budget défini"
        BudgetLevel.OK -> "Budget maîtrisé"
        BudgetLevel.WARNING -> if (status.spentCents == status.budgetCents) "Budget atteint" else "Attention : ${status.percentUsed} % utilisés"
        BudgetLevel.EXCEEDED -> "Budget dépassé"
    }
}
