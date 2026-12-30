package app.chevino.core.data.sync

import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.CellarMemberEntity
import app.chevino.core.data.db.CellarMovementEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.db.TastingEntity
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.VintageEntity
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.sync.wire.WineRecord
import app.chevino.core.data.sync.wire.toRecord
import app.chevino.core.data.testing.TestPhone
import app.chevino.core.model.MovementReason
import app.chevino.core.model.PhotoKind
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Un "telefono" finto: database in memoria, orologio e motore di merge veri. */
private class Phone(val userId: String, name: String) {
    private val phone = TestPhone(userId, name)
    val db = phone.db
    val merge = phone.merge
    val duplicates = phone.duplicates
    val dao = phone.dao

    suspend fun now() = phone.now()

    suspend fun init(name: String) = dao.upsertUsers(listOf(UserEntity(userId, name, true, now())))

    suspend fun wine(id: String, producer: String, name: String, denomination: String = "") =
        WineEntity(id, producer, name, denomination, createdBy = userId, updatedAt = now()).also { dao.upsertWines(listOf(it)) }

    suspend fun vintage(id: String, wineId: String, year: Int?) =
        VintageEntity(id, wineId, year, userId, now()).also { dao.upsertVintages(listOf(it)) }

    suspend fun tasting(id: String, vintageId: String, halves: Int, author: String = userId) =
        TastingEntity(id, vintageId, author, 0, halves, updatedAt = now()).also { dao.upsertTastings(listOf(it)) }

    /** Stato confrontabile tra telefoni (senza i campi solo locali). */
    suspend fun snapshot(): List<Any> = listOf(
        dao.wines().sortedBy { it.id },
        dao.vintages().sortedBy { it.id },
        dao.tastings().sortedBy { it.id },
        dao.photos().sortedBy { it.id }.map { listOf(it.id, it.wineId, it.vintageId, it.sha256, it.updatedAt, it.deleted) },
    )

    fun close() = phone.close()
}

@RunWith(RobolectricTestRunner::class)
class SyncTest {
    private companion object {
        val SHA = "a".repeat(64)
    }

    private val anna = Phone("aaaa", "Anna")
    private val bruno = Phone("bbbb", "Bruno")

    @After fun tearDown() { anna.close(); bruno.close() }

    private suspend fun sync(a: Phone, b: Phone) {
        val fromA = a.merge.export(b.userId)
        val fromB = b.merge.export(a.userId)
        b.merge.apply(SyncBundle.fromGzip(fromA.toGzip()))
        a.merge.apply(SyncBundle.fromGzip(fromB.toGzip()))
    }

    @Test
    fun `i dati arrivano all'amico e le modifiche tornano indietro`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        anna.vintage("v1", "w1", 2017)
        anna.tasting("t1", "v1", 9)
        sync(anna, bruno)

        assertEquals("Barbaresco", bruno.dao.winesById(listOf("w1")).single().name)
        assertEquals(9, bruno.dao.tastingsById(listOf("t1")).single().ratingHalves)
        // Il nome di Anna è noto a Bruno come amica, non come "self"
        val annaOnBruno = bruno.dao.usersById(listOf("aaaa")).single()
        assertEquals("Anna", annaOnBruno.displayName)
        assertFalse(annaOnBruno.isSelf)

        val w = bruno.dao.winesById(listOf("w1")).single()
        bruno.dao.upsertWines(listOf(w.copy(name = "Barbaresco Sorì", updatedAt = bruno.now())))
        sync(anna, bruno)
        assertEquals("Barbaresco Sorì", anna.dao.winesById(listOf("w1")).single().name)
        assertEquals(anna.snapshot(), bruno.snapshot())
    }

    @Test
    fun `applicare due volte lo stesso pacchetto non cambia nulla`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        val bundle = anna.merge.export(bruno.userId)
        assertTrue(bruno.merge.apply(bundle).total > 0)
        assertEquals(0, bruno.merge.apply(bundle).total)
    }

    @Test
    fun `una bevuta non cambia autore e il proprio profilo non si sovrascrive`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        anna.vintage("v1", "w1", 2017)
        anna.tasting("t1", "v1", 9)
        sync(anna, bruno)

        // Bruno (telefono manomesso) prova a riscrivere la bevuta di Anna a nome suo.
        val t = bruno.dao.tastingsById(listOf("t1")).single()
        bruno.dao.upsertTastings(listOf(t.copy(authorId = "bbbb", ratingHalves = 2, updatedAt = bruno.now())))
        // ...e a rinominare Anna.
        bruno.dao.upsertUsers(listOf(UserEntity("aaaa", "Finta Anna", false, bruno.now())))
        sync(anna, bruno)

        val onAnna = anna.dao.tastingsById(listOf("t1")).single()
        assertEquals("aaaa", onAnna.authorId)
        assertEquals(9, onAnna.ratingHalves)
        assertEquals("Anna", anna.dao.usersById(listOf("aaaa")).single().displayName)
    }

    @Test
    fun `le cancellazioni si propagano`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        sync(anna, bruno)
        val w = anna.dao.winesById(listOf("w1")).single()
        anna.dao.upsertWines(listOf(w.copy(deleted = true, updatedAt = anna.now())))
        sync(anna, bruno)
        assertTrue(bruno.dao.winesById(listOf("w1")).single().deleted)
    }

    @Test
    fun `modifiche contemporanee convergono allo stesso stato`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        sync(anna, bruno)
        val wa = anna.dao.winesById(listOf("w1")).single()
        val wb = bruno.dao.winesById(listOf("w1")).single()
        anna.dao.upsertWines(listOf(wa.copy(notes = "di Anna", updatedAt = anna.now())))
        bruno.dao.upsertWines(listOf(wb.copy(notes = "di Bruno", updatedAt = bruno.now())))
        bruno.wine("w2", "Conterno", "Monfortino")
        sync(anna, bruno)
        assertEquals(anna.snapshot(), bruno.snapshot())
        assertEquals(2, anna.dao.wines().size)
    }

    @Test
    fun `cantine personali restano private, le condivise vanno solo ai membri`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        anna.vintage("v1", "w1", 2017)
        anna.dao.upsertCellars(
            listOf(
                CellarEntity("personal", "Casa di Anna", false, "aaaa", anna.now()),
                CellarEntity("shared", "Cantina di coppia", true, "aaaa", anna.now()),
                CellarEntity("other", "Con Carla", true, "aaaa", anna.now()),
            ),
        )
        anna.dao.upsertMembers(
            listOf(
                CellarMemberEntity("shared:aaaa", "shared", "aaaa", anna.now()),
                CellarMemberEntity("shared:bbbb", "shared", "bbbb", anna.now()),
                CellarMemberEntity("other:aaaa", "other", "aaaa", anna.now()),
                CellarMemberEntity("other:cccc", "other", "cccc", anna.now()),
            ),
        )
        anna.dao.upsertMovements(
            listOf(
                CellarMovementEntity("m1", "personal", "v1", 3, MovementReason.ACQUISTO, 0, "aaaa", updatedAt = anna.now()),
                CellarMovementEntity("m2", "shared", "v1", 6, MovementReason.ACQUISTO, 0, "aaaa", updatedAt = anna.now()),
                CellarMovementEntity("m3", "other", "v1", 1, MovementReason.ACQUISTO, 0, "aaaa", updatedAt = anna.now()),
            ),
        )
        sync(anna, bruno)

        assertEquals(listOf("shared"), bruno.dao.cellars().map { it.id })
        assertEquals(listOf("m2"), bruno.dao.movements().map { it.id })
        assertEquals(6, bruno.db.cellarDao().bottlesForWine("w1", "bbbb"))

        // Bruno beve una bottiglia dalla cantina condivisa: Anna la vede sparire.
        bruno.dao.upsertMovements(listOf(CellarMovementEntity("m4", "shared", "v1", -1, MovementReason.BEVUTA, 0, "bbbb", updatedAt = bruno.now())))
        sync(anna, bruno)
        assertEquals(5 + 3 + 1, anna.db.cellarDao().bottlesForWine("w1", "aaaa"))
    }

    @Test
    fun `i portabottiglie viaggiano con la cantina condivisa e le caselle si sincronizzano`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w1", "Gaja", "Barbaresco")
        anna.vintage("v1", "w1", 2017)
        anna.dao.upsertCellars(
            listOf(
                CellarEntity("personal", "Casa di Anna", false, "aaaa", anna.now()),
                CellarEntity("shared", "Cantina di coppia", true, "aaaa", anna.now()),
            ),
        )
        anna.dao.upsertMembers(
            listOf(
                CellarMemberEntity("shared:aaaa", "shared", "aaaa", anna.now()),
                CellarMemberEntity("shared:bbbb", "shared", "bbbb", anna.now()),
            ),
        )
        anna.dao.upsertRacks(
            listOf(
                RackEntity("r1", "shared", "Scaffale", 3, 4, createdBy = "aaaa", updatedAt = anna.now()),
                RackEntity("rp", "personal", "Privato", 2, 2, createdBy = "aaaa", updatedAt = anna.now()),
            ),
        )
        anna.dao.upsertMovements(
            listOf(
                CellarMovementEntity("m1", "shared", "v1", 1, MovementReason.ACQUISTO, 0, "aaaa", updatedAt = anna.now(), rackId = "r1", slotRow = 1, slotCol = 2),
            ),
        )
        sync(anna, bruno)
        assertEquals(listOf("r1"), bruno.dao.racks().map { it.id })
        val m = bruno.dao.movements().single()
        assertEquals(listOf("r1", 1, 2), listOf(m.rackId, m.slotRow, m.slotCol))

        // Bruno allarga lo scaffale: la modifica torna ad Anna.
        bruno.dao.upsertRacks(listOf(bruno.dao.racks().single().copy(cols = 6, updatedAt = bruno.now())))
        sync(anna, bruno)
        assertEquals(6, anna.dao.racks().first { it.id == "r1" }.cols)
    }

    @Test
    fun `una cantina personale altrui ricevuta viene ignorata`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        val forged = SyncBundle(
            fromUserId = "bbbb", createdAt = 0,
            cellars = listOf(CellarEntity("x", "Privata di Bruno", false, "bbbb", bruno.now()).toRecord()),
        )
        anna.merge.apply(forged)
        assertTrue(anna.dao.cellars().isEmpty())
    }

    @Test
    fun `i doppioni si uniscono nello stesso modo su entrambi i telefoni`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w-anna", "Bartolo Mascarello", "Barolo", "Barolo DOCG")
        anna.vintage("va16", "w-anna", 2016)
        anna.tasting("ta", "va16", 9)
        bruno.wine("w-bruno", "Bartolo Mascarello", "Barolo", "Barolo DOCG")
        bruno.vintage("vb16", "w-bruno", 2016)
        bruno.vintage("vb18", "w-bruno", 2018)
        bruno.tasting("tb", "vb16", 8)
        bruno.dao.upsertPhotos(listOf(PhotoEntity("p1", "w-bruno", "vb16", PhotoKind.ETICHETTA, SHA, 1, 1, createdBy = "bbbb", updatedAt = bruno.now())))
        sync(anna, bruno)

        val pairs = anna.duplicates.find()
        assertEquals(1, pairs.size)
        assertEquals("w-anna", pairs.single().keep.id.value) // id minore
        anna.duplicates.merge(pairs.single().keep.id, pairs.single().drop.id)
        sync(anna, bruno)

        assertTrue(bruno.duplicates.find().isEmpty())
        assertEquals("w-anna", bruno.dao.winesById(listOf("w-bruno")).single().mergedInto)
        // La bevuta di Bruno sul 2016 è passata all'annata 2016 del vino rimasto, con autore invariato.
        val tb = bruno.dao.tastingsById(listOf("tb")).single()
        assertEquals("va16", tb.vintageId)
        assertEquals("bbbb", tb.authorId)
        assertEquals("w-anna", bruno.dao.vintagesById(listOf("vb18")).single().wineId)
        assertEquals("va16", bruno.dao.photosById(listOf("p1")).single().vintageId)
        assertEquals(anna.snapshot(), bruno.snapshot())
    }

    @Test
    fun `ciò che arriva per un doppione già unito passa al vino rimasto`() = runTest {
        anna.init("Anna"); bruno.init("Bruno")
        anna.wine("w-anna", "Bartolo Mascarello", "Barolo", "Barolo DOCG")
        anna.vintage("va16", "w-anna", 2016)
        bruno.wine("w-bruno", "Bartolo Mascarello", "Barolo", "Barolo DOCG")
        bruno.vintage("vb16", "w-bruno", 2016)
        sync(anna, bruno)
        anna.duplicates.find().single().let { anna.duplicates.merge(it.keep.id, it.drop.id) }

        // Bruno, prima di ricevere l'unione, aggiunge una bevuta e un'annata al suo doppione.
        bruno.tasting("tb", "vb16", 8)
        bruno.vintage("vb20", "w-bruno", 2020)
        sync(anna, bruno)

        assertEquals("va16", anna.dao.tastingsById(listOf("tb")).single().vintageId)
        assertEquals("w-anna", anna.dao.vintagesById(listOf("vb20")).single().wineId)
        sync(anna, bruno)
        assertEquals(anna.snapshot(), bruno.snapshot())
    }

    @Test
    fun `i record non validi vengono scartati`() = runTest {
        anna.init("Anna")
        val forged = SyncBundle(
            fromUserId = "bbbb", createdAt = 0,
            tastings = listOf(TastingEntity("t1", "v1", "bbbb", 0, 99, updatedAt = "1").toRecord()),
            racks = listOf(RackEntity("r1", "c1", "Enorme", 500, 2, createdBy = "bbbb", updatedAt = "1").toRecord()),
            members = listOf(CellarMemberEntity("c1:aaaa", "c1", "bbbb", "1").toRecord()),
        )
        val stats = anna.merge.apply(forged)
        assertEquals(3, stats.rejected)
        assertTrue(anna.dao.tastings().isEmpty())
    }

    @Test
    fun `vini diversi dello stesso produttore non sono doppioni`() {
        val a = WineEntity("1", "Gaja", "Barbaresco", "Barbaresco DOCG", createdBy = "x", updatedAt = "1")
        val b = WineEntity("2", "Gaja", "Sorì Tildìn", "Langhe DOC", createdBy = "x", updatedAt = "1")
        val c = WineEntity("3", "Gaja", "Barbaresco", "", createdBy = "x", updatedAt = "1")
        val pairs = Duplicates.findIn(listOf(a, b, c))
        assertEquals(listOf("1" to "3"), pairs.map { it.keep.id to it.drop.id })
        assertNull(Duplicates.findIn(listOf(a, b)).firstOrNull())
    }
}

/** Pacchetti di versioni precedenti dell'app (sync e backup). */
class LegacyBundleTest {
    @Test
    fun `formato 1, il vecchio tipo diventa colore e tipologia`() {
        val v1 = """
            {"fromUserId":"u1","createdAt":0,"wines":[
                {"id":"w1","producer":"Ca' del Bosco","name":"","type":"BOLLICINE","createdBy":"u1","updatedAt":"1"},
                {"id":"w2","producer":"Florio","name":"","type":"FORTIFICATO","createdBy":"u1","updatedAt":"1"},
                {"id":"w3","producer":"Gaja","name":"","type":"ROSSO","createdBy":"u1","updatedAt":"1"},
                {"id":"w4","producer":"Senza tipo","name":"","createdBy":"u1","updatedAt":"1"}
            ]}
        """.trimIndent()
        val wines = SyncBundle.decode(v1).wines.associateBy { it.id }
        assertEquals(WineColor.BIANCO to WineStyle.SPUMANTE, wines.getValue("w1").let { it.color to it.style })
        assertEquals(WineColor.ROSSO to WineStyle.FERMO, wines.getValue("w2").let { it.color to it.style })
        assertEquals(WineColor.ROSSO to WineStyle.FERMO, wines.getValue("w3").let { it.color to it.style })
        assertEquals(null to null, wines.getValue("w4").let { it.color to it.style })
    }

    @Test
    fun `formato 2 scrive la versione e rilegge colore e tipologia`() {
        val wine = WineRecord("w1", "Bellavista", "", color = WineColor.ROSATO, style = WineStyle.SPUMANTE, createdBy = "u1", updatedAt = "1")
        val bundle = SyncBundle(fromUserId = "u1", createdAt = 0, wines = listOf(wine))
        val text = SyncBundle.json.encodeToString(SyncBundle.serializer(), bundle)
        assertTrue(text, text.contains("\"formatVersion\":2"))
        assertTrue(text, text.contains("\"type\":\"ROSATO\""))
        assertEquals(wine, SyncBundle.fromGzip(bundle.toGzip()).wines.single())
    }
}
