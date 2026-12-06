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

    private companion object {
        const val DB = "migration-test"
    }
}
