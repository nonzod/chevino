package app.chevino.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.TastingRepository
import app.chevino.core.domain.UserRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.DeleteTasting
import app.chevino.core.domain.usecase.SaveTasting
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorCategory
import app.chevino.core.model.Outcome
import app.chevino.core.model.Tasting
import app.chevino.core.model.TastingBottle
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingError
import app.chevino.core.model.TastingId
import app.chevino.core.model.UserId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.VintageStock
import app.chevino.core.model.WineId
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import app.chevino.testing.DirectTransactions
import app.chevino.testing.MainDispatcherRule
import app.chevino.testing.unused
import app.chevino.ui.tasting.TastingEditViewModel
import app.chevino.ui.tasting.TastingEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TastingEditViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val wineId = WineId("w1")
    private val v1 = VintageId("v1")
    private val casa = CellarId("casa")

    private val saved = mutableMapOf<TastingId, TastingDraft>()
    private var bottles = 0
    private var ids = 0

    private val tastings = object : TastingRepository by unused() {
        override fun newId() = TastingId("t${++ids}")
        override suspend fun get(id: TastingId): Tasting? = null
        override suspend fun save(id: TastingId?, draft: TastingDraft, newId: TastingId?): Outcome<TastingError, TastingId> {
            val tid = id ?: newId ?: newId()
            saved[tid] = draft
            return tid.asSuccess()
        }
    }

    private val cellars = object : CellarRepository by unused() {
        override fun observeStockForWine(wineId: WineId): Flow<List<VintageStock>> = stock
        override fun observeCellars(): Flow<List<Cellar>> = flowOf(listOf(Cellar(casa, "Casa", false, UserId("me"))))
        override suspend fun tastingBottle(tastingId: TastingId): TastingBottle? = null
        override suspend fun setTastingBottle(tastingId: TastingId, vintageId: VintageId, cellarId: CellarId?, date: LocalDate) =
            if (cellarId == null) Outcome.success()
            else if (bottles > 0) { bottles--; Outcome.success() }
            else CellarError.NotEnoughBottles.asFailure()
    }
    private val stock = MutableStateFlow(listOf(VintageStock(v1, casa, 1)))

    private val wines = object : WineRepository by unused() {
        override fun observeVintages(wineId: WineId) = flowOf(listOf(Vintage(v1, wineId, 2016)))
    }
    private val descriptors = object : DescriptorRepository by unused() {
        override fun observeAll(): Flow<List<Descriptor>> = flowOf(emptyList())
        override suspend fun categories(): List<DescriptorCategory> = emptyList()
    }

    /** Il salvataggio passa davvero dal caso d'uso: con questi finti, un errore annulla solo lo stato del ViewModel. */
    private fun viewModel(handle: SavedStateHandle) = TastingEditViewModel(
        handle, wines, tastings, descriptors, unused<UserRepository>(), cellars,
        SaveTasting(tastings, cellars, DirectTransactions), DeleteTasting(tastings, cellars, DirectTransactions),
    )

    private fun newTastingRoute() = SavedStateHandle(mapOf("wineId" to wineId.value, "vintageId" to v1.value))

    @Test
    fun `bottiglie finite - evento, nessun salvataggio con bottiglia, e il nuovo tentativo usa lo stesso id`() = runTest {
        // L'annata risulta disponibile nella lista, ma nel frattempo le bottiglie sono finite.
        bottles = 0
        val vm = viewModel(newTastingRoute())
        vm.state.test {
            skipItems(1)
            vm.setTakeBottle(true)
            vm.events.test {
                vm.save()
                assertEquals(TastingEvent.NoBottles, awaitItem())
                assertFalse("la bottiglia non è più richiesta", vm.state.value.form.takeBottle)
                vm.save()
                assertEquals(TastingEvent.Done, awaitItem())
            }
            cancelAndIgnoreRemainingEvents()
        }
        // Prima e seconda prova hanno usato lo stesso id: una sola bevuta.
        assertEquals(setOf(TastingId("t1")), saved.keys)
    }

    @Test
    fun `l'id della bevuta nuova sopravvive alla ricreazione del ViewModel`() = runTest {
        val handle = newTastingRoute()
        bottles = 1
        val first = viewModel(handle)
        first.state.test {
            skipItems(1)
            first.save()
            cancelAndIgnoreRemainingEvents()
        }
        // Stesso SavedStateHandle (es. processo ricreato): stesso id.
        val second = viewModel(handle)
        second.state.test {
            skipItems(1)
            second.save()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, saved.size)
    }

    @Test
    fun `senza annata non si salva e si mostrano gli errori`() = runTest {
        val vm = viewModel(SavedStateHandle(mapOf("wineId" to wineId.value)))
        vm.state.test {
            skipItems(1)
            vm.save()
            assertEquals(true, expectMostRecentItem().form.showErrors)
        }
        assertEquals(0, saved.size)
    }
}
