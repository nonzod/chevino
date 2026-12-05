package app.chevino.core.model

/** Identità locale dell'utente: niente server, solo un nome scelto e un ID casuale. */
data class Identity(
    val userId: String,
    val deviceId: String,
    val displayName: String,
)
