package fr.monbudgetcourses.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.ui.AppActions
import fr.monbudgetcourses.ui.LocalAppActions
import fr.monbudgetcourses.ui.LocalMessenger
import fr.monbudgetcourses.ui.Messenger
import fr.monbudgetcourses.ui.assistant.AssistantScreen
import fr.monbudgetcourses.ui.budget.BudgetScreen
import fr.monbudgetcourses.ui.expense.ExpenseDetailScreen
import fr.monbudgetcourses.ui.expense.ExpenseEditScreen
import fr.monbudgetcourses.ui.history.HistoryScreen
import fr.monbudgetcourses.ui.home.HomeScreen
import fr.monbudgetcourses.ui.lists.ListDetailScreen
import fr.monbudgetcourses.ui.lists.ListsScreen
import fr.monbudgetcourses.ui.quickadd.QuickAddSheet
import fr.monbudgetcourses.ui.scanner.CropScreen
import fr.monbudgetcourses.ui.scanner.ReviewScreen
import fr.monbudgetcourses.ui.scanner.ScannerScreen
import fr.monbudgetcourses.ui.settings.CategoriesScreen
import fr.monbudgetcourses.ui.settings.DataBackupScreen
import fr.monbudgetcourses.ui.settings.NotificationsScreen
import fr.monbudgetcourses.ui.settings.PrivacyScreen
import fr.monbudgetcourses.ui.settings.SettingsScreen
import fr.monbudgetcourses.ui.settings.SyncScreen
import fr.monbudgetcourses.ui.settings.UpdateScreen
import fr.monbudgetcourses.sync.SyncStatus
import fr.monbudgetcourses.ui.stats.StatsScreen
import fr.monbudgetcourses.ui.wallet.WalletScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.reflect.KClass

private data class Tab(val route: Any, val klass: KClass<*>, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val tabs = listOf(
    Tab(Route.Home, Route.Home::class, "Accueil", Icons.Rounded.Home, Icons.Outlined.Home),
    Tab(Route.Lists, Route.Lists::class, "Mes listes", Icons.Rounded.Checklist, Icons.Rounded.Checklist),
    Tab(Route.Scanner, Route.Scanner::class, "Scanner", Icons.Rounded.DocumentScanner, Icons.Rounded.DocumentScanner),
    Tab(Route.Budget, Route.Budget::class, "Budget", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    Tab(Route.History, Route.History::class, "Historique", Icons.Rounded.History, Icons.Rounded.History),
)

private fun NavHostController.navigateTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun NavHostController.back() {
    if (previousBackStackEntry != null) popBackStack()
}

@Composable
fun AppRoot(container: AppContainer, destination: MutableStateFlow<String?>) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, scope) }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    var scanAutoStart by rememberSaveable { mutableStateOf(false) }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val onTab = tabs.any { t -> current?.hierarchy?.any { it.hasRoute(t.klass) } == true }

    val actions = remember {
        AppActions(
            openQuickAdd = { quickAdd = true },
            startScan = { scanAutoStart = true; nav.navigateTab(Route.Scanner) },
        )
    }

    // Ouverture depuis une notification.
    val dest by destination.collectAsState()
    LaunchedEffect(dest) {
        when (dest) {
            "budget" -> nav.navigateTab(Route.Budget)
            "lists" -> nav.navigateTab(Route.Lists)
            "stats" -> { nav.navigateTab(Route.Home); nav.navigate(Route.Stats) }
            "home" -> nav.navigateTab(Route.Home)
        }
        if (dest != null) destination.value = null
    }

    LaunchedEffect(Unit) { container.updates.checkInBackgroundIfDue() }

    // Résultat de la synchronisation, quel que soit l'écran affiché.
    val syncStatus by container.sync.status.collectAsState()
    LaunchedEffect(syncStatus) {
        when (val st = syncStatus) {
            is SyncStatus.Done -> { messenger.show(st.message); container.sync.acknowledge() }
            is SyncStatus.Failed -> {
                messenger.show(st.message, "Réglages") { nav.navigate(Route.Sync) }
                container.sync.acknowledge()
            }
            else -> Unit
        }
    }

    CompositionLocalProvider(LocalMessenger provides messenger, LocalAppActions provides actions) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (onTab) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                        tabs.forEach { t ->
                            val selected = current?.hierarchy?.any { it.hasRoute(t.klass) } == true
                            val isScanner = t.klass == Route.Scanner::class
                            NavigationBarItem(
                                selected = selected,
                                onClick = { nav.navigateTab(t.route) },
                                icon = {
                                    if (isScanner) {
                                        // Bouton central mis en avant, sans décaler les libellés de la barre.
                                        Box(Modifier.size(24.dp).wrapContentSize(unbounded = true), contentAlignment = Alignment.Center) {
                                            Box(
                                                Modifier.offset(y = (-5).dp).size(44.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) { Icon(t.selected, contentDescription = t.label, tint = MaterialTheme.colorScheme.onPrimary) }
                                        }
                                    } else Icon(if (selected) t.selected else t.unselected, contentDescription = t.label)
                                },
                                label = { Text(t.label, maxLines = 1) },
                                alwaysShowLabel = true,
                                colors = if (isScanner) NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent) else NavigationBarItemDefaults.colors(),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Route.Home,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 14 } },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { it / 14 } },
            ) {
                composable<Route.Home> {
                    HomeScreen(
                        onOpenSettings = { nav.navigate(Route.Settings) },
                        onOpenSync = { nav.navigate(Route.Sync) },
                        onOpenUpdate = { nav.navigate(Route.Update) },
                        onOpenList = { nav.navigate(Route.ListDetail(it)) },
                        onOpenExpense = { nav.navigate(Route.ExpenseDetail(it)) },
                        onOpenHistory = { nav.navigateTab(Route.History) },
                        onOpenStats = { nav.navigate(Route.Stats) },
                        onOpenAssistant = { nav.navigate(Route.Assistant) },
                        onOpenBudget = { nav.navigateTab(Route.Budget) },
                    )
                }
                composable<Route.Lists> { ListsScreen(onOpenList = { nav.navigate(Route.ListDetail(it)) }) }
                composable<Route.Scanner> {
                    ScannerScreen(
                        autoStart = scanAutoStart,
                        onAutoStartConsumed = { scanAutoStart = false },
                        onNeedCrop = { nav.navigate(Route.ReceiptCrop) },
                        onReview = { nav.navigate(Route.ReceiptReview) },
                        onOpenWallet = { nav.navigate(Route.Wallet) },
                        onOpenReceipt = { nav.navigate(Route.ExpenseDetail(it)) },
                    )
                }
                composable<Route.Budget> { BudgetScreen(onOpenStats = { nav.navigate(Route.Stats) }, onOpenList = { nav.navigate(Route.ListDetail(it)) }) }
                composable<Route.History> { HistoryScreen(onOpenExpense = { nav.navigate(Route.ExpenseDetail(it)) }) }
                composable<Route.ListDetail> { entry ->
                    val r = entry.toRoute<Route.ListDetail>()
                    ListDetailScreen(r.id, onBack = { nav.back() }, onOpenExpense = { nav.navigate(Route.ExpenseDetail(it)) })
                }
                composable<Route.ExpenseDetail> { entry ->
                    val r = entry.toRoute<Route.ExpenseDetail>()
                    ExpenseDetailScreen(
                        r.id, onBack = { nav.back() },
                        onEditBasic = { nav.navigate(Route.ExpenseEdit(it)) },
                        onEditReceipt = { nav.navigate(Route.ReceiptReview) },
                        onOpenList = { nav.navigate(Route.ListDetail(it)) },
                    )
                }
                composable<Route.ExpenseEdit> { entry -> ExpenseEditScreen(entry.toRoute<Route.ExpenseEdit>().id, onBack = { nav.back() }) }
                composable<Route.ReceiptCrop> {
                    CropScreen(
                        onBack = { container.scanSession.clear(); nav.back() },
                        onAnalyzed = { nav.navigate(Route.ReceiptReview) { popUpTo<Route.ReceiptCrop> { inclusive = true } } },
                    )
                }
                composable<Route.ReceiptReview> {
                    ReviewScreen(
                        onClose = { nav.back() },
                        onRetake = { scanAutoStart = true; nav.back() },
                        onSaved = { id -> nav.navigate(Route.ExpenseDetail(id)) { popUpTo<Route.ReceiptReview> { inclusive = true } } },
                        onOpenExpense = { id -> nav.navigate(Route.ExpenseDetail(id)) { popUpTo<Route.ReceiptReview> { inclusive = true } } },
                    )
                }
                composable<Route.Wallet> { WalletScreen(onBack = { nav.back() }, onOpenExpense = { nav.navigate(Route.ExpenseDetail(it)) }) }
                composable<Route.Stats> { StatsScreen(onBack = { nav.back() }) }
                composable<Route.Assistant> { AssistantScreen(onBack = { nav.back() }) }
                composable<Route.Settings> {
                    SettingsScreen(
                        onBack = { nav.back() },
                        onOpenNotifications = { nav.navigate(Route.Notifications) },
                        onOpenCategories = { nav.navigate(Route.Categories) },
                        onOpenData = { nav.navigate(Route.DataBackup) },
                        onOpenPrivacy = { nav.navigate(Route.Privacy) },
                        onOpenSync = { nav.navigate(Route.Sync) },
                        onOpenUpdate = { nav.navigate(Route.Update) },
                    )
                }
                composable<Route.Categories> { CategoriesScreen(onBack = { nav.back() }) }
                composable<Route.Notifications> { NotificationsScreen(onBack = { nav.back() }) }
                composable<Route.DataBackup> { DataBackupScreen(onBack = { nav.back() }) }
                composable<Route.Privacy> { PrivacyScreen(onBack = { nav.back() }) }
                composable<Route.Sync> { SyncScreen(onBack = { nav.back() }) }
                composable<Route.Update> { UpdateScreen(onBack = { nav.back() }) }
            }
        }
        if (quickAdd) QuickAddSheet(onDismiss = { quickAdd = false })
    }
}

