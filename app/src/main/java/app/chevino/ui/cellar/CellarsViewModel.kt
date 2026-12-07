package app.chevino.ui.cellar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.MemberWithName
import app.chevino.core.data.db.UserDao
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.repo.CellarLayout
import app.chevino.core.data.repo.CellarRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CellarItem(val cellar: CellarEntity, val members: List<MemberWithName>, val layout: CellarLayout)

data class CellarsUiState(
    val loading: Boolean = true,
    val cellars: List<CellarItem> = emptyList(),
    val friends: List<UserEntity> = emptyList(),
)

@HiltViewModel
class CellarsViewModel @Inject constructor(
    private val repo: CellarRepository,
    users: UserDao,
) : ViewModel() {
    val state: StateFlow<CellarsUiState> = combine(
        repo.observeCellars(),
        repo.observeAllMembers(),
        users.observeFriends(),
        repo.observeLayouts(),
    ) { cellars, members, friends, layouts ->
        val byCellar = members.groupBy { it.cellarId }
        CellarsUiState(
            false,
            cellars.map { CellarItem(it, byCellar[it.id].orEmpty(), layouts[it.id] ?: CellarLayout(it.id, emptyList(), emptyList())) },
            friends,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CellarsUiState())

    fun createShared(name: String) = viewModelScope.launch { repo.createCellar(name, shared = true) }
    fun rename(id: String, name: String) = viewModelScope.launch { repo.rename(id, name) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    fun createRack(cellarId: String, name: String, rows: Int, cols: Int) =
        viewModelScope.launch { runCatching { repo.createRack(cellarId, name, rows, cols) } }

    /** Se nel frattempo un sync ha messo bottiglie fuori dalle nuove dimensioni, non cambia nulla. */
    fun updateRack(id: String, name: String, rows: Int, cols: Int) =
        viewModelScope.launch { runCatching { repo.updateRack(id, name, rows, cols) } }

    fun deleteRack(id: String) = viewModelScope.launch { repo.deleteRack(id) }

    fun setMember(cellarId: String, userId: String, member: Boolean) =
        viewModelScope.launch { repo.setMember(cellarId, userId, member) }
}
