package app.chevino.core.model

/**
 * Hybrid Logical Clock: timestamp ordinabile che resta monotono anche se gli orologi
 * dei telefoni non sono allineati. Usato per il last-writer-wins nel merge.
 *
 * Forma serializzata (ordinabile come stringa): `wallMillis(15 cifre)-counter(5 cifre)-nodeId`.
 */
data class Hlc(val wallMillis: Long, val counter: Int, val nodeId: String) : Comparable<Hlc> {

    init {
        require(wallMillis >= 0) { "wallMillis negativo" }
        require(counter in 0..MAX_COUNTER) { "counter fuori range" }
        require(nodeId.isNotEmpty() && '-' !in nodeId) { "nodeId non valido" }
    }

    override fun compareTo(other: Hlc): Int =
        compareValuesBy(this, other, Hlc::wallMillis, Hlc::counter, Hlc::nodeId)

    fun encode(): String =
        wallMillis.toString().padStart(15, '0') + "-" + counter.toString().padStart(5, '0') + "-" + nodeId

    override fun toString(): String = encode()

    companion object {
        const val MAX_COUNTER = 99_999

        fun decode(value: String): Hlc {
            val parts = value.split('-', limit = 3)
            require(parts.size == 3) { "HLC non valido: $value" }
            return Hlc(parts[0].toLong(), parts[1].toInt(), parts[2])
        }

        fun zero(nodeId: String) = Hlc(0, 0, nodeId)

        /** null se [value] non è un HLC valido (dati ricevuti da fuori). */
        fun decodeOrNull(value: String): Hlc? = try {
            decode(value)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/** Orologio HLC di un nodo (dispositivo). Thread-safe. */
class HlcClock(
    private val nodeId: String,
    private val maxDriftMillis: Long = MAX_DRIFT_MILLIS,
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    private var last: Hlc = Hlc.zero(nodeId)

    /** Timestamp per un evento locale (scrittura). */
    @Synchronized
    fun now(): Hlc {
        val wall = wallClock()
        last = if (wall > last.wallMillis) Hlc(wall, 0, nodeId) else bump(last.wallMillis, last.counter)
        return last
    }

    /**
     * Aggiorna l'orologio alla ricezione di un timestamp remoto (sync).
     *
     * Un timestamp più avanti dell'ora locale di oltre [maxDriftMillis] (telefono con la data sbagliata)
     * viene ignorato: altrimenti trascinerebbe nel futuro, per sempre, gli orologi di tutti i telefoni.
     * Restituisce false se è stato ignorato.
     */
    @Synchronized
    fun receive(remote: Hlc): Boolean {
        val wall = wallClock()
        if (remote.wallMillis - wall > maxDriftMillis) return false
        val maxWall = maxOf(wall, last.wallMillis, remote.wallMillis)
        last = when {
            maxWall == last.wallMillis && maxWall == remote.wallMillis ->
                bump(maxWall, maxOf(last.counter, remote.counter))
            maxWall == last.wallMillis -> bump(maxWall, last.counter)
            maxWall == remote.wallMillis -> bump(maxWall, remote.counter)
            else -> Hlc(maxWall, 0, nodeId)
        }
        return true
    }

    companion object {
        /** Deriva massima accettata da un altro telefono: un giorno. */
        const val MAX_DRIFT_MILLIS = 24L * 60 * 60 * 1000
    }

    private fun bump(wall: Long, counter: Int): Hlc =
        if (counter < Hlc.MAX_COUNTER) Hlc(wall, counter + 1, nodeId) else Hlc(wall + 1, 0, nodeId)
}
