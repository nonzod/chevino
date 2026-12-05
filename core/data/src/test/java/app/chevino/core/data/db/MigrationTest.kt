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

    private companion object {
        const val DB = "migration-test"
    }
}
