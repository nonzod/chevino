package app.chevino.ui

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveWine
import app.chevino.core.model.Outcome
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.UserId
import app.chevino.core.model.Vintage
import app.chevino.core.model.VintageId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.testing.DirectTransactions
import app.chevino.testing.MainDispatcherRule
import app.chevino.testing.unused
import app.chevino.ui.wine.Reread
import app.chevino.ui.wine.WineEditViewModel
import app.chevino.ui.wine.WineSaved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WineEditViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val wineId = WineId("w1")
    private val v16 = VintageId("v16")
    private val v19 = VintageId("v19")
    private val years = mutableMapOf<VintageId, Int?>(v16 to 2016, v19 to 2019)
    private var savedDraft: WineDraft? = null

    private val wines = object : WineRepository by unused() {
        override suspend fun getWine(id: WineId) = Wine(id, "Gaja", "Barbaresco", color = WineColor.ROSSO, style = WineStyle.FERMO, createdBy = UserId("me"))
        override fun observeVintages(wineId: WineId): Flow<List<Vintage>> = flowOf(years.map { (id, y) -> Vintage(id, wineId, y) })
        override suspend fun saveWine(id: WineId?, draft: WineDraft) = run { savedDraft = draft; wineId.asSuccess() }
        override suspend fun setVintageYear(id: VintageId, year: Int?): Outcome<WineError, Unit> {
            if (years.any { (other, y) -> other != id && y == year }) return WineError.VintageExists(year).asFailure()
            years[id] = year
            return Outcome.success()
        }
    }

    private val photoFile = File.createTempFile("etichetta", ".jpg")
    private val photos = object : PhotoRepository by unused() {
        override fun observeForWine(wineId: WineId): Flow<List<Photo>> = flowOf(
            listOf(Photo(PhotoId("p1"), wineId, v16, PhotoKind.ETICHETTA, PhotoHash("h"), 10, 10)),
        )
        override suspend fun file(id: PhotoId) = photoFile
    }

    private var aiInstalled = true
    private var read: List<Uri> = emptyList()
    private val reader = object : WineLabelReader {
        override suspend fun aiAvailable() = aiInstalled
        override suspend fun recognize(photos: List<Uri>, allowAi: Boolean, forceAi: Boolean): RecognitionResult {
            read = photos
            return RecognitionResult(
                LabelGuess(producer = "Gaja", name = "Sorì Tildìn", region = "Piemonte", vintage = 2017),
                ocrTexts = listOf(""),
                source = if (forceAi) RecognitionResult.Source.AI else RecognitionResult.Source.OCR,
            )
        }
        override suspend fun validate(photos: List<Uri>, proposed: LabelGuess, ocrTexts: List<String>): LabelGuess? = null
    }

    private fun viewModel() = WineEditViewModel(
        SavedStateHandle(mapOf("wineId" to wineId.value)), wines, photos, reader, SaveWine(wines, DirectTransactions),
    )

    @Test
    fun `l'anno di un'annata esistente si può cambiare`() = runTest {
        val vm = viewModel()
        assertEquals(listOf("2016", "2019"), vm.state.value.vintages.map { it.text })
        vm.onVintageYearChange(v16, "2017")
        vm.savedEvents.test {
            vm.save()
            assertEquals(WineSaved(wineId, isNew = false), awaitItem())
        }
        assertEquals(2017, years[v16])
        assertEquals(2019, years[v19])
    }

    @Test
    fun `anno ripetuto nel modulo - non si salva`() = runTest {
        val vm = viewModel()
        vm.onVintageYearChange(v16, "2019")
        vm.save()
        assertEquals(setOf<Int?>(2019), vm.state.value.repeatedYears)
        assertTrue(vm.state.value.showErrors)
        assertNull(savedDraft)
        assertEquals(2016, years[v16])
    }

    @Test
    fun `rilettura con l'AI - compila i campi e l'anno, e si può annullare`() = runTest {
        val vm = viewModel()
        assertEquals(Reread.Ready(aiAvailable = true), vm.state.value.reread)
        vm.reread()
        val s = vm.state.value
        val done = s.reread as Reread.Done
        assertTrue(done.ai)
        assertEquals(listOf(Uri.fromFile(photoFile)), read)
        assertEquals("Sorì Tildìn", s.draft.name)
        assertEquals("Piemonte", s.draft.region)
        assertEquals(WineColor.ROSSO, s.draft.color) // non letto: resta com'era
        // L'anno va all'annata della foto letta.
        assertEquals("2017", s.vintages.first { it.id == v16 }.text)
        assertEquals(3, done.changedFields) // nome, regione, anno
        vm.undoReread()
        assertEquals("Barbaresco", vm.state.value.draft.name)
        assertEquals("2016", vm.state.value.vintages.first { it.id == v16 }.text)
        assertNull(savedDraft) // la rilettura da sola non salva nulla
    }

    @Test
    fun `senza modello AI si rilegge col solo testo`() = runTest {
        aiInstalled = false
        val vm = viewModel()
        assertEquals(Reread.Ready(aiAvailable = false), vm.state.value.reread)
        vm.reread()
        val s = vm.state.value
        assertEquals(false, (s.reread as Reread.Done).ai)
        // Lettura col solo testo: i campi già compilati restano, quelli vuoti si riempiono.
        assertEquals("Barbaresco", s.draft.name)
        assertEquals("Piemonte", s.draft.region)
    }
}
