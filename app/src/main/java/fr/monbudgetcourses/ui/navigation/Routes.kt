package fr.monbudgetcourses.ui.navigation

import kotlinx.serialization.Serializable

object Route {
    @Serializable data object Home
    @Serializable data object Lists
    @Serializable data object Scanner
    @Serializable data object Budget
    @Serializable data object History
    @Serializable data class ListDetail(val id: Long)
    @Serializable data class ExpenseDetail(val id: Long)
    @Serializable data class ExpenseEdit(val id: Long)
    @Serializable data object ReceiptCrop
    @Serializable data object ReceiptReview
    @Serializable data object Wallet
    @Serializable data object Stats
    @Serializable data object Assistant
    @Serializable data object Settings
    @Serializable data object Categories
    @Serializable data object Notifications
    @Serializable data object DataBackup
    @Serializable data object Privacy
    @Serializable data object Sync
    @Serializable data object Update
}
