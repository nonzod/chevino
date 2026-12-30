package app.chevino.core.model

/** Campi letti da un'etichetta. */
data class LabelReading(val wine: WineDraft, val year: Int?)

/**
 * Etichetta di un vino già salvato che l'AI legge in background.
 * [original]: ciò che aveva letto l'OCR. Un campo che ora è diverso l'ha scritto l'utente, e non si tocca.
 * [proposed]: la lettura dell'AI, da confermare; null finché è in coda.
 */
data class LabelReview(
    val wineId: WineId,
    val vintageId: VintageId,
    val original: LabelReading,
    val proposed: LabelReading? = null,
    /** Letture già tentate, compresa quella in corso. */
    val attempts: Int = 0,
)
