package app.chevino.label

import android.net.Uri
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.recognition.RecognitionResult
import app.chevino.core.recognition.WineLabelReader
import app.chevino.ui.scan.changes
import app.chevino.ui.scan.toReading
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Esito di una lettura in background. [corrections]: quante da confermare; null = lettura non riuscita. */
data class BackgroundReading(val wine: Wine, val corrections: Int?)

/** Legge con l'AI le etichette in coda. Non cambia mai il vino: lascia le correzioni da confermare. */
class BackgroundLabelReader @Inject constructor(
    private val reviews: LabelReviewRepository,
    private val wines: WineRepository,
    private val photos: PhotoRepository,
    private val reader: WineLabelReader,
) {
    /** Legge la prossima etichetta; null quando la coda è vuota. */
    suspend fun readNext(): BackgroundReading? {
        while (true) {
            val review = reviews.claimNext() ?: return null
            val guess = if (review.attempts > MAX_ATTEMPTS) null else read(review)
            // Il vino si rilegge adesso: nel frattempo può essere stato modificato o eliminato.
            val wine = wines.getWine(review.wineId)
            if (wine == null) {
                reviews.delete(review.wineId)
                continue
            }
            if (guess == null) {
                reviews.delete(review.wineId)
                return BackgroundReading(wine, null)
            }
            val vintage = wines.observeVintages(wine.id).first().firstOrNull { it.id == review.vintageId }
            val changes = review.copy(proposed = guess).changes(LabelReading(WineDraft.of(wine), vintage?.year), vintage != null)
            if (changes.isEmpty()) reviews.delete(wine.id) else reviews.complete(wine.id, guess)
            return BackgroundReading(wine, changes.size)
        }
    }

    private suspend fun read(review: LabelReview): LabelReading? {
        // Le foto della scansione: il fronte per primo, poi il retro.
        val shots = photos.observeForWine(review.wineId).first()
            .filter { it.vintageId == review.vintageId }
            .sortedBy { it.kind.ordinal }
            .take(MAX_PHOTOS)
            .mapNotNull { photos.file(it.id)?.let(Uri::fromFile) }
        if (shots.isEmpty()) return null
        val result = reader.recognize(shots, allowAi = true)
        return result.guess.toReading().takeIf { result.source == RecognitionResult.Source.AI }
    }

    private companion object {
        /** Se Android chiude l'app durante la lettura (memoria piena) si riprova, ma non all'infinito. */
        const val MAX_ATTEMPTS = 3
        const val MAX_PHOTOS = 3
    }
}
