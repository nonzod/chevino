package app.chevino.ui.tasting

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.TastingRepository
import app.chevino.core.domain.UserRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.DeleteTasting
import app.chevino.core.domain.usecase.SaveTasting
import app.chevino.core.domain.usecase.chooseBottleCellar
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorCategory
import app.chevino.core.model.DescriptorId
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.Rating
import app.chevino.core.model.TastingBottle
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineId
import app.chevino.core.model.fold
import app.chevino.core.model.onSuccess
import app.chevino.navigation.TastingEditRoute
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DescriptorGroup(val category: DescriptorCategory, val items: List<Descriptor>)

data class TastingForm(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    /** Bevuta di un altro autore: si può solo guardare. */
    val readOnly: Boolean = false,
    val authorName: String? = null,
    val vintageId: VintageId? = null,
    val date: LocalDate = LocalDate.now(),
    val rating: Rating = Rating.DEFAULT,
    val review: String = "",
    val place: String = "",
    val selected: Set<DescriptorId> = emptySet(),
    /** Bottiglia tolta dalla cantina per questa bevuta. */
    val takeBottle: Boolean = false,
    val bottleCellarId: CellarId? = null,
    /** Bottiglia che la bevuta aveva già tolto (all'apertura). */
    val originalBottle: TastingBottle? = null,
    val saving: Boolean = false,
    val showErrors: Boolean = false,
)

data class CellarOption(val cellar: Cellar, val available: Int)

data class TastingEditUiState(
    val form: TastingForm = TastingForm(),
    val vintages: List<Vintage> = emptyList(),
    val smells: List<DescriptorGroup> = emptyList(),
    val tastes: List<DescriptorGroup> = emptyList(),
    /** Cantine da cui si può prendere una bottiglia dell'annata scelta. */
    val cellarOptions: List<CellarOption> = emptyList(),
)

sealed interface TastingEvent {
    /** Bottiglie finite nel frattempo: non si è salvato nulla, si può riprovare senza bottiglia. */
    data object NoBottles : TastingEvent
    data object SaveFailed : TastingEvent
    data object Done : TastingEvent
}

/** Azioni del form: le sezioni della schermata ricevono questo, non il ViewModel. */
interface TastingActions {
    fun setVintage(id: VintageId)
    fun addVintage(year: Int?)
    fun setTakeBottle(take: Boolean)
    fun setBottleCellar(id: CellarId)
}

@HiltViewModel
class TastingEditViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val wines: WineRepository,
    private val tastings: TastingRepository,
    private val descriptors: DescriptorRepository,
    private val users: UserRepository,
    private val cellars: CellarRepository,
    private val saveTasting: SaveTasting,
    private val deleteTasting: DeleteTasting,
) : ViewModel(), TastingActions {
    private val route = savedState.toRoute<TastingEditRoute>()
    private val wineId = WineId(route.wineId)
    private val tastingId = route.tastingId?.let(::TastingId)

    /**
     * Id della bevuta nuova, scelto una volta e conservato anche se il processo viene chiuso:
     * ripetere il salvataggio aggiorna la stessa bevuta invece di crearne un'altra.
     */
    private val newId: TastingId by lazy {
        savedState.get<String>(KEY_NEW_ID)?.let(::TastingId)
            ?: tastings.newId().also { savedState[KEY_NEW_ID] = it.value }
    }

    private val form = MutableStateFlow(TastingForm(isNew = tastingId == null))
    private val categories = MutableStateFlow<List<DescriptorCategory>>(emptyList())

    private val eventQueue = EventQueue<TastingEvent>()
    val events: Flow<TastingEvent> = eventQueue.events

    private val cellarOptionsFlow = combine(
        form,
        cellars.observeStockForWine(wineId),
        cellars.observeCellars(),
    ) { f, stock, cellarList ->
        val vintageId = f.vintageId ?: return@combine emptyList()
        val qty = stock.filter { it.vintageId == vintageId }.associate { it.cellarId to it.quantity }
        cellarList.mapNotNull { c ->
            // La bottiglia già tolta da questa bevuta resta "disponibile" per lei.
            val own = if (f.originalBottle == TastingBottle(c.id, vintageId)) 1 else 0
            val available = (qty[c.id] ?: 0) + own
            if (available > 0) CellarOption(c, available) else null
        }
    }

    val state: StateFlow<TastingEditUiState> = combine(
        form,
        wines.observeVintages(wineId),
        descriptors.observeAll(),
        categories,
        cellarOptionsFlow,
    ) { f, vintages, all, cats, options ->
        TastingEditUiState(f, vintages, group(all, cats, DescriptorKind.ODORE), group(all, cats, DescriptorKind.SAPORE), options)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TastingEditUiState())

    init {
        viewModelScope.launch {
            categories.value = descriptors.categories()
            val existing = tastingId?.let { tastings.get(it) }
            val bottle = existing?.let { cellars.tastingBottle(it.id) }
            form.value = if (existing != null) {
                TastingForm(
                    loaded = true,
                    isNew = false,
                    readOnly = !tastings.isMine(existing),
                    authorName = users.get(existing.authorId)?.displayName,
                    vintageId = existing.vintageId,
                    date = existing.date,
                    rating = existing.rating,
                    review = existing.review,
                    place = existing.place,
                    selected = existing.descriptorIds,
                    takeBottle = bottle != null,
                    bottleCellarId = bottle?.cellarId,
                    originalBottle = bottle,
                )
            } else {
                TastingForm(loaded = true, isNew = true, vintageId = route.vintageId?.let(::VintageId))
            }
        }
    }

    private fun group(all: List<Descriptor>, cats: List<DescriptorCategory>, kind: DescriptorKind): List<DescriptorGroup> {
        val byCategory = all.filter { it.kind == kind }.groupBy { it.category }
        return cats.filter { it.kind == kind }.mapNotNull { c -> byCategory[c.key]?.let { DescriptorGroup(c, it) } }
    }

    private fun edit(transform: (TastingForm) -> TastingForm) =
        form.update { if (it.readOnly) it else transform(it) }

    override fun setVintage(id: VintageId) = edit { it.copy(vintageId = id) }
    fun setDate(date: LocalDate) = edit { it.copy(date = date) }
    fun setRating(r: Rating) = edit { it.copy(rating = r) }
    fun setReview(v: String) = edit { it.copy(review = v) }
    fun setPlace(v: String) = edit { it.copy(place = v) }
    override fun setTakeBottle(take: Boolean) = edit { it.copy(takeBottle = take) }
    override fun setBottleCellar(id: CellarId) = edit { it.copy(bottleCellarId = id, takeBottle = true) }
    fun toggle(id: DescriptorId) = edit { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id) }

    override fun addVintage(year: Int?) {
        viewModelScope.launch { wines.addVintage(wineId, year).onSuccess(::setVintage) }
    }

    fun addCustom(kind: DescriptorKind, label: String) {
        if (label.isBlank() || form.value.readOnly) return
        viewModelScope.launch { descriptors.addCustom(kind, label)?.let { toggle(it.id) } }
    }

    fun save() {
        val f = form.value
        if (f.readOnly || f.saving) return
        val vintageId = f.vintageId ?: run {
            form.update { it.copy(showErrors = true) }
            return
        }
        val bottleCellar = chooseBottleCellar(f.takeBottle, f.bottleCellarId, state.value.cellarOptions.map { it.cellar.id })
        val draft = TastingDraft(vintageId, f.date, f.rating, f.review, f.place, f.selected)
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            saveTasting(tastingId, draft, bottleCellar, newId = if (tastingId == null) newId else null).fold(
                onFailure = { error ->
                    // Niente è stato salvato: si sblocca il form e si spiega perché.
                    if (error == CellarError.NotEnoughBottles) {
                        form.update { it.copy(saving = false, takeBottle = false) }
                        eventQueue.send(TastingEvent.NoBottles)
                    } else {
                        form.update { it.copy(saving = false) }
                        eventQueue.send(TastingEvent.SaveFailed)
                    }
                },
                onSuccess = { eventQueue.send(TastingEvent.Done) },
            )
        }
    }

    fun delete() {
        val id = tastingId ?: return
        if (form.value.readOnly) return
        viewModelScope.launch {
            deleteTasting(id).fold(
                onFailure = { eventQueue.send(TastingEvent.SaveFailed) },
                onSuccess = { eventQueue.send(TastingEvent.Done) },
            )
        }
    }

    private companion object {
        const val KEY_NEW_ID = "newTastingId"
    }
}
