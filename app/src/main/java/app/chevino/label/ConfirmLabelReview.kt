package app.chevino.label

import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.usecase.SaveWine
import app.chevino.core.llm.ModelManager
import app.chevino.core.llm.TrainingExamples
import app.chevino.core.model.DomainError
import app.chevino.core.model.LabelReading
import app.chevino.core.model.LabelReview
import app.chevino.core.model.Outcome
import app.chevino.core.model.Photo
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineId
import app.chevino.core.model.map
import app.chevino.core.recognition.RecognitionResult
import app.chevino.ui.scan.FieldChange
import app.chevino.ui.scan.applyTo
import app.chevino.ui.scan.toFields
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Applica o scarta le correzioni lasciate dalla lettura in background. */
class ConfirmLabelReview @Inject constructor(
    private val saveWine: SaveWine,
    private val reviews: LabelReviewRepository,
    private val photos: PhotoRepository,
    private val training: TrainingExamples,
    private val models: ModelManager,
    private val notifications: LabelNotifications,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    /** Salva i campi accettati di [changes] su [current] (i valori attuali del vino e della sua annata). */
    suspend fun apply(review: LabelReview, current: LabelReading, changes: List<FieldChange>): Outcome<DomainError, Unit> {
        val confirmed = changes.applyTo(current)
        val years = if (confirmed.year != current.year) mapOf(review.vintageId to confirmed.year) else emptyMap()
        return saveWine(review.wineId, confirmed.wine, years = years).map {
            dismiss(review.wineId)
            record(review, confirmed)
        }
    }

    suspend fun dismiss(wineId: WineId) {
        reviews.delete(wineId)
        notifications.cancel(wineId)
    }

    /** Esempio per l'addestramento: solo ora i campi sono stati controllati dall'utente. */
    private suspend fun record(review: LabelReview, confirmed: LabelReading) {
        val proposed = review.proposed ?: return
        // Un extra: un errore qui non deve far sembrare fallito il salvataggio.
        runCatchingCancellable {
            val photo: Photo = photos.observeForWine(review.wineId).first()
                .firstOrNull { it.vintageId == review.vintageId && it.kind == PhotoKind.ETICHETTA } ?: return
            training.record(
                photo = photos.file(photo.id) ?: return,
                ocrText = photo.ocrText.orEmpty(),
                source = RecognitionResult.Source.AI,
                model = withContext(io) { models.activeVariant()?.displayName },
                recognized = proposed.toFields(),
                confirmed = confirmed.toFields(),
            )
        }
    }
}
