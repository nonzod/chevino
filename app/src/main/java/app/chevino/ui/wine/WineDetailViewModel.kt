package app.chevino.ui.wine

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.IdentityRepository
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
import app.chevino.core.model.WineId
import app.chevino.core.model.onFailure
import app.chevino.navigation.WineDetailRoute
import app.chevino.ui.common.EventQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
)

sealed interface WineDetailEvent {
    data object PhotoError : WineDetailEvent
    data object SlotTaken : WineDetailEvent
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

    val state: StateFlow<WineDetailUiState> = combine(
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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WineDetailUiState())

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
