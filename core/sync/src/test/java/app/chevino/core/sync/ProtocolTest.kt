package app.chevino.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    @Test
    fun `i tipi di file restano compatibili con le versioni precedenti`() {
        val text = SyncMessage.encode(SyncMessage.FileMeta(7, SyncMessage.FileKind.PHOTO, "abc")).decodeToString()
        assertEquals("""{"t":"file","payloadId":7,"kind":"photo","sha256":"abc"}""", text)
        val old = """{"t":"file","payloadId":3,"kind":"bundle"}"""
        assertEquals(SyncMessage.FileMeta(3, SyncMessage.FileKind.BUNDLE), SyncMessage.decode(old.toByteArray()))
    }

    @Test
    fun `un tipo di file sconosciuto non rompe la sessione`() {
        val newer = """{"t":"file","payloadId":3,"kind":"video","extra":1}"""
        assertNull((SyncMessage.decode(newer.toByteArray()) as SyncMessage.FileMeta).kind)
    }

    @Test
    fun `nome dell'endpoint`() {
        assertEquals("u1" to "Anna B", EndpointName.decode(EndpointName.encode("u1", "Anna|B")))
        assertNull(EndpointName.decode("senza separatore"))
    }
}
