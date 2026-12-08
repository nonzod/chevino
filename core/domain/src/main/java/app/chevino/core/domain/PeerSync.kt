package app.chevino.core.domain

import app.chevino.core.model.MergeStats
import app.chevino.core.model.UserId
import kotlinx.coroutines.flow.StateFlow

data class NearbyPeer(val endpointId: String, val userId: UserId, val name: String)

sealed interface SyncState {
    data object Idle : SyncState
    data class Searching(val peers: List<NearbyPeer> = emptyList()) : SyncState
    data class Connecting(val peerName: String) : SyncState

    /** Entrambi i telefoni devono mostrare lo stesso [code] prima di accettare. */
    data class Confirm(val endpointId: String, val peerName: String, val code: String) : SyncState
    data class Syncing(val peerName: String, val step: Step, val photosReceived: Int = 0, val photosExpected: Int = 0) : SyncState
    data class Done(val peerName: String, val stats: MergeStats, val photosReceived: Int) : SyncState
    data class Failed(val reason: Reason) : SyncState

    enum class Step { Exchanging, Photos, Finishing }

    enum class Reason {
        /** L'altro telefono ha rifiutato. */
        Rejected,
        ConnectionLost,
        Timeout,

        /** Messaggi non validi o versione dell'app incompatibile. */
        Protocol,

        /** L'altro telefono ha una versione più recente dell'app. */
        PeerNewer,

        /** Errore di Nearby Connections (Bluetooth/Wi-Fi spento, permessi). */
        Nearby,

        /** Errore nel salvare i dati ricevuti. */
        Storage,
    }
}

/** Sync con un telefono vicino, senza server. */
interface PeerSync {
    val state: StateFlow<SyncState>

    fun start()
    fun connect(peer: NearbyPeer)
    fun accept(endpointId: String)
    fun reject(endpointId: String)

    /** Ferma tutto (uscita dalla schermata). */
    fun stop()

    /** Dopo un risultato (Done/Failed) si torna a cercare. */
    fun searchAgain()
}
