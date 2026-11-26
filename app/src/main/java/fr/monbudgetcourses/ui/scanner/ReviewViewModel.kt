package fr.monbudgetcourses.ui.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.monbudgetcourses.AppContainer
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.domain.receipt.DraftItem
import fr.monbudgetcourses.domain.receipt.DuplicateDetector
import fr.monbudgetcourses.domain.receipt.DuplicateMatch
import fr.monbudgetcourses.domain.receipt.ReceiptCandidate
import fr.monbudgetcourses.domain.receipt.ReceiptDraft
import fr.monbudgetcourses.domain.receipt.ReceiptField
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

data class ReviewUi(
    val draft: ReceiptDraft,
    val totalText: String,
    val paidText: String,
    val htText: String,
    val saving: Boolean = false,
    val duplicate: DuplicateMatch? = null,
    val error: String? = null,
)

class ReviewViewModel(private val c: AppContainer) : ViewModel() {
    private val initial = c.scanSession.draft.value
    val hasDraft = initial != null

    private val _ui = MutableStateFlow(
        (initial ?: ReceiptDraft()).let { d ->
            ReviewUi(
                draft = d,
                totalText = d.totalTtcCents?.let { Money.toInput(it) }.orEmpty(),
                paidText = d.paidCents?.let { Money.toInput(it) }.orEmpty(),
                htText = d.totalHtCents?.let { Money.toInput(it) }.orEmpty(),
            )
        }
    )
    val ui: StateFlow<ReviewUi> = _ui.asStateFlow()

    val categories: StateFlow<List<CategoryEntity>> = c.categories.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val stores: StateFlow<List<String>> = c.expenses.observeRecentStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun edit(clearField: ReceiptField? = null, block: (ReceiptDraft) -> ReceiptDraft) = _ui.update { u ->
        val d = block(u.draft)
        u.copy(draft = if (clearField != null) d.copy(uncertain = d.uncertain - clearField) else d, error = null)
    }

    fun setStore(v: String) = edit(ReceiptField.STORE) { it.copy(storeName = v.take(60)) }
    fun setAddress(v: String) = edit(ReceiptField.ADDRESS) { it.copy(storeAddress = v.take(120)) }
    fun setDate(v: LocalDate) = edit(ReceiptField.DATE) { it.copy(date = v) }
    fun setTime(v: LocalTime?) = edit(ReceiptField.TIME) { it.copy(time = v) }
    fun setNote(v: String) = edit { it.copy(note = v.take(200)) }

    fun setTotal(text: String) = _ui.update { u ->
        u.copy(totalText = text, draft = u.draft.copy(totalTtcCents = Money.parse(text)?.takeIf { it > 0 }, uncertain = u.draft.uncertain - ReceiptField.TOTAL), error = null)
    }
    fun setPaid(text: String) = _ui.update { u ->
        u.copy(paidText = text, draft = u.draft.copy(paidCents = Money.parse(text)?.takeIf { it > 0 }, uncertain = u.draft.uncertain - ReceiptField.PAID), error = null)
    }
    fun setHt(text: String) = _ui.update { u -> u.copy(htText = text, draft = u.draft.copy(totalHtCents = Money.parse(text)?.takeIf { it > 0 })) }

    fun useItemsSumAsTotal() {
        val sum = _ui.value.draft.itemsSumCents
        if (sum > 0) {
            setTotal(Money.toInput(sum))
            if (_ui.value.draft.paidCents != null) setPaid(Money.toInput(sum))
        }
    }

    fun upsertItem(item: DraftItem) = edit { d ->
        val exists = d.items.any { it.uid == item.uid }
        val items = if (exists) d.items.map { if (it.uid == item.uid) item.copy(uncertain = false) else it } else d.items + item.copy(uncertain = false)
        d.copy(items = items, uncertain = if (items.none { it.uncertain }) d.uncertain - ReceiptField.ITEMS else d.uncertain)
    }

    fun removeItem(uid: Long) = edit { d -> d.copy(items = d.items.filterNot { it.uid == uid }) }

    fun markItemsVerified() = edit(ReceiptField.ITEMS) { d -> d.copy(items = d.items.map { it.copy(uncertain = false) }) }

    suspend fun categoryFor(name: String) = c.products.categoryFor(name)

    /** Validation : vérifie les doublons puis enregistre. */
    fun validate(force: Boolean = false, attachTo: Long? = null, onSaved: (Long) -> Unit) {
        val d = _ui.value.draft
        if (d.amountCents <= 0) {
            _ui.update { it.copy(error = "Indique le montant total du ticket") }
            return
        }
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            if (!force && attachTo == null && d.expenseId == null) {
                val match = DuplicateDetector.find(
                    ReceiptCandidate(d.amountCents, d.date, d.time, d.storeName.ifBlank { null }, d.imageHash),
                    c.expenses.duplicateCandidates(d.date, d.expenseId),
                )
                if (match != null) {
                    _ui.update { it.copy(saving = false, duplicate = match) }
                    return@launch
                }
            }
            val id = runCatching { c.expenses.saveReceipt(d, attachTo) }.getOrElse { e ->
                _ui.update { it.copy(saving = false, error = e.message ?: "Erreur lors de l'enregistrement") }
                return@launch
            }
            c.scanSession.clear()
            _ui.update { it.copy(saving = false, duplicate = null) }
            onSaved(id)
        }
    }

    fun dismissDuplicate() = _ui.update { it.copy(duplicate = null) }

    /** Abandon : supprime la photo si le ticket n'a jamais été enregistré. */
    fun discard() {
        val d = _ui.value.draft
        if (d.expenseId == null) d.imageFile?.let { c.images.delete(it) }
        c.scanSession.clear()
    }
}
