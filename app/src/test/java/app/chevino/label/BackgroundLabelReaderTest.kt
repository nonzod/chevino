package app.chevino.label

import android.net.Uri
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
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
import app.chevino.core.model.WineId
import app.chevino.core.recognition.LabelGuess
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.testing.unused
import app.chevino.ui.scan.DraftField
import app.chevino.ui.scan.applyTo
import app.chevino.ui.scan.changes
import app.chevino.ui.scan.toReading
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class BackgroundLabelReaderTest {
    private val id = WineId("w")
    private val vintage = VintageId("v")
    private val ocr = LabelReading(WineDraft(producer = "Franco One", name = "Stard", color = WineColor.ROSSO), 2021)
    private var queue = listOf(LabelReview(id, vintage, ocr, attempts = 1))
    private var completed: LabelReading? = null
    private val deleted = mutableListOf<WineId>()
    private var draft: WineDraft? = ocr.wine
    private var guess = LabelGuess(producer = "Francone", name = "Starderi", color = WineColor.ROSSO, vintage = 2021)
    private var source = RecognitionResult.Source.AI
    private var readPhotos = emptyList<Uri>()

    private val reviews = object : LabelReviewRepository by unused() {
        override suspend fun claimNext() = queue.firstOrNull()?.also { queue = queue.drop(1) }
        override suspend fun complete(wineId: WineId, proposed: LabelReading) { completed = proposed }
        override suspend fun delete(wineId: WineId) { deleted += wineId }
    }
    private val wines = object : WineRepository by unused() {
        override suspend fun getWine(id: WineId) = draft?.let { wine(id, it) }
        override fun observeVintages(wineId: WineId) = flowOf(listOf(Vintage(vintage, wineId, 2021)))
    }
    private val photos = object : PhotoRepository by unused() {
        override fun observeForWine(wineId: WineId) = flowOf(listOf(photo("retro", PhotoKind.RETRO), photo("fronte", PhotoKind.ETICHETTA)))
        override suspend fun file(id: PhotoId) = File("/foto/${id.value}.jpg")
    }
    private val reader = object : WineLabelReader {
        override suspend fun aiAvailable() = true
        override suspend fun recognize(photos: List<Uri>, allowAi: Boolean): RecognitionResult {
            readPhotos = photos
            return RecognitionResult(guess, listOf(""), source)
        }
        override suspend fun validate(photos: List<Uri>, proposed: LabelGuess, ocrTexts: List<String>): LabelGuess? = null
    }
    private val background = BackgroundLabelReader(reviews, wines, photos, reader)

    private fun photo(name: String, kind: PhotoKind) = Photo(PhotoId(name), id, vintage, kind, PhotoHash("0".repeat(64)), 1, 1)

    @Test
    fun `lascia le correzioni da confermare senza toccare il vino`() = runTest {
        assertEquals(2, background.readNext()?.corrections)
        assertEquals("Francone", completed?.wine?.producer)
        assertEquals(emptyList<WineId>(), deleted)
        assertEquals(listOf("fronte.jpg", "retro.jpg"), readPhotos.map { it.lastPathSegment })
        assertNull(background.readNext())
    }

    @Test
    fun `un campo corretto a mano non si propone`() = runTest {
        draft = ocr.wine.copy(producer = "Antichi Poderi")
        assertEquals(1, background.readNext()?.corrections)
    }

    @Test
    fun `niente da correggere`() = runTest {
        guess = guess.copy(producer = "Franco One", name = "Stard")
        assertEquals(0, background.readNext()?.corrections)
        assertEquals(listOf(id), deleted)
        assertNull(completed)
    }

    @Test
    fun `lettura non riuscita`() = runTest {
        source = RecognitionResult.Source.OCR
        val r = background.readNext()
        assertEquals(id, r?.wine?.id)
        assertNull(r?.corrections)
        assertEquals(listOf(id), deleted)
    }

    @Test
    fun `dopo troppi tentativi si rinuncia senza rileggere`() = runTest {
        queue = listOf(LabelReview(id, vintage, ocr, attempts = 4))
        assertNull(background.readNext()?.corrections)
        assertEquals(emptyList<Uri>(), readPhotos)
        assertEquals(listOf(id), deleted)
    }

    @Test
    fun `un vino eliminato nel frattempo si salta`() = runTest {
        draft = null
        assertNull(background.readNext())
        assertEquals(listOf(id), deleted)
    }

    @Test
    fun `si applicano solo le correzioni accettate, anno compreso`() {
        val review = LabelReview(id, vintage, ocr, guess.copy(vintage = 2022).toReading())
        val changes = review.changes(ocr, hasVintage = true)
        assertEquals(listOf(DraftField.PRODUCER, DraftField.NAME, DraftField.YEAR), changes.map { it.field })
        val result = changes.map { it.copy(accepted = it.field != DraftField.NAME) }.applyTo(ocr)
        assertEquals("Francone", result.wine.producer)
        assertEquals("Stard", result.wine.name)
        assertEquals(2022, result.year)
        assertEquals(2, review.changes(ocr, hasVintage = false).size)
    }

    private fun wine(id: WineId, d: WineDraft) =
        Wine(id, d.producer, d.name, d.denomination, d.region, d.country, d.color, d.style, d.grapes, d.notes, UserId("me"))
}
