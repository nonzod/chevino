package app.chevino.ui

import android.net.Uri
import app.cash.turbine.test
import app.chevino.core.domain.BackupRepository
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.StatsRepository
import app.chevino.core.model.BackupError
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Outcome
import app.chevino.core.model.RackId
import app.chevino.core.model.Slot
import app.chevino.core.model.Stats
import app.chevino.core.model.StockItem
import app.chevino.core.model.UserId
import app.chevino.core.model.VintageId
import app.chevino.core.model.asFailure
import app.chevino.testing.MainDispatcherRule
import app.chevino.testing.unused
import app.chevino.ui.backup.BackupUiState
import app.chevino.ui.backup.BackupViewModel
import app.chevino.ui.cellar.CellarViewModel
import app.chevino.ui.stats.StatsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class ScreenViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    private fun stats(tastings: Int) = Stats(
        wines = 1, tastings = tastings, average = null, ratingDistribution = List(9) { 0 }, perMonth = emptyList(),
        topWines = emptyList(), topOdors = emptyList(), topFlavors = emptyList(), byColor = emptyMap(), authors = emptyList(),
        bottles = 0, bottlesByColor = emptyMap(), bottlesByRegion = emptyList(),
    )

    @Test
    fun `statistiche - un calcolo lento del filtro precedente non sovrascrive quello nuovo`() = runTest {
        val slowAll = CompletableDeferred<Stats>()
        val repo = object : StatsRepository {
            override suspend fun compute(onlyMine: Boolean, today: LocalDate): Stats =
                if (onlyMine) stats(tastings = 2) else slowAll.await()
        }
        val vm = StatsViewModel(repo)
        vm.state.test {
            assertNull(awaitItem().stats) // "tutti" in calcolo
            vm.setOnlyMine(true)
            assertEquals(2, expectMostRecentItem().stats?.tastings)
            slowAll.complete(stats(tastings = 9)) // arriva tardi: va ignorato
            expectNoEvents()
            assertEquals(true, vm.state.value.onlyMine)
        }
    }

    @Test
    fun `backup - l'errore tipizzato arriva alla UI`() = runTest {
        val repo = object : BackupRepository by unused() {
            override suspend fun restore(source: String) = BackupError.NewerVersion.asFailure()
        }
        val vm = BackupViewModel(repo)
        vm.state.test {
            assertEquals(BackupUiState.Idle, awaitItem())
            vm.restore(Uri.parse("content://backup.zip"))
            assertEquals(BackupUiState.Error(BackupError.NewerVersion), expectMostRecentItem())
        }
    }

    @Test
    fun `cantina - selezione sparita torna a tutte e casella occupata diventa evento`() = runTest {
        val casa = CellarId("casa")
        val altra = CellarId("altra")
        val cellars = MutableStateFlow(listOf(Cellar(casa, "Casa", false, UserId("me")), Cellar(altra, "Altra", true, UserId("me"))))
        val repo = object : CellarRepository by unused() {
            override fun observeCellars(): Flow<List<Cellar>> = cellars
            override fun observeStock(): Flow<List<StockItem>> = flowOf(emptyList())
            override fun observeLayouts(): Flow<Map<CellarId, CellarLayout>> = flowOf(emptyMap())
            override suspend fun moveBottle(cellarId: CellarId, vintageId: VintageId, from: Slot, to: Slot?): Outcome<CellarError, Unit> =
                CellarError.SlotTaken.asFailure()
        }
        val vm = CellarViewModel(repo)
        vm.state.test {
            skipItems(1)
            vm.select(altra)
            assertEquals(altra, expectMostRecentItem().selectedCellarId)
            cellars.value = cellars.value.filter { it.id != altra }
            val s = expectMostRecentItem()
            assertNull(s.selectedCellarId)
            assertEquals(casa, s.layout?.cellarId) // una sola cantina rimasta: si mostra la sua disposizione
            cancelAndIgnoreRemainingEvents()
        }
        vm.slotTaken.test {
            val rack = RackId("r")
            vm.moveBottle(casa, VintageId("v"), Slot(rack, 0, 0), Slot(rack, 0, 1))
            assertEquals(Unit, awaitItem())
        }
    }
}
