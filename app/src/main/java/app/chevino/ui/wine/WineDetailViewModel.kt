package app.chevino.ui.wine

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.TastingRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.AddPhoto
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorId
import app.chevino.core.model.ImageSource
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.MovementReason
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.Price
import app.chevino.core.model.RatingAverage
import app.chevino.core.model.Slot
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.UserId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.onFailure
import app.chevino.navigation.WineDetailRoute
import app.chevino.label.ConfirmLabelReview
import app.chevino.ui.common.EventQueue
import app.chevino.ui.scan.DraftField
import app.chevino.ui.scan.FieldChange
import app.chevino.ui.scan.changes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VintageUi(
    val vintage: Vintage,
    val photos: List<Photo>,
    val tastings: List<TastingEntry>,
    val average: RatingAverage?,
    /** Bottiglie per cantina (solo quelle con giacenza positiva). */
    val bottles: Map<CellarId, Int> = emptyMap(),
) {
    val totalBottles: Int = bottles.values.sum()
}

/** Lettura in background dell'etichetta di questo vino. */
sealed interface LabelReviewUi {
    data object Reading : LabelReviewUi

    /** [current]: i valori del vino su cui sono calcolate le correzioni. */
    data class ToConfirm(val review: LabelReview, val current: LabelReading, val changes: List<FieldChange>) : LabelReviewUi
}

data class WineDetailUiState(
    val loading: Boolean = true,
    val wine: Wine? = null,
    val vintages: List<VintageUi> = emptyList(),
    /** Foto legate al vino ma non a un'annata. */
    val winePhotos: List<Photo> = emptyList(),
    val average: RatingAverage? = null,
    val tastingCount: Int = 0,
    val descriptors: Map<DescriptorId, Descriptor> = emptyMap(),
    val selfId: UserId? = null,
    val cellars: List<Cellar> = emptyList(),
    /** Disposizione nei portabottiglie, per cantina. */
    val layouts: Map<CellarId, CellarLayout> = emptyMap(),
    val labelReview: LabelReviewUi? = null,
)

sealed interface WineDetailEvent {
    data object PhotoError : WineDetailEvent
    data object SlotTaken : WineDetailEvent
    data object VintageExists : WineDetailEvent
}

@HiltViewModel
class WineDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wines: WineRepository,
    private val photos: PhotoRepository,
    private val addPhotoUseCase: AddPhoto,
    tastings: TastingRepository,
    descriptors: DescriptorRepository,
    private val cellarRepo: CellarRepository,
    identity: IdentityRepository,
    reviews: LabelReviewRepository,
    private val confirmReview: ConfirmLabelReview,
) : ViewModel() {
    val wineId = WineId(savedState.toRoute<WineDetailRoute>().wineId)

    private val eventQueue = EventQueue<WineDetailEvent>()
    val events: Flow<WineDetailEvent> = eventQueue.events

    private val baseFlow = combine(
        wines.observeWine(wineId),
        wines.observeVintages(wineId),
        photos.observeForWine(wineId),
        tastings.observeForWine(wineId),
        descriptors.observeAll(),
    ) { wine, vintages, photoList, tastingList, descriptorList ->
        val byVintage = tastingList.groupBy { it.tasting.vintageId }
        val photosByVintage = photoList.groupBy { it.vintageId }
        WineDetailUiState(
            loading = false,
            wine = wine,
            vintages = vintages.map { v ->
                val ts = byVintage[v.id].orEmpty()
                VintageUi(v, photosByVintage[v.id].orEmpty(), ts, RatingAverage.of(ts.map { it.tasting.rating }))
            },
            winePhotos = photosByVintage[null].orEmpty(),
            average = RatingAverage.of(tastingList.map { it.tasting.rating }),
            tastingCount = tastingList.size,
            descriptors = descriptorList.associateBy { it.id },
        )
    }

    /** Correzioni a cui l'utente ha tolto la spunta. */
    private val rejected = MutableStateFlow(emptySet<DraftField>())

    private val fullFlow = combine(
        baseFlow,
        cellarRepo.observeStockForWine(wineId),
        cellarRepo.observeCellars(),
        cellarRepo.observeLayouts(),
        identity.identity.map { it?.userId?.let(::UserId) },
    ) { s, stock, cellars, layouts, self ->
        val byVintage = stock.filter { it.quantity > 0 }.groupBy { it.vintageId }
            .mapValues { (_, rows) -> rows.associate { it.cellarId to it.quantity } }
        s.copy(
            selfId = self,
            cellars = cellars,
            layouts = layouts,
            vintages = s.vintages.map { it.copy(bottles = byVintage[it.vintage.id].orEmpty()) },
        )
    }

    val state: StateFlow<WineDetailUiState> = combine(fullFlow, reviews.observe(wineId), rejected) { s, review, off ->
        s.copy(labelReview = review?.let { labelReview(s, it, off) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WineDetailUiState())

    private fun labelReview(s: WineDetailUiState, review: LabelReview, off: Set<DraftField>): LabelReviewUi? {
        val wine = s.wine ?: return null
        if (review.proposed == null) return LabelReviewUi.Reading
        val vintage = s.vintages.firstOrNull { it.vintage.id == review.vintageId }?.vintage
        val current = LabelReading(WineDraft.of(wine), vintage?.year)
        val changes = review.changes(current, hasVintage = vintage != null).map { it.copy(accepted = it.field !in off) }
        return if (changes.isEmpty()) null else LabelReviewUi.ToConfirm(review, current, changes)
    }

    fun toggleCorrection(field: DraftField) = rejected.update { if (field in it) it - field else it + field }

    fun applyCorrections() = viewModelScope.launch {
        val r = state.value.labelReview as? LabelReviewUi.ToConfirm ?: return@launch
        confirmReview.apply(r.review, r.current, r.changes)
            .onFailure { if (it is WineError.VintageExists) eventQueue.send(WineDetailEvent.VintageExists) }
    }

    fun ignoreCorrections() = viewModelScope.launch { confirmReview.dismiss(wineId) }

    /** Carica [quantity] bottiglie: una in ciascuna casella di [slots], le altre senza posizione. */
    fun addBottles(cellarId: CellarId, vintageId: VintageId, quantity: Int, price: Price?, slots: List<Slot> = emptyList()) =
        viewModelScope.launch {
            cellarRepo.addBottles(cellarId, vintageId, slots, quantity - slots.size, MovementReason.ACQUISTO, price)
                .onFailure { if (it == CellarError.SlotTaken) eventQueue.send(WineDetailEvent.SlotTaken) }
        }

    /** Toglie una bottiglia; se era in un portabottiglie la casella si libera da sola. */
    fun removeBottle(cellarId: CellarId, vintageId: VintageId) = viewModelScope.launch {
        cellarRepo.removeOne(cellarId, vintageId, MovementReason.ALTRO)
    }

    fun addVintage(year: Int?) = viewModelScope.launch { wines.addVintage(wineId, year) }

    fun deleteVintage(id: VintageId) = viewModelScope.launch { wines.deleteVintage(id) }

    fun addPhoto(vintageId: VintageId?, uri: Uri, kind: PhotoKind = PhotoKind.BOTTIGLIA) = viewModelScope.launch {
        addPhotoUseCase(wineId, vintageId, kind, ImageSource(uri.toString()))
            .onFailure { eventQueue.send(WineDetailEvent.PhotoError) }
    }

    fun deletePhoto(id: PhotoId) = viewModelScope.launch { photos.delete(id) }

    /** La schermata si chiude da sola quando il vino risulta eliminato nello stato. */
    fun deleteWine() = viewModelScope.launch { wines.deleteWine(wineId) }
}
