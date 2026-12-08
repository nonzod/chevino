package app.chevino.core.data.sync.wire

import app.chevino.core.data.sync.SyncBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il formato di scambio (sync e backup) deve restare identico byte per byte a quello delle versioni
 * precedenti: il file campione è stato generato con il codice prima del refactoring.
 */
class WireFormatTest {
    private val golden = checkNotNull(javaClass.getResource("/wire/bundle-v2.json")).readText()

    @Test
    fun `decodifica e ricodifica danno lo stesso testo`() {
        assertEquals(golden, SyncBundle.decode(golden).encode())
    }

    @Test
    fun `il file campione copre tutti i tipi di record`() {
        val b = SyncBundle.decode(golden)
        listOf(b.users, b.wines, b.vintages, b.photos, b.tastings, b.descriptors, b.cellars, b.members, b.movements, b.racks)
            .forEach { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun `entità e record si convertono senza perdite`() {
        val b = SyncBundle.decode(golden)
        assertEquals(b.wines, b.wines.map { it.toEntity().toRecord() })
        assertEquals(b.tastings, b.tastings.map { it.toEntity().toRecord() })
        assertEquals(b.movements, b.movements.map { it.toEntity().toRecord() })
        assertEquals(b.racks, b.racks.map { it.toEntity().toRecord() })
        assertEquals(b.photos, b.photos.map { it.toEntity(null).toRecord() })
    }

    @Test
    fun `gzip andata e ritorno`() {
        val b = SyncBundle.decode(golden)
        assertEquals(golden, SyncBundle.fromGzip(b.toGzip()).encode())
    }
}
