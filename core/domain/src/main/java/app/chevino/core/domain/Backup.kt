package app.chevino.core.domain

import app.chevino.core.model.BackupError
import app.chevino.core.model.BackupResult
import app.chevino.core.model.Outcome
import app.chevino.core.model.RestoreResult

interface BackupRepository {
    /**
     * Scrive un backup completo in [target] (URI scelto dall'utente). Prosegue anche se la schermata
     * viene chiusa; se fallisce non lascia un file a metà.
     */
    suspend fun export(target: String): Outcome<BackupError, BackupResult>

    /**
     * Ripristina un backup: passa dal motore di merge, quindi non cancella nulla di ciò che c'è.
     * Atomico: o entra tutto, o il telefono resta com'era. Prosegue anche se la schermata viene chiusa.
     */
    suspend fun restore(source: String): Outcome<BackupError, RestoreResult>
}
