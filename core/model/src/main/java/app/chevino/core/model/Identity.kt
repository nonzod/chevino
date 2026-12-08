package app.chevino.core.model

/** Identità locale dell'utente: niente server, solo un nome scelto e un ID casuale. */
data class Identity(
    val userId: String,
    val deviceId: String,
    val displayName: String,
)

/** Nome visualizzato dell'utente: spazi normalizzati, lunghezza massima [MAX_LENGTH]. */
object DisplayName {
    const val MAX_LENGTH = 40

    fun normalize(raw: String): String = TextNorm.collapseSpaces(raw).take(MAX_LENGTH)
}

/** Riferimento a un'immagine scelta dall'utente o scattata (URI di contenuto o di file, in forma testuale). */
@JvmInline
value class ImageSource(val uri: String) {
    override fun toString() = uri
}
