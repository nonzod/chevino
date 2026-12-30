package app.chevino.ui.scan

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.StoredPhoto
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveScannedWine
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.model.ImageSource
import app.chevino.core.model.LabelReading
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.asSuccess
import app.chevino.core.domain.ScoredWine
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.testing.DirectTransactions
import app.chevino.testing.MainDispatcherRule
import app.chevino.testing.unused
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScanViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val context = ApplicationProvider.getApplicationContext<Context>().also {
        if (!WorkManager.isInitialized()) WorkManager.initialize(it, Configuration.Builder().build())
    }
    private var aiInstalled = true
    private val aiAnswer = CompletableDeferred<RecognitionResult>()
    private val reader = object : WineLabelReader {
        override suspend fun aiAvailable() = aiInstalled
        override suspend fun recognize(photos: List<Uri>, allowAi: Boolean) =
            if (allowAi) aiAnswer.await()
            else RecognitionResult(LabelGuess(producer = "Franco One", name = "Stard", vintage = 2021), listOf(""), RecognitionResult.Source.OCR)
        override suspend fun validate(photos: List<Uri>, proposed: LabelGuess, ocrTexts: List<String>): LabelGuess? = null
    }
    private val wines = object : WineRepository by unused() {
        override suspend fun findSimilar(draft: WineDraft, limit: Int, minScore: Double) = emptyList<ScoredWine>()
        override suspend fun saveWine(id: WineId?, draft: WineDraft) = WineId("w").asSuccess()
        override suspend fun addVintage(wineId: WineId, year: Int?) = VintageId("v").asSuccess()
    }
    private val photos = object : PhotoRepository by unused() {
        override suspend fun store(source: ImageSource) = StoredPhoto(PhotoHash("0".repeat(64)), 1, 1, null).asSuccess()
        override suspend fun attach(wineId: WineId, vintageId: VintageId?, kind: PhotoKind, photo: StoredPhoto, ocrText: String?) = PhotoId("p")
        override suspend fun file(id: PhotoId) = null
    }
    private var queued: LabelReading? = null
    private var started = 0
    private val reviews = object : LabelReviewRepository by unused() {
        override suspend fun enqueue(wineId: WineId, vintageId: VintageId, original: LabelReading) { queued = original }
    }

    private fun viewModel() = ScanViewModel(
        SavedStateHandle(), context, reader, wines, photos, SaveScannedWine(wines, photos, reviews, DirectTransactions),
        TrainingExamples(context), ModelManager(context), { started++ }, main.dispatcher, CoroutineScope(main.dispatcher),
    ).apply { addShot(Uri.parse("content://foto/1")) }

    private val aiReading = RecognitionResult(LabelGuess(producer = "Francone", name = "Starderi", vintage = 2021), listOf(""), RecognitionResult.Source.AI)

    @Test
    fun `la lettura OCR si vede subito, poi l'AI la corregge`() = runTest {
        val vm = viewModel()
        vm.analyze()
        assertEquals(ScanStep.Review, vm.state.value.step)
        assertEquals("Franco One", vm.state.value.draft.producer)
        assertEquals(Validation.Running, vm.state.value.validation)
        aiAnswer.complete(aiReading)
        assertEquals("Francone", vm.state.value.draft.producer)
        assertEquals("Starderi", vm.state.value.draft.name)
        assertEquals(RecognitionResult.Source.AI, vm.state.value.source)
        assertEquals(Validation.Idle, vm.state.value.validation)
    }

    @Test
    fun `l'AI non tocca i campi corretti a mano nel frattempo`() = runTest {
        val vm = viewModel()
        vm.analyze()
        vm.updateDraft { it.copy(producer = "Antichi Poderi") }
        vm.onYearChange("2020")
        aiAnswer.complete(aiReading)
        assertEquals("Antichi Poderi", vm.state.value.draft.producer)
        assertEquals("Starderi", vm.state.value.draft.name)
        assertEquals("2020", vm.state.value.year)
    }

    @Test
    fun `rifare le foto o annullare ferma l'AI`() = runTest {
        val vm = viewModel()
        vm.analyze()
        vm.retake()
        aiAnswer.complete(aiReading)
        assertEquals(ScanUiState(), vm.state.value)
    }

    @Test
    fun `salvando prima che l'AI finisca la lettura continua in background`() = runTest {
        val vm = viewModel()
        vm.analyze()
        vm.updateDraft { it.copy(producer = "Antichi Poderi", color = WineColor.ROSSO) }
        vm.save()
        // In coda va la lettura dell'OCR: così si riconoscono i campi scritti dall'utente.
        assertEquals("Franco One", queued?.wine?.producer)
        assertEquals(2021, queued?.year)
        assertEquals(1, started)
        aiAnswer.complete(aiReading)
        assertEquals("Antichi Poderi", vm.state.value.draft.producer)
    }

    @Test
    fun `se l'AI ha finito il salvataggio non la rilancia`() = runTest {
        val vm = viewModel()
        vm.analyze()
        aiAnswer.complete(aiReading)
        vm.updateDraft { it.copy(color = WineColor.ROSSO) }
        vm.save()
        assertEquals(null, queued)
        assertEquals(0, started)
    }

    @Test
    fun `senza modello resta la lettura OCR`() = runTest {
        aiInstalled = false
        val vm = viewModel()
        vm.analyze()
        assertEquals(Validation.Idle, vm.state.value.validation)
        assertEquals("Franco One", vm.state.value.draft.producer)
    }
}
