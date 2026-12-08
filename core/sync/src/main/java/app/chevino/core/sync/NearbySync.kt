package app.chevino.core.sync

import android.content.Context
import android.util.Log
import app.chevino.core.common.ApplicationScope
import app.chevino.core.common.DefaultDispatcher
import app.chevino.core.common.IoDispatcher
import app.chevino.core.common.loggingHandler
import app.chevino.core.common.runCatchingCancellable
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.sync.MergeEngine
import app.chevino.core.data.sync.NewerFormatException
import app.chevino.core.data.sync.SyncBundle
import app.chevino.core.data.sync.SyncPeers
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.NearbyPeer
import app.chevino.core.domain.PeerSync
import app.chevino.core.domain.PhotoRepository
import app.chevino.core.domain.SyncState
import app.chevino.core.model.MergeStats
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.UserId
import com.google.android.gms.common.api.ApiException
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sync tra due telefoni vicini con Nearby Connections (Bluetooth / Wi-Fi), senza server.
 * Protocollo simmetrico: hello → pacchetto dati → foto mancanti → done.
 *
 * Tutti gli eventi (comandi della UI e callback di Nearby) passano in sequenza da [serial]: lo stato
 * della sessione non ha race, e un'eccezione chiude la sessione con un errore invece di far
 * cadere l'app. Le letture/scritture dei file vanno sul dispatcher IO.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NearbySync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: IdentityRepository,
    private val merge: MergeEngine,
    private val peers: SyncPeers,
    private val photos: PhotoStore,
    private val photoRepository: PhotoRepository,
    @ApplicationScope private val appScope: CoroutineScope,
    @DefaultDispatcher default: CoroutineDispatcher,
    @IoDispatcher private val io: CoroutineDispatcher,
) : PeerSync {
    private val client: ConnectionsClient by lazy { Nearby.getConnectionsClient(context) }
    private val scope = CoroutineScope(SupervisorJob() + default.limitedParallelism(1) + loggingHandler(TAG))
    private val workDir get() = File(context.cacheDir, "sync").apply { mkdirs() }

    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    override val state: StateFlow<SyncState> = _state.asStateFlow()

    private var session: Session? = null
    private var watchdog: Job? = null

    /** Esegue [block] in sequenza con gli altri eventi; un errore imprevisto chiude la sessione. */
    private fun serial(block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "errore durante il sync", e)
            fail(SyncState.Reason.Storage)
        }
    }

    /** Callback di errore dei Task di Nearby: rientra nella sequenza prima di toccare lo stato. */
    private fun nearbyFailure(e: Exception) {
        Log.w(TAG, "Nearby", e)
        serial { fail(SyncState.Reason.Nearby) }
    }

    // ---------------- Ricerca e connessione ----------------

    override fun start() {
        serial {
            val me = identity.current() ?: return@serial
            stopNearby()
            _state.value = SyncState.Searching()
            val name = EndpointName.encode(me.userId, me.displayName)
            client.startAdvertising(name, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(STRATEGY).build())
                .addOnFailureListener(::nearbyFailure)
            client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(STRATEGY).build())
                .addOnFailureListener(::nearbyFailure)
        }
    }

    override fun connect(peer: NearbyPeer) {
        serial {
            val me = identity.current() ?: return@serial
            _state.value = SyncState.Connecting(peer.name)
            client.requestConnection(EndpointName.encode(me.userId, me.displayName), peer.endpointId, lifecycle)
                .addOnFailureListener { e ->
                    // Anche l'altro telefono ha chiesto la connessione nello stesso istante: va bene così.
                    val code = (e as? ApiException)?.statusCode
                    if (code != ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT &&
                        code != ConnectionsStatusCodes.STATUS_OUT_OF_ORDER_API_CALL
                    ) nearbyFailure(e)
                }
        }
    }

    override fun accept(endpointId: String) {
        serial { client.acceptConnection(endpointId, payloads).addOnFailureListener(::nearbyFailure) }
    }

    override fun reject(endpointId: String) {
        serial {
            client.rejectConnection(endpointId)
            _state.value = SyncState.Searching()
        }
    }

    override fun stop() {
        serial {
            stopNearby()
            _state.value = SyncState.Idle
        }
    }

    override fun searchAgain() = start()

    private suspend fun stopNearby() {
        watchdog?.cancel()
        session = null
        runCatching {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
        }
        withContext(io) { workDir.listFiles()?.forEach { it.delete() } }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            val (userId, name) = EndpointName.decode(info.endpointName) ?: return
            serial {
                val s = _state.value as? SyncState.Searching ?: return@serial
                _state.value = s.copy(peers = s.peers.filter { it.endpointId != endpointId } + NearbyPeer(endpointId, UserId(userId), name))
            }
        }

        override fun onEndpointLost(endpointId: String) {
            serial {
                val s = _state.value as? SyncState.Searching ?: return@serial
                _state.value = s.copy(peers = s.peers.filter { it.endpointId != endpointId })
            }
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val (userId, name) = EndpointName.decode(info.endpointName) ?: ("" to info.endpointName)
            serial {
                session = Session(endpointId, userId, name)
                _state.value = SyncState.Confirm(endpointId, name, info.authenticationDigits)
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            serial {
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
            serial {
                val s = session ?: return@serial
                if (s.endpointId == endpointId && !s.finished) fail(SyncState.Reason.ConnectionLost)
            }
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            serial { session?.takeIf { it.endpointId == endpointId }?.onPayload(payload) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) return
            serial { session?.takeIf { it.endpointId == endpointId }?.onTransfer(update) }
        }
    }

    private suspend fun fail(reason: SyncState.Reason, detail: String? = null) {
        Log.w(TAG, "Sync fallito: $reason ${detail.orEmpty()}")
        stopNearby()
        _state.value = SyncState.Failed(reason)
    }

    private fun touchWatchdog() {
        watchdog?.cancel()
        watchdog = serial {
            delay(TIMEOUT_MS)
            // Il watchdog non deve cancellare se stesso dentro fail(): lo stato finale non arriverebbe.
            watchdog = null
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
            val me = identity.current() ?: return fail(SyncState.Reason.Protocol, "nessuna identità")
            _state.value = SyncState.Syncing(peerName, SyncState.Step.Exchanging)
            touchWatchdog()
            send(SyncMessage.Hello(me.userId, me.displayName))
        }

        suspend fun onPayload(payload: Payload) {
            touchWatchdog()
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val bytes = payload.asBytes() ?: return fail(SyncState.Reason.Protocol, "payload vuoto")
                    val msg = runCatchingCancellable { SyncMessage.decode(bytes) }.getOrElse {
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
                        return fail(SyncState.Reason.PeerNewer, "protocollo ${msg.protocol}")
                    }
                    peerUserId = msg.userId
                    peerName = msg.name
                    peers.rememberFriend(msg.userId, msg.name)
                    sendBundle()
                }
                is SyncMessage.FileMeta -> {
                    incomingMeta[msg.payloadId] = msg
                    tryProcessFile(msg.payloadId)
                }
                is SyncMessage.Need -> {
                    val available = msg.shas.filter { PhotoHash.isValid(it) && photos.exists(it) }
                    for (sha in available) sendPhoto(sha)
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
            val file = withContext(io) {
                File(workDir, "out-${System.nanoTime()}.gz").apply { outputStream().buffered().use(bundle::writeGzip) }
            }
            sendFile(file, SyncMessage.FileKind.BUNDLE, sha = null)
        }

        private suspend fun tryProcessFile(id: Long) {
            val meta = incomingMeta[id] ?: return
            val payload = incomingPayloads[id] ?: return
            if (id !in completed) return
            incomingMeta.remove(id); incomingPayloads.remove(id); completed.remove(id)

            val local = File(workDir, "in-$id")
            withContext(io) {
                val pfd = payload.asFile()?.asParcelFileDescriptor() ?: error("file mancante")
                pfd.use { p -> FileInputStream(p.fileDescriptor).use { input -> local.outputStream().use { input.copyTo(it) } } }
                // Nearby salva una copia nella cartella dei download: la rimuoviamo.
                runCatching { payload.asFile()?.asUri()?.let { context.contentResolver.delete(it, null, null) } }
            }
            when (meta.kind) {
                SyncMessage.FileKind.BUNDLE -> onBundle(local)
                SyncMessage.FileKind.PHOTO -> meta.sha256?.takeIf(PhotoHash::isValid)?.let { onPhoto(it, local) } ?: local.delete()
                null -> withContext(io) { local.delete() }
            }
        }

        private suspend fun onBundle(file: File) {
            val bundle = try {
                withContext(io) { file.inputStream().use(SyncBundle::readGzip) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NewerFormatException) {
                return fail(SyncState.Reason.PeerNewer, "formato ${e.version}")
            } catch (e: Exception) {
                return fail(SyncState.Reason.Protocol, e.message)
            } finally {
                withContext(io) { file.delete() }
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
            // Solo foto chieste: niente file arbitrari nell'archivio.
            if (sha in requested && photos.adopt(sha, file)) photosReceived++ else withContext(io) { file.delete() }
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
            peers.markSynced(peerUserId)
            // Lascia il tempo all'ultimo messaggio di partire prima di chiudere.
            delay(CLOSE_DELAY_MS)
            runCatching { client.disconnectFromEndpoint(endpointId) }
            session = null
            withContext(io) { workDir.listFiles()?.forEach { it.delete() } }
            _state.value = SyncState.Done(peerName, stats, photosReceived)
            // Impronte visive delle foto appena arrivate: nello scope dell'app, sopravvive alla schermata.
            if (photosReceived > 0) appScope.launch { runCatchingCancellable { photoRepository.backfillEmbeddings() } }
        }

        private fun send(msg: SyncMessage) {
            client.sendPayload(endpointId, Payload.fromBytes(SyncMessage.encode(msg)))
        }

        /** Invia un elenco lungo in più messaggi (anche vuoto: un messaggio con last = true). */
        private fun sendChunked(items: List<String>, build: (List<String>, Boolean) -> SyncMessage) {
            val chunks = items.chunked(SyncMessage.SHAS_PER_MESSAGE).ifEmpty { listOf(emptyList()) }
            chunks.forEachIndexed { i, c -> send(build(c, i == chunks.lastIndex)) }
        }

        /** Si invia una copia: l'originale dell'archivio resta intatto anche se Nearby lo tiene aperto. */
        private suspend fun sendPhoto(sha: String) {
            val copy = withContext(io) { File(workDir, "out-${System.nanoTime()}.jpg").also { photos.file(sha).copyTo(it, overwrite = true) } }
            sendFile(copy, SyncMessage.FileKind.PHOTO, sha)
        }

        private fun sendFile(file: File, kind: SyncMessage.FileKind, sha: String?) {
            val payload = Payload.fromFile(file)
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
        private const val CLOSE_DELAY_MS = 500L
    }
}
