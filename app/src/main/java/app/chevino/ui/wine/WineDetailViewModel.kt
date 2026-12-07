package app.chevino.ui.wine

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingWithContext
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.repo.CellarLayout
import app.chevino.core.data.repo.CellarRepository
import app.chevino.core.data.repo.Slot
import app.chevino.core.data.repo.SlotTakenException
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.data.repo.TastingRepository
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import app.chevino.navigation.WineDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VintageUi(
    val vintage: VintageEntity,
    val photos: List<PhotoEntity>,
    val tastings: List<TastingWithContext>,
    val avgHalves: Double?,
    /** Bottiglie per cantina (solo quelle con giacenza positiva). */
    val bottles: Map<String, Int> = emptyMap(),
) {
    val totalBottles: Int get() = bottles.values.sum()
}

data class WineDetailUiState(
    val loading: Boolean = true,
    val wine: WineEntity? = null,
    val vintages: List<VintageUi> = emptyList(),
    /** Foto legate al vino ma non a un'annata. */
    val winePhotos: List<PhotoEntity> = emptyList(),
    val avgHalves: Double? = null,
    val tastingCount: Int = 0,
    val descriptors: Map<String, DescriptorEntity> = emptyMap(),
    val selfId: String = "",
    val cellars: List<CellarEntity> = emptyList(),
    /** Disposizione nei portabottiglie, per cantina. */
    val layouts: Map<String, CellarLayout> = emptyMap(),
)

sealed interface WineDetailEvent {
    data object PhotoError : WineDetailEvent
    data object SlotTaken : WineDetailEvent
}

@HiltViewModel
class WineDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wines: WineRepository,
    tastings: TastingRepository,
    descriptors: DescriptorRepository,
    private val cellarRepo: CellarRepository,
    clock: ChangeClock,
) : ViewModel() {
    val wineId = savedState.toRoute<WineDetailRoute>().wineId

    private val _events = MutableSharedFlow<WineDetailEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<WineDetailEvent> = _events

    private val baseFlow = combine(
        wines.observeWine(wineId),
        wines.observeVintages(wineId),
        wines.observePhotos(wineId),
        tastings.observeForWine(wineId),
        descriptors.observeAll(),
    ) { wine, vintages, photos, tastingList, descriptorList ->
        val byVintage = tastingList.groupBy { it.tasting.vintageId }
        val photosByVintage = photos.groupBy { it.vintageId }
        WineDetailUiState(
            loading = false,
            wine = wine?.takeUnless { it.deleted },
            vintages = vintages.map { v ->
                val ts = byVintage[v.id].orEmpty()
                VintageUi(v, photosByVintage[v.id].orEmpty(), ts, ts.map { it.tasting.ratingHalves }.averageOrNull())
            },
            winePhotos = photosByVintage[null].orEmpty(),
            avgHalves = tastingList.map { it.tasting.ratingHalves }.averageOrNull(),
            tastingCount = tastingList.size,
            descriptors = descriptorList.associateBy { it.id },
        )
    }

    val state: StateFlow<WineDetailUiState> = combine(
        baseFlow,
        cellarRepo.observeStockForWine(wineId),
        cellarRepo.observeCellars(),
        cellarRepo.observeLayouts(),
        flow { emit(clock.selfId()) },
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

    /**
     * Carica [quantity] bottiglie: una in ciascuna casella di [slots], le altre senza posizione.
     * [unitPriceCents] è il prezzo di ciascuna, se indicato.
     */
    fun addBottles(cellarId: String, vintageId: String, quantity: Int, unitPriceCents: Long?, slots: List<Slot> = emptyList()) =
        viewModelScope.launch {
            runCatching {
                cellarRepo.addBottles(cellarId, vintageId, slots, quantity - slots.size, MovementReason.ACQUISTO, unitPriceCents)
            }.onFailure { if (it is SlotTakenException) _events.tryEmit(WineDetailEvent.SlotTaken) }
        }

    /** Toglie una bottiglia; se era in un portabottiglie la casella si libera da sola. */
    fun removeBottle(cellarId: String, vintageId: String) = viewModelScope.launch {
        runCatching { cellarRepo.removeOne(cellarId, vintageId, MovementReason.ALTRO) }
    }

    fun addVintage(year: Int?) = viewModelScope.launch { wines.addVintage(wineId, year) }

    fun deleteVintage(id: String) = viewModelScope.launch { wines.deleteVintage(id) }

    fun addPhoto(vintageId: String?, uri: Uri, kind: PhotoKind = PhotoKind.BOTTIGLIA) = viewModelScope.launch {
        runCatching { wines.addPhoto(wineId, vintageId, kind, uri) }
            .onFailure { _events.tryEmit(WineDetailEvent.PhotoError) }
    }

    fun deletePhoto(id: String) = viewModelScope.launch { wines.deletePhoto(id) }

    /** La schermata si chiude da sola quando il vino risulta eliminato nello stato. */
    fun deleteWine() = viewModelScope.launch { wines.deleteWine(wineId) }

    private fun List<Int>.averageOrNull(): Double? = if (isEmpty()) null else average()
}
