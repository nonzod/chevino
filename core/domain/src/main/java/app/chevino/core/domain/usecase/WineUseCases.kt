package app.chevino.core.domain.usecase

import app.chevino.core.domain.LabelReviewRepository
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.StoredPhoto
import app.chevino.core.domain.TransactionRunner
import app.chevino.core.domain.WineRepository
import app.chevino.core.model.DomainError
import app.chevino.core.model.ImageSource
import app.chevino.core.model.LabelReading
import app.chevino.core.model.Outcome
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineId
import app.chevino.core.model.getOrNull
import app.chevino.core.model.map
import javax.inject.Inject

/** Salva un vino dal form; per un vino nuovo crea anche la prima annata, se indicata. */
class SaveWine @Inject constructor(
    private val wines: WineRepository,
    private val tx: TransactionRunner,
) {
    /**
     * [firstYear]: per un vino nuovo, l'anno della prima annata. [years]: per un vino esistente, i
     * nuovi anni delle sue annate. Vino e annate cambiano insieme o per niente.
     */
    suspend operator fun invoke(
        id: WineId?,
        draft: WineDraft,
        firstYear: Int? = null,
        years: Map<VintageId, Int?> = emptyMap(),
    ): Outcome<DomainError, WineId> =
        tx.atomically {
            val wineId = wines.saveWine(id, draft).orAbort()
            if (id == null && firstYear != null) wines.addVintage(wineId, firstYear).orAbort()
            if (id != null) years.forEach { (vintageId, year) -> wines.setVintageYear(vintageId, year).orAbort() }
            wineId
        }
}

/** Una foto scattata durante la scansione, con il testo OCR letto su di essa. */
data class ScanShot(val source: ImageSource, val ocrText: String?)

data class SavedScan(
    val wineId: WineId,
    val vintageId: VintageId,
    val frontPhotoId: PhotoId?,
    val skippedPhotos: Int,
    /** L'etichetta è in coda per la lettura dell'AI in background. */
    val queued: Boolean = false,
)

/**
 * Salva il risultato di una scansione: vino (nuovo, o [existing] se l'utente l'ha riconosciuto),
 * annata e foto. Le foto si archiviano prima (lavoro lento su file), poi tutto il resto entra nel
 * database in una sola transazione. Una foto illeggibile non blocca il salvataggio: viene contata in
 * [SavedScan.skippedPhotos].
 *
 * Con [ocrReading] un vino nuovo si mette anche in coda per l'AI, che lo rileggerà in background.
 */
class SaveScannedWine @Inject constructor(
    private val wines: WineRepository,
    private val photos: PhotoRepository,
    private val reviews: LabelReviewRepository,
    private val tx: TransactionRunner,
) {
    suspend operator fun invoke(
        existing: WineId?,
        draft: WineDraft,
        year: Int?,
        shots: List<ScanShot>,
        ocrReading: LabelReading? = null,
    ): Outcome<DomainError, SavedScan> {
        val stored: List<Pair<ScanShot, StoredPhoto>?> = shots.map { shot -> photos.store(shot.source).getOrNull()?.let { shot to it } }
        return tx.atomically {
            val wineId = existing ?: wines.saveWine(null, draft).orAbort()
            val vintageId = wines.addVintage(wineId, year).orAbort()
            var front: PhotoId? = null
            stored.forEachIndexed { i, item ->
                val (shot, photo) = item ?: return@forEachIndexed
                val kind = if (i == 0) PhotoKind.ETICHETTA else PhotoKind.RETRO
                val id = photos.attach(wineId, vintageId, kind, photo, shot.ocrText)
                if (i == 0) front = id
            }
            // Senza la foto del fronte non c'è niente da rileggere; un vino già presente è già stato controllato.
            val queued = ocrReading != null && existing == null && front != null
            if (queued) reviews.enqueue(wineId, vintageId, ocrReading!!)
            SavedScan(wineId, vintageId, front, skippedPhotos = stored.count { it == null }, queued = queued)
        }
    }
}

/** Aggiunge una foto a un vino (o a una sua annata). */
class AddPhoto @Inject constructor(private val photos: PhotoRepository) {
    suspend operator fun invoke(wineId: WineId, vintageId: VintageId?, kind: PhotoKind, source: ImageSource): Outcome<DomainError, PhotoId> =
        photos.store(source).map { photos.attach(wineId, vintageId, kind, it) }
}
