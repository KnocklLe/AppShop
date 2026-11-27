package fr.monbudgetcourses

import android.content.Context
import androidx.room.withTransaction
import fr.monbudgetcourses.data.backup.BackupManager
import fr.monbudgetcourses.data.backup.ExportManager
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.repo.CategoryRepository
import fr.monbudgetcourses.data.repo.ExpenseRepository
import fr.monbudgetcourses.data.repo.ListRepository
import fr.monbudgetcourses.data.repo.ProductRepository
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import fr.monbudgetcourses.data.settings.SettingsRepository
import fr.monbudgetcourses.notifications.BudgetAlertChecker
import fr.monbudgetcourses.notifications.NotificationScheduler
import fr.monbudgetcourses.notifications.Notifier
import fr.monbudgetcourses.ocr.ReceiptRecognizer
import fr.monbudgetcourses.sync.SyncManager
import fr.monbudgetcourses.update.UpdateManager
import fr.monbudgetcourses.ui.scanner.ScanSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Injection de dépendances manuelle : une instance unique par application. */
class AppContainer(context: Context, val db: AppDatabase = AppDatabase.build(context)) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(context)
    val images = ReceiptImageStore(context)
    val notifier = Notifier(context)
    val scheduler = NotificationScheduler(context)
    val categories = CategoryRepository(db)
    val products = ProductRepository(db, categories)
    val expenses: ExpenseRepository = ExpenseRepository(db, images, products) {
        appScope.launch { runCatching { alerts.check() } }
    }
    val lists = ListRepository(db, products, expenses)
    val alerts = BudgetAlertChecker(settings, { expenses }, notifier)
    val backup = BackupManager(context, db, images, settings)
    val exports = ExportManager(context, db, images, settings)
    val recognizer = ReceiptRecognizer()
    val scanSession = ScanSession()
    val updates = UpdateManager(context, settings, appScope)
    val sync = SyncManager(db, images, settings, appScope) { alerts.check() }

    /** Suppression de toutes les données (dépenses, listes, tickets, photos, réglages). */
    suspend fun wipeAll() {
        db.withTransaction { db.clearAllTables() }
        images.deleteAll()
        settings.reset()
        categories.ensureDefaults()
        scheduler.apply(settings.current())
    }
}
