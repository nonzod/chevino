package app.chevino.ui.tasting

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.UserDao
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.repo.DescriptorCategory
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.data.repo.TastingDraft
import app.chevino.core.data.repo.TastingRepository
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.Rating
import app.chevino.navigation.TastingEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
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
    val saving: Boolean = false,
    val showErrors: Boolean = false,
)

data class TastingEditUiState(
    val form: TastingForm = TastingForm(),
    val vintages: List<VintageEntity> = emptyList(),
    val smells: List<DescriptorGroup> = emptyList(),
    val tastes: List<DescriptorGroup> = emptyList(),
)

@HiltViewModel
class TastingEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wines: WineRepository,
    private val tastings: TastingRepository,
    private val descriptors: DescriptorRepository,
    private val users: UserDao,
) : ViewModel() {
    private val route = savedState.toRoute<TastingEditRoute>()
    private val form = MutableStateFlow(TastingForm(isNew = route.tastingId == null))

    val state: StateFlow<TastingEditUiState> = combine(
        form,
        wines.observeVintages(route.wineId),
        descriptors.observeAll(),
    ) { f, vintages, all ->
        TastingEditUiState(f, vintages, group(all, DescriptorKind.ODORE), group(all, DescriptorKind.SAPORE))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TastingEditUiState())

    init {
        viewModelScope.launch {
            val existing = route.tastingId?.let { tastings.get(it) }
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
        form.update { it.copy(saving = true) }
        viewModelScope.launch {
            tastings.save(route.tastingId, TastingDraft(vintageId, f.date, f.rating, f.review, f.place, f.selected))
            onDone()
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
