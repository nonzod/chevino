package app.chevino.core.data.repo

import app.chevino.core.data.testing.TestPhone
import app.chevino.core.data.testing.ok
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.StoredPhoto
import app.chevino.core.domain.usecase.SaveScannedWine
import app.chevino.core.domain.usecase.ScanShot
import app.chevino.core.model.ImageSource
import app.chevino.core.model.LabelReading
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.WineStyle
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LabelReviewTest {
    private val phone = TestPhone("anna")
    private val reviews = LabelReviewRepositoryImpl(phone.db.labelReviewDao())
    private var photoReadable = true
    private val photos = object : PhotoRepository {
        override fun observeForWine(wineId: WineId) = flowOf(emptyList<app.chevino.core.model.Photo>())
        override suspend fun store(source: ImageSource) =
            if (photoReadable) StoredPhoto(PhotoHash("0".repeat(64)), 1, 1, null).asSuccess() else WineError.NotFound.asFailure()
        override suspend fun attach(wineId: WineId, vintageId: VintageId?, kind: PhotoKind, photo: StoredPhoto, ocrText: String?) = PhotoId("p")
        override suspend fun delete(id: PhotoId) = Unit
        override suspend fun file(id: PhotoId) = null
        override suspend fun backfillEmbeddings() = 0
    }
    private val save = SaveScannedWine(phone.wines, photos, reviews, phone.tx)
    private val draft = WineDraft(producer = "Franco One", color = WineColor.ROSSO, style = WineStyle.FERMO, grapes = "Nebbiolo")
    private val reading = LabelReading(draft, 2021)
    private val shots = listOf(ScanShot(ImageSource("content://1"), null))

    @After fun close() = phone.close()

    @Test
    fun `il vino salvato va in coda, si legge e resta da confermare`() = runTest {
        val saved = save(null, draft, 2021, shots, reading).ok()
        assertTrue(saved.queued)
        val claimed = reviews.claimNext()!!
        assertEquals(saved.wineId to saved.vintageId, claimed.wineId to claimed.vintageId)
        assertEquals(reading, claimed.original)
        assertEquals(1, claimed.attempts)
        assertEquals(2, reviews.claimNext()!!.attempts)

        val proposed = LabelReading(draft.copy(producer = "Francone", style = null), null)
        reviews.complete(saved.wineId, proposed)
        assertNull(reviews.claimNext())
        assertEquals(proposed, reviews.observe(saved.wineId).first()?.proposed)
        reviews.delete(saved.wineId)
        assertNull(reviews.observe(saved.wineId).first())
    }

    @Test
    fun `non si accoda senza richiesta, senza foto o per un vino gia presente`() = runTest {
        val first = save(null, draft, 2021, shots).ok()
        assertFalse(first.queued)
        assertFalse(save(first.wineId, draft, 2022, shots, reading).ok().queued)
        photoReadable = false
        assertFalse(save(null, draft, 2021, shots, reading).ok().queued)
        assertNull(reviews.claimNext())
    }

    @Test
    fun `un vino eliminato esce dalla coda`() = runTest {
        val saved = save(null, draft, 2021, shots, reading).ok()
        phone.wines.deleteWine(saved.wineId)
        assertNull(reviews.claimNext())
        assertNull(reviews.observe(saved.wineId).first())
    }
}
