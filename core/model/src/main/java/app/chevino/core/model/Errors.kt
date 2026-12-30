package app.chevino.core.model

/** Errori di dominio previsti: si mostrano all'utente, non sono guasti. */
sealed interface DomainError

/** Operazioni sulle cantine e sulle bottiglie. */
sealed interface CellarError : DomainError {
    /** Nessuna bottiglia da togliere (finita nel frattempo, es. dopo un sync). */
    data object NotEnoughBottles : CellarError

    /** La casella scelta non esiste o è già occupata (magari da un altro telefono, dopo un sync). */
    data object SlotTaken : CellarError

    /** Il portabottiglie non può diventare più piccolo delle bottiglie che contiene. */
    data object RackTooSmall : CellarError

    /** Nome vuoto dopo la pulizia. */
    data object InvalidName : CellarError

    /** Dimensioni o quantità fuori dai limiti. */
    data object InvalidSize : CellarError

    /** Una cantina condivisa con qualcuno non può diventare personale: prima vanno tolti i membri. */
    data object HasMembers : CellarError

    /** Cantina o portabottiglie non trovato (eliminato nel frattempo). */
    data object NotFound : CellarError
}

sealed interface TastingError : DomainError {
    /** Le bevute si modificano solo da chi le ha scritte. */
    data object NotAuthor : TastingError

    /** Bevuta non trovata (eliminata nel frattempo). */
    data object NotFound : TastingError
}

sealed interface WineError : DomainError {
    /** Serve almeno produttore o nome. */
    data object MissingName : WineError

    data class InvalidYear(val year: Int) : WineError

    /** Il vino ha già un'annata con questo anno ([year] null = senza annata). */
    data class VintageExists(val year: Int?) : WineError

    data object NotFound : WineError

    /** La foto non si legge (file assente o formato non supportato). */
    data object UnreadablePhoto : WineError
}

sealed interface ProfileError : DomainError {
    data object EmptyName : ProfileError
}

sealed interface BackupError : DomainError {
    /** Il file scelto non si apre (permessi, file rimosso). */
    data object CannotOpen : BackupError

    /** Non è un backup di Chevino. */
    data object NotABackup : BackupError

    /** È un backup di Chevino, ma i dati sono danneggiati. */
    data object Corrupted : BackupError

    /** Backup scritto da una versione più recente dell'app. */
    data object NewerVersion : BackupError

    /** Errore di lettura o scrittura del file. */
    data object Io : BackupError
}
