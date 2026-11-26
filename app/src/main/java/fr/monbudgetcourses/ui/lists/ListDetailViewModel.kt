package fr.monbudgetcourses.ui.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseEntity
import fr.monbudgetcourses.data.db.ListItemEntity
import fr.monbudgetcourses.data.db.ProductEntity
import fr.monbudgetcourses.data.db.ShoppingListEntity
import fr.monbudgetcourses.data.repo.totalCents
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import fr.monbudgetcourses.domain.budget.BudgetStatus
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoryGroup(val category: CategoryEntity?, val items: List<ListItemEntity>) {
    val totalCents: Long get() = items.sumOf { it.totalCents() }
}

data class ListDetailState(
    val loaded: Boolean = false,
    val list: ShoppingListEntity? = null,
    val groups: List<CategoryGroup> = emptyList(),
    val itemCount: Int = 0,
    val checkedCount: Int = 0,
    val totalCents: Long = 0,
    val checkedTotalCents: Long = 0,
    val unpricedCount: Int = 0,
    val budget: BudgetStatus? = null,
    val expense: ExpenseEntity? = null,
    val categories: List<CategoryEntity> = emptyList(),
)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ListDetailViewModel(private val c: AppContainer, val listId: Long) : ViewModel() {

    val state: StateFlow<ListDetailState> = combine(
        c.lists.observeList(listId), c.lists.observeItems(listId), c.categories.observeAll(), c.lists.observeExpense(listId),
    ) { list, items, cats, expense ->
        val byCat = items.groupBy { it.categoryId }
        val ordered = cats.mapNotNull { cat -> byCat[cat.id]?.let { CategoryGroup(cat, it) } } +
            (byCat[null]?.let { listOf(CategoryGroup(null, it)) } ?: emptyList()) +
            byCat.filterKeys { k -> k != null && cats.none { it.id == k } }.values.map { CategoryGroup(null, it) }
        val total = items.sumOf { it.totalCents() }
        ListDetailState(
            loaded = true,
            list = list,
            groups = ordered.map { g -> g.copy(items = g.items.sortedWith(compareBy<ListItemEntity> { it.checked }.thenBy { it.position })) },
            itemCount = items.size,
            checkedCount = items.count { it.checked },
            totalCents = total,
            checkedTotalCents = items.filter { it.checked }.sumOf { it.totalCents() },
            unpricedCount = items.count { it.unitPriceCents <= 0 },
            budget = list?.budgetCents?.let { BudgetCalculator.status(it, total) },
            expense = expense,
            categories = cats,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListDetailState())

    val favorites: StateFlow<List<ProductEntity>> = c.products.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val frequent: StateFlow<List<ProductEntity>> = c.products.observeFrequent(40)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val query = MutableStateFlow("")
    val suggestions: StateFlow<List<ProductEntity>> = query.debounce(120).mapLatest { q -> c.products.suggestions(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentStores: StateFlow<List<String>> = c.expenses.observeRecentStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun quickAdd(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        viewModelScope.launch { c.lists.addItem(listId, n, null, 1000, 0) }
        query.value = ""
    }

    fun addProduct(p: ProductEntity) {
        viewModelScope.launch { c.lists.addItem(listId, p.name, p.categoryId, p.defaultQuantityMilli, p.lastUnitPriceCents ?: 0) }
        query.value = ""
    }

    fun addProducts(selection: List<ProductEntity>) = viewModelScope.launch { c.lists.addProducts(listId, selection) }

    fun save(item: ListItemEntity, favorite: Boolean, isNew: Boolean) = viewModelScope.launch {
        if (isNew) c.lists.addItem(listId, item.name, item.categoryId, item.quantityMilli, item.unitPriceCents, favorite)
        else c.lists.updateItem(item, favorite)
        c.products.setFavoriteByName(item.name, item.categoryId, favorite, item.unitPriceCents.takeIf { it > 0 })
    }

    suspend fun isFavorite(name: String) = c.products.isFavorite(name)

    fun toggle(item: ListItemEntity) = viewModelScope.launch { c.lists.setChecked(item, !item.checked) }
    fun delete(item: ListItemEntity) = viewModelScope.launch { c.lists.deleteItem(item) }
    fun restore(item: ListItemEntity) = viewModelScope.launch { c.lists.restoreItem(item) }
    fun uncheckAll() = viewModelScope.launch { c.lists.uncheckAll(listId) }
    fun rename(name: String) = viewModelScope.launch { c.lists.rename(listId, name) }
    fun setBudget(cents: Long?) = viewModelScope.launch { c.lists.setBudget(listId, cents) }

    fun finish(amountCents: Long, store: String?, dateMillis: Long, note: String?, onDone: () -> Unit) = viewModelScope.launch {
        c.lists.finish(listId, amountCents, store, dateMillis, note)
        onDone()
    }
}
