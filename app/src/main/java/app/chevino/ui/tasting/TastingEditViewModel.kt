package app.chevino.ui.tasting

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.UserDao
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.repo.CellarRepository
import app.chevino.core.data.repo.DescriptorCategory
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.data.repo.NotEnoughBottlesException
import app.chevino.core.data.repo.TastingDraft
import app.chevino.core.data.repo.TastingRepository
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.Rating
import app.chevino.navigation.TastingEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DescriptorGroup(val category: DescriptorCategory, val items: List<DescriptorEntity>)

data class TastingForm(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    /** Bevuta di un altro autore: si può solo guardare. */
    val readOnly: Boolean = false,
    val authorName: String? = null,
    val vintageId: String? = null,
    val date: LocalDate = LocalDate.now(),
    val rating: Rating = Rating(6),
    val review: String = "",
    val place: String = "",
    val selected: Set<String> = emptySet(),
    /** Bottiglia tolta dalla cantina per questa bevuta. */
    val takeBottle: Boolean = false,
    val bottleCellarId: String? = null,
    /** Cantina da cui la bevuta aveva già tolto la bottiglia (all'apertura). */
    val originalBottle: Pair<String, String>? = null,
    val saving: Boolean = false,
    val showErrors: Boolean = false,
)

data class CellarOption(val cellar: CellarEntity, val available: Int)

data class TastingEditUiState(
    val form: TastingForm = TastingForm(),
    val vintages: List<VintageEntity> = emptyList(),
    val smells: List<DescriptorGroup> = emptyList(),
    val tastes: List<DescriptorGroup> = emptyList(),
    /** Cantine da cui si può prendere una bottiglia dell'annata scelta. */
    val cellarOptions: List<CellarOption> = emptyList(),
)

sealed interface TastingEvent {
    data object NoBottles : TastingEvent
}

@HiltViewModel
class TastingEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wines: WineRepository,
    private val tastings: TastingRepository,
    private val descriptors: DescriptorRepository,
    private val users: UserDao,
    private val cellars: CellarRepository,
) : ViewModel() {
    private val route = savedState.toRoute<TastingEditRoute>()
    private val form = MutableStateFlow(TastingForm(isNew = route.tastingId == null))

    private val _events = MutableSharedFlow<TastingEvent>(extraBufferCapacity = 2)
    val events: SharedFlow<TastingEvent> = _events

    private val cellarOptionsFlow = combine(
        form,
        cellars.observeStockForWine(route.wineId),
        cellars.observeCellars(),
    ) { f, stock, cellarList ->
        val vintageId = f.vintageId ?: return@combine emptyList()
        val qty = stock.filter { it.vintageId == vintageId }.associate { it.cellarId to it.quantity }
        cellarList.mapNotNull { c ->
            // La bottiglia già tolta da questa bevuta resta "disponibile" per lei.
            val own = if (f.originalBottle == (vintageId to c.id)) 1 else 0
            val available = (qty[c.id] ?: 0) + own
            if (available > 0) CellarOption(c, available) else null
        }
    }

    val state: StateFlow<TastingEditUiState> = combine(
        form,
        wines.observeVintages(route.wineId),
        descriptors.observeAll(),
        cellarOptionsFlow,
    ) { f, vintages, all, options ->
        TastingEditUiState(f, vintages, group(all, DescriptorKind.ODORE), group(all, DescriptorKind.SAPORE), options)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TastingEditUiState())

    init {
        viewModelScope.launch {
            val existing = route.tastingId?.let { tastings.get(it) }
            val movement = existing?.let { cellars.movementForTasting(it.id) }
            form.value = if (existing != null) {
                TastingForm(
                    loaded = true,
                    isNew = false,
                    readOnly = !tastings.canEdit(existing),
                    authorName = users.get(existing.authorId)?.displayName,
                    vintageId = existing.vintageId,
                    date = LocalDate.ofEpochDay(existing.date),
                    rating = Rating(existing.ratingHalves),
                    review = existing.review,
                    place = existing.place,
                    selected = existing.descriptorIds.toSet(),
                    takeBottle = movement != null,
                    bottleCellarId = movement?.cellarId,
                    originalBottle = movement?.let { it.vintageId to it.cellarId },
                )
            } else {
                TastingForm(loaded = true, isNew = true, vintageId = route.vintageId)
            }
        }
    }

    private fun group(all: List<DescriptorEntity>, kind: DescriptorKind): List<DescriptorGroup> {
        val byCategory = all.filter { it.kind == kind }.groupBy { it.category }
        return descriptors.categories
            .filter { it.kind == kind }
            .mapNotNull { c -> byCategory[c.key]?.let { DescriptorGroup(c, it) } }
    }

    private fun edit(transform: (TastingForm) -> TastingForm) =
        form.update { if (it.readOnly) it else transform(it) }

    fun setVintage(id: String) = edit { it.copy(vintageId = id) }
    fun setDate(date: LocalDate) = edit { it.copy(date = date) }
    fun setRating(r: Rating) = edit { it.copy(rating = r) }
    fun setReview(v: String) = edit { it.copy(review = v) }
    fun setPlace(v: String) = edit { it.copy(place = v) }
    fun setTakeBottle(take: Boolean) = edit { it.copy(takeBottle = take) }
    fun setBottleCellar(id: String) = edit { it.copy(bottleCellarId = id, takeBottle = true) }
    fun toggle(id: String) = edit { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id) }

    fun addVintage(year: Int?) = viewModelScope.launch {
        val id = wines.addVintage(route.wineId, year)
        setVintage(id)
    }

    fun addCustom(kind: DescriptorKind, label: String) {
        if (label.isBlank() || form.value.readOnly) return
        viewModelScope.launch {
            val d = descriptors.addCustom(kind, label)
            toggle(d.id)
        }
    }

    fun save(onDone: () -> Unit) {
        val f = form.value
        if (f.readOnly || f.saving) return
        val vintageId = f.vintageId ?: run {
            form.update { it.copy(showErrors = true) }
            return
        }
        val options = state.value.cellarOptions
        val bottleCellar = if (f.takeBottle) {
            options.firstOrNull { it.cellar.id == f.bottleCellarId }?.cellar?.id ?: options.firstOrNull()?.cellar?.id
        } else null
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = tastings.save(route.tastingId, TastingDraft(vintageId, f.date, f.rating, f.review, f.place, f.selected))
            try {
                cellars.setTastingBottle(id, vintageId, bottleCellar, f.date)
                onDone()
            } catch (e: NotEnoughBottlesException) {
                // La bevuta è salvata; manca solo la bottiglia (finita nel frattempo, es. dopo un sync).
                form.update { it.copy(saving = false, takeBottle = false) }
                _events.tryEmit(TastingEvent.NoBottles)
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = route.tastingId ?: return
        if (form.value.readOnly) return
        viewModelScope.launch {
            tastings.delete(id)
            onDone()
        }
    }
}
