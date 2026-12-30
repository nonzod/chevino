package app.chevino.ui.scan

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.domain.usecase.SaveScannedWine
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.model.WineDraft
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
    }
    private val photos: PhotoRepository = unused()

    private fun viewModel() = ScanViewModel(
        SavedStateHandle(), context, reader, wines, photos, SaveScannedWine(wines, photos, DirectTransactions),
        TrainingExamples(context), ModelManager(context), main.dispatcher, CoroutineScope(main.dispatcher),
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
    fun `senza modello resta la lettura OCR`() = runTest {
        aiInstalled = false
        val vm = viewModel()
        vm.analyze()
        assertEquals(Validation.Idle, vm.state.value.validation)
        assertEquals("Franco One", vm.state.value.draft.producer)
    }
}
