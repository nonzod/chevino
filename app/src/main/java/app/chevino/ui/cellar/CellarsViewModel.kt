package app.chevino.ui.cellar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.UserRepository
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.CellarMember
import app.chevino.core.model.RackId
import app.chevino.core.model.User
import app.chevino.core.model.UserId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CellarItem(val cellar: Cellar, val members: List<CellarMember>, val layout: CellarLayout)

data class CellarsUiState(
    val loading: Boolean = true,
    val cellars: List<CellarItem> = emptyList(),
    val friends: List<User> = emptyList(),
)

/** Azioni della schermata cantine: le schede ricevono questo, non il ViewModel. */
interface CellarsActions {
    fun create(name: String, shared: Boolean)
    fun setShared(id: CellarId, shared: Boolean)
    fun rename(id: CellarId, name: String)
    fun delete(id: CellarId)
    fun createRack(cellarId: CellarId, name: String, rows: Int, cols: Int)
    fun updateRack(id: RackId, name: String, rows: Int, cols: Int)
    fun deleteRack(id: RackId)
    fun setMember(cellarId: CellarId, userId: UserId, member: Boolean)
}

@HiltViewModel
class CellarsViewModel @Inject constructor(
    private val repo: CellarRepository,
    users: UserRepository,
) : ViewModel(), CellarsActions {
    val state: StateFlow<CellarsUiState> = combine(
        repo.observeCellars(),
        repo.observeMembers(),
        users.observeFriends(),
        repo.observeLayouts(),
    ) { cellars, members, friends, layouts ->
        val byCellar = members.groupBy { it.cellarId }
        CellarsUiState(
            loading = false,
            cellars = cellars.map { CellarItem(it, byCellar[it.id].orEmpty(), layouts[it.id] ?: CellarLayout.empty(it.id)) },
            friends = friends,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CellarsUiState())

    // Nomi e dimensioni sono già controllati dai dialoghi: un esito negativo (es. un sync ha messo
    // bottiglie fuori dalle nuove dimensioni) lascia tutto com'era e la lista mostra lo stato reale.

    override fun create(name: String, shared: Boolean) = launch { repo.createCellar(name, shared) }
    override fun setShared(id: CellarId, shared: Boolean) = launch { repo.setShared(id, shared) }
    override fun rename(id: CellarId, name: String) = launch { repo.rename(id, name) }
    override fun delete(id: CellarId) = launch { repo.delete(id) }
    override fun createRack(cellarId: CellarId, name: String, rows: Int, cols: Int) = launch { repo.createRack(cellarId, name, rows, cols) }
    override fun updateRack(id: RackId, name: String, rows: Int, cols: Int) = launch { repo.updateRack(id, name, rows, cols) }
    override fun deleteRack(id: RackId) = launch { repo.deleteRack(id) }
    override fun setMember(cellarId: CellarId, userId: UserId, member: Boolean) = launch { repo.setMember(cellarId, userId, member) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
