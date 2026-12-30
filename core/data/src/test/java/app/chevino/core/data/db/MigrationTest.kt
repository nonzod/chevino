package app.chevino.core.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Verifica che gli aggiornamenti dell'app non perdano i dati già inseriti. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ChevinoDatabase::class.java)

    @Test
    fun `migrazione 1 a 2 conserva i vini e crea le tabelle della cantina`() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO wines (id, producer, name, denomination, region, country, type, grapes, notes, mergedInto, createdBy, updatedAt, deleted) " +
                    "VALUES ('w1', 'Gaja', 'Barbaresco', '', '', '', 'ROSSO', '', '', NULL, 'u1', '1', 0)",
            )
        }
        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            db.query("SELECT name FROM wines WHERE id = 'w1'").use { c ->
                c.moveToFirst()
                assertEquals("Barbaresco", c.getString(0))
            }
            db.query("SELECT COUNT(*) FROM cellar_movements").use { c ->
                c.moveToFirst()
                assertEquals(0, c.getInt(0))
            }
        }
    }

    @Test
    fun `migrazione 2 a 3 aggiunge la data dell'ultimo sync agli utenti`() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL("INSERT INTO users (id, displayName, isSelf, updatedAt) VALUES ('u1', 'Anna', 1, '1')")
        }
        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT displayName, lastSyncAt FROM users WHERE id = 'u1'").use { c ->
                c.moveToFirst()
                assertEquals("Anna", c.getString(0))
                assertEquals(true, c.isNull(1))
            }
        }
    }

    @Test
    fun `migrazione 3 a 4 aggiunge prezzo e posizione ai movimenti senza toccare quelli esistenti`() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO cellar_movements (id, cellarId, vintageId, delta, reason, date, authorId, note, tastingId, updatedAt, deleted) " +
                    "VALUES ('m1', 'c1', 'v1', 3, 'ACQUISTO', 0, 'u1', '', NULL, '1', 0)",
            )
        }
        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            db.query("SELECT delta, unitPriceCents, location FROM cellar_movements WHERE id = 'm1'").use { c ->
                c.moveToFirst()
                assertEquals(3, c.getInt(0))
                assertEquals(true, c.isNull(1))
                assertEquals(true, c.isNull(2))
            }
        }
    }

    @Test
    fun `migrazione 4 a 5 divide il tipo in colore e tipologia`() {
        helper.createDatabase(DB, 4).use { db ->
            for ((id, type) in listOf("w1" to "'BOLLICINE'", "w2" to "'ROSATO'", "w3" to "'DOLCE'", "w4" to "NULL")) {
                db.execSQL(
                    "INSERT INTO wines (id, producer, name, denomination, region, country, type, grapes, notes, mergedInto, createdBy, updatedAt, deleted) " +
                        "VALUES ('$id', 'P', '', '', '', '', $type, '', '', NULL, 'u1', '1', 0)",
                )
            }
        }
        helper.runMigrationsAndValidate(DB, 5, true).use { db ->
            db.query("SELECT id, type, style, updatedAt FROM wines ORDER BY id").use { c ->
                val rows = buildList { while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
                assertEquals(
                    listOf(
                        listOf("w1", "BIANCO", "SPUMANTE", "1"),
                        listOf("w2", "ROSATO", "FERMO", "1"),
                        listOf("w3", "BIANCO", "FERMO", "1"),
                        listOf("w4", null, null, "1"),
                    ),
                    rows,
                )
            }
        }
    }

    @Test
    fun `migrazione 5 a 6 aggiunge i portabottiglie e le caselle ai movimenti`() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL(
                "INSERT INTO cellar_movements (id, cellarId, vintageId, delta, reason, date, authorId, note, tastingId, updatedAt, deleted, unitPriceCents, location) " +
                    "VALUES ('m1', 'c1', 'v1', 2, 'ACQUISTO', 0, 'u1', '', NULL, '1', 0, NULL, NULL)",
            )
        }
        helper.runMigrationsAndValidate(DB, 6, true).use { db ->
            db.query("SELECT delta, rackId, slotRow, slotCol FROM cellar_movements WHERE id = 'm1'").use { c ->
                c.moveToFirst()
                assertEquals(2, c.getInt(0))
                assertEquals(true, c.isNull(1) && c.isNull(2) && c.isNull(3))
            }
            db.query("SELECT COUNT(*) FROM racks").use { c ->
                c.moveToFirst()
                assertEquals(0, c.getInt(0))
            }
        }
    }

    @Test
    fun `migrazione 6 a 7 aggiunge la coda delle letture e conserva i vini`() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL(
                "INSERT INTO wines (id, producer, name, denomination, region, country, type, style, grapes, notes, mergedInto, createdBy, updatedAt, deleted) " +
                    "VALUES ('w1', 'Gaja', 'Barbaresco', '', '', '', 'ROSSO', 'FERMO', '', '', NULL, 'u1', '1', 0)",
            )
        }
        helper.runMigrationsAndValidate(DB, 7, true).use { db ->
            db.query("SELECT (SELECT COUNT(*) FROM wines), (SELECT COUNT(*) FROM label_reviews)").use { c ->
                c.moveToFirst()
                assertEquals(1 to 0, c.getInt(0) to c.getInt(1))
            }
        }
    }

    private companion object {
        const val DB = "migration-test"
    }
}
