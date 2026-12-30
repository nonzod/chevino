package app.chevino.core.domain

import app.chevino.core.domain.BackupReminder.Companion.MONTH
import app.chevino.core.model.UserId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupReminderTest {
    private val store = object : BackupReminderStore {
        var value = BackupReminderDates()
        override suspend fun dates() = value
        override suspend fun restart(now: Long) { value = value.copy(since = now) }
        override suspend fun notified(now: Long) { value = value.copy(notifiedAt = now) }
    }
    private val list = MutableStateFlow(listOf(WineSummary(Wine(WineId("w"), "Gaja", "", createdBy = UserId("me")), 0, null, null, null)))
    private val wines = object : WineRepository by unused() {
        override fun observeSummaries(query: String): Flow<List<WineSummary>> = list
    }
    private val reminder = BackupReminder(store, wines)
    private val t0 = 1_000_000L

    @Test
    fun `il mese parte dal primo controllo e ricomincia dopo un backup o un rinvio`() = runTest {
        assertFalse(reminder.isDue(t0))
        assertFalse(reminder.isDue(t0 + MONTH - 1))
        assertTrue(reminder.isDue(t0 + MONTH))
        reminder.snooze(t0 + MONTH)
        assertFalse(reminder.isDue(t0 + MONTH + 1))
        assertTrue(reminder.isDue(t0 + 2 * MONTH))
    }

    @Test
    fun `una notifica al mese, e il messaggio in app resta`() = runTest {
        reminder.isDue(t0)
        val due = t0 + MONTH
        assertTrue(reminder.shouldNotify(due))
        reminder.notified(due)
        assertFalse(reminder.shouldNotify(due + 1))
        assertTrue(reminder.isDue(due + 1))
        assertTrue(reminder.shouldNotify(due + MONTH))
    }

    @Test
    fun `senza vini non c'è niente da ricordare`() = runTest {
        reminder.isDue(t0)
        list.value = emptyList()
        assertFalse(reminder.isDue(t0 + MONTH))
        assertFalse(reminder.shouldNotify(t0 + MONTH))
    }

    @Test
    fun `con la data del telefono riportata indietro si ricomincia a contare`() = runTest {
        reminder.isDue(t0 + 10 * MONTH)
        assertFalse(reminder.isDue(t0))
        assertTrue(reminder.isDue(t0 + MONTH))
    }
}
