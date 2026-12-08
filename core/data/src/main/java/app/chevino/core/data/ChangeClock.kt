package app.chevino.core.data

import app.chevino.core.domain.IdentityRepository
import app.chevino.core.model.Hlc
import app.chevino.core.model.Identity
import app.chevino.core.model.HlcClock
import javax.inject.Inject
import javax.inject.Singleton

/** Fornisce i timestamp HLC per ogni scrittura locale e l'utente corrente. */
@Singleton
class ChangeClock(private val currentIdentity: suspend () -> Identity?) {
    @Inject constructor(identity: IdentityRepository) : this({ identity.current() })

    @Volatile private var clock: HlcClock? = null

    suspend fun next(): String = clock().now().encode()

    /** Allinea l'orologio a un timestamp ricevuto da un altro telefono (ignorato se troppo nel futuro). */
    suspend fun receive(remote: Hlc): Boolean = clock().receive(remote)

    /** userId dell'utente di questo telefono. Disponibile solo dopo l'onboarding. */
    suspend fun selfId(): String = checkNotNull(currentIdentity()) { "Onboarding non completato" }.userId

    private suspend fun clock(): HlcClock {
        clock?.let { return it }
        val nodeId = checkNotNull(currentIdentity()) { "Onboarding non completato" }.deviceId
        return synchronized(this) { clock ?: HlcClock(nodeId).also { clock = it } }
    }
}
