package app.chevino.core.sync

import android.content.Context
import android.util.Log
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.identity.IdentityRepository
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.MergeStats
import app.chevino.core.data.sync.SyncBundle
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class NearbyPeer(val endpointId: String, val userId: String, val name: String)

sealed interface SyncState {
    data object Idle : SyncState
    data class Searching(val peers: List<NearbyPeer> = emptyList()) : SyncState
    data class Connecting(val peerName: String) : SyncState
    /** Entrambi i telefoni devono mostrare lo stesso [code] prima di accettare. */
    data class Confirm(val endpointId: String, val peerName: String, val code: String) : SyncState
    data class Syncing(val peerName: String, val step: Step, val photosReceived: Int = 0, val photosExpected: Int = 0) : SyncState
    data class Done(val peerName: String, val stats: MergeStats, val photosReceived: Int) : SyncState
    data class Failed(val reason: Reason, val detail: String? = null) : SyncState

    enum class Step { Exchanging, Photos, Finishing }
    enum class Reason { Rejected, ConnectionLost, Timeout, Protocol, Nearby }
}

/**
 * Sync tra due telefoni vicini con Nearby Connections (Bluetooth / Wi-Fi), senza server.
 * Protocollo simmetrico: hello → pacchetto dati → foto mancanti → done.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NearbySync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: IdentityRepository,
    private val merge: MergeEngine,
    private val syncDao: SyncDao,
    private val photos: PhotoStore,
    private val wines: WineRepository,
    private val clock: ChangeClock,
) {
    private val client: ConnectionsClient by lazy { Nearby.getConnectionsClient(context) }
    /** Tutti gli eventi della sessione passano in sequenza da qui: niente race tra callback. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val workDir get() = File(context.cacheDir, "sync").apply { mkdirs() }

    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()

    private var session: Session? = null
    private var watchdog: Job? = null

    // ---------------- Ricerca e connessione ----------------

    fun start() = scope.launch {
        val me = identity.current() ?: return@launch
        stopNearby()
        _state.value = SyncState.Searching()
        val name = EndpointName.encode(me.userId, me.displayName)
        client.startAdvertising(name, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(STRATEGY).build())
            .addOnFailureListener { fail(SyncState.Reason.Nearby, it.message) }
        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(STRATEGY).build())
            .addOnFailureListener { fail(SyncState.Reason.Nearby, it.message) }
    }

    fun connect(peer: NearbyPeer) = scope.launch {
        val me = identity.current() ?: return@launch
        _state.value = SyncState.Connecting(peer.name)
        client.requestConnection(EndpointName.encode(me.userId, me.displayName), peer.endpointId, lifecycle)
            .addOnFailureListener { e ->
                // Anche l'altro telefono ha chiesto la connessione nello stesso istante: va bene così.
                val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
                if (code != ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT &&
                    code != ConnectionsStatusCodes.STATUS_OUT_OF_ORDER_API_CALL
                ) fail(SyncState.Reason.Nearby, e.message)
            }
    }

    fun accept(endpointId: String) = scope.launch {
        client.acceptConnection(endpointId, payloads)
            .addOnFailureListener { fail(SyncState.Reason.Nearby, it.message) }
    }

    fun reject(endpointId: String) = scope.launch {
        client.rejectConnection(endpointId)
        _state.value = SyncState.Searching()
    }

    /** Ferma tutto (uscita dalla schermata). */
    fun stop() = scope.launch {
        stopNearby()
        _state.value = SyncState.Idle
    }

    /** Dopo un risultato (Done/Failed) si torna a cercare. */
    fun searchAgain() = start()

    private fun stopNearby() {
        watchdog?.cancel()
        session = null
        runCatching {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            val (userId, name) = EndpointName.decode(info.endpointName) ?: return
            scope.launch {
                val s = _state.value as? SyncState.Searching ?: return@launch
                _state.value = s.copy(peers = s.peers.filter { it.endpointId != endpointId } + NearbyPeer(endpointId, userId, name))
            }
        }

        override fun onEndpointLost(endpointId: String) {
            scope.launch {
                val s = _state.value as? SyncState.Searching ?: return@launch
                _state.value = s.copy(peers = s.peers.filter { it.endpointId != endpointId })
            }
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val (userId, name) = EndpointName.decode(info.endpointName) ?: ("" to info.endpointName)
            scope.launch {
                session = Session(endpointId, userId, name)
                _state.value = SyncState.Confirm(endpointId, name, info.authenticationDigits)
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            scope.launch {
                when (result.status.statusCode) {
                    ConnectionsStatusCodes.STATUS_OK -> {
                        client.stopAdvertising()
                        client.stopDiscovery()
                        session?.takeIf { it.endpointId == endpointId }?.begin()
                    }
                    ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> fail(SyncState.Reason.Rejected)
                    else -> fail(SyncState.Reason.Nearby, result.status.statusMessage)
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            scope.launch {
                val s = session ?: return@launch
                if (s.endpointId == endpointId && !s.finished) fail(SyncState.Reason.ConnectionLost)
            }
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            scope.launch { session?.takeIf { it.endpointId == endpointId }?.onPayload(payload) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) return
            scope.launch { session?.takeIf { it.endpointId == endpointId }?.onTransfer(update) }
        }
    }

    private fun fail(reason: SyncState.Reason, detail: String? = null) {
        Log.w(TAG, "Sync fallito: $reason $detail")
        stopNearby()
        _state.value = SyncState.Failed(reason, detail)
    }

    private fun touchWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(TIMEOUT_MS)
            if (session?.finished == false) fail(SyncState.Reason.Timeout)
        }
    }

    // ---------------- Sessione ----------------

    private inner class Session(val endpointId: String, var peerUserId: String, var peerName: String) {
        var finished = false
        private var stats = MergeStats()
        private var bundleApplied = false
        private var needReceived = false
        private var doneSent = false
        private var peerDone = false
        /** Foto chieste all'altro e non ancora arrivate. */
        private val requested = mutableSetOf<String>()
        private var photosExpected = 0
        private var photosReceived = 0
        /** Nostri file in viaggio (payloadId). */
        private val outgoing = mutableSetOf<Long>()
        /** File in arrivo: payload ricevuto e/o annuncio, in qualunque ordine. */
        private val incomingPayloads = mutableMapOf<Long, Payload>()
        private val incomingMeta = mutableMapOf<Long, SyncMessage.FileMeta>()
        private val completed = mutableSetOf<Long>()
        /** Accumulano i messaggi a blocchi. */
        private val sentByPeer = mutableSetOf<String>()
        private val sentByUs = mutableListOf<String>()

        suspend fun begin() {
            val me = identity.current() ?: return fail(SyncState.Reason.Protocol)
            _state.value = SyncState.Syncing(peerName, SyncState.Step.Exchanging)
            touchWatchdog()
            send(SyncMessage.Hello(me.userId, me.displayName))
        }

        suspend fun onPayload(payload: Payload) {
            touchWatchdog()
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val msg = runCatching { SyncMessage.decode(payload.asBytes()!!) }.getOrElse {
                        return fail(SyncState.Reason.Protocol, it.message)
                    }
                    onMessage(msg)
                }
                Payload.Type.FILE -> {
                    incomingPayloads[payload.id] = payload
                    tryProcessFile(payload.id)
                }
                else -> Unit
            }
        }

        suspend fun onTransfer(update: PayloadTransferUpdate) {
            touchWatchdog()
            val id = update.payloadId
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    if (outgoing.remove(id)) return checkComplete()
                    completed += id
                    tryProcessFile(id)
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED ->
                    fail(SyncState.Reason.ConnectionLost, "transfer $id")
                else -> Unit
            }
        }

        private suspend fun onMessage(msg: SyncMessage) {
            when (msg) {
                is SyncMessage.Hello -> {
                    if (msg.protocol > SyncMessage.PROTOCOL_VERSION) {
                        send(SyncMessage.Error("protocol"))
                        return fail(SyncState.Reason.Protocol, "versione dell'app diversa")
                    }
                    peerUserId = msg.userId
                    peerName = msg.name
                    rememberFriend(msg.userId, msg.name)
                    sendBundle()
                }
                is SyncMessage.FileMeta -> {
                    incomingMeta[msg.payloadId] = msg
                    tryProcessFile(msg.payloadId)
                }
                is SyncMessage.Need -> {
                    val available = msg.shas.filter { photos.exists(it) }
                    for (sha in available) sendFile(photos.file(sha), "photo", sha, owned = false)
                    sentByUs += available
                    if (msg.last) {
                        needReceived = true
                        sendChunked(sentByUs) { shas, last -> SyncMessage.Sent(shas, last) }
                        checkComplete()
                    }
                }
                is SyncMessage.Sent -> {
                    sentByPeer += msg.shas
                    if (msg.last) {
                        // Quelle non inviate mancano anche all'altro: non le aspettiamo più.
                        requested.retainAll(sentByPeer)
                        photosExpected = photosReceived + requested.size
                        updateProgress()
                        checkComplete()
                    }
                }
                SyncMessage.Done -> {
                    peerDone = true
                    checkComplete()
                }
                is SyncMessage.Error -> fail(SyncState.Reason.Protocol, msg.reason)
            }
        }

        private suspend fun sendBundle() {
            val bundle = merge.export(peerUserId)
            val file = File(workDir, "out-${System.nanoTime()}.gz").apply { writeBytes(bundle.toGzip()) }
            sendFile(file, "bundle", null, owned = true)
        }

        private suspend fun tryProcessFile(id: Long) {
            val meta = incomingMeta[id] ?: return
            val payload = incomingPayloads[id] ?: return
            if (id !in completed) return
            incomingMeta.remove(id); incomingPayloads.remove(id); completed.remove(id)

            val local = File(workDir, "in-$id")
            withContext(Dispatchers.IO) {
                val pfd = payload.asFile()?.asParcelFileDescriptor() ?: error("file mancante")
                pfd.use { p -> java.io.FileInputStream(p.fileDescriptor).use { input -> local.outputStream().use { input.copyTo(it) } } }
                // Nearby salva una copia nella cartella dei download: la rimuoviamo.
                runCatching { payload.asFile()?.asUri()?.let { context.contentResolver.delete(it, null, null) } }
            }
            when (meta.kind) {
                "bundle" -> onBundle(local)
                "photo" -> onPhoto(meta.sha256 ?: return, local)
            }
        }

        private suspend fun onBundle(file: File) {
            val bundle = try {
                SyncBundle.fromGzip(file.readBytes())
            } catch (e: Exception) {
                return fail(SyncState.Reason.Protocol, e.message)
            } finally {
                file.delete()
            }
            stats = merge.apply(bundle)
            bundleApplied = true
            val missing = bundle.photoShas.filterNot { photos.exists(it) }
            requested += missing
            photosExpected = missing.size
            _state.value = SyncState.Syncing(peerName, SyncState.Step.Photos, 0, photosExpected)
            sendChunked(missing) { shas, last -> SyncMessage.Need(shas, last) }
            checkComplete()
        }

        private suspend fun onPhoto(sha: String, file: File) {
            if (photos.adopt(sha, file)) photosReceived++
            requested.remove(sha)
            updateProgress()
            checkComplete()
        }

        private fun updateProgress() {
            _state.value = SyncState.Syncing(peerName, SyncState.Step.Photos, photosReceived, photosExpected)
        }

        private suspend fun checkComplete() {
            if (finished) return
            if (!doneSent && bundleApplied && requested.isEmpty() && needReceived && outgoing.isEmpty()) {
                doneSent = true
                send(SyncMessage.Done)
                _state.value = SyncState.Syncing(peerName, SyncState.Step.Finishing, photosReceived, photosExpected)
            }
            if (doneSent && peerDone) finish()
        }

        private suspend fun finish() {
            finished = true
            watchdog?.cancel()
            syncDao.markSynced(peerUserId, System.currentTimeMillis())
            // Lascia il tempo all'ultimo messaggio di partire prima di chiudere.
            delay(500)
            runCatching { client.disconnectFromEndpoint(endpointId) }
            session = null
            workDir.listFiles()?.forEach { it.delete() }
            _state.value = SyncState.Done(peerName, stats, photosReceived)
            // Impronte visive delle foto appena arrivate, in background.
            scope.launch(Dispatchers.Default) { runCatching { wines.backfillEmbeddings() } }
        }

        private suspend fun rememberFriend(userId: String, name: String) {
            if (userId.isBlank()) return
            val existing = syncDao.usersById(listOf(userId)).firstOrNull()
            if (existing?.isSelf == true) return
            if (existing == null || existing.displayName != name) {
                syncDao.upsertUsers(listOf(UserEntity(userId, name, false, clock.next(), existing?.lastSyncAt)))
            }
        }

        private fun send(msg: SyncMessage) {
            client.sendPayload(endpointId, Payload.fromBytes(SyncMessage.encode(msg)))
        }

        /** Invia un elenco lungo in più messaggi (anche vuoto: un messaggio con last = true). */
        private fun sendChunked(items: List<String>, build: (List<String>, Boolean) -> SyncMessage) {
            val chunks = items.chunked(SyncMessage.SHAS_PER_MESSAGE).ifEmpty { listOf(emptyList()) }
            chunks.forEachIndexed { i, c -> send(build(c, i == chunks.lastIndex)) }
        }

        /**
         * [owned] = file temporaneo nostro, si invia direttamente. Altrimenti (foto dell'archivio)
         * si invia una copia, così l'originale resta intatto anche se Nearby lo tiene aperto.
         */
        private suspend fun sendFile(file: File, kind: String, sha: String?, owned: Boolean) {
            val toSend = if (owned) file else withContext(Dispatchers.IO) {
                File(workDir, "out-${System.nanoTime()}.jpg").also { file.copyTo(it, overwrite = true) }
            }
            val payload = Payload.fromFile(toSend)
            outgoing += payload.id
            send(SyncMessage.FileMeta(payload.id, kind, sha))
            client.sendPayload(endpointId, payload)
        }
    }

    companion object {
        private const val TAG = "ChevinoSync"
        const val SERVICE_ID = "app.chevino.sync"
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT
        private const val TIMEOUT_MS = 60_000L
    }
}
