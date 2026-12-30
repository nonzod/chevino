package app.chevino.reminder

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.ZonedDateTime

class BackupReminderWorkerTest {
    @Test
    fun `il controllo cade alle 18 e 30, oggi o domani`() {
        fun delay(time: String) = BackupReminderWorker.delayFrom(ZonedDateTime.parse("2026-12-30T$time:00+01:00[Europe/Rome]"))
        assertEquals(Duration.ofMinutes(90), delay("17:00"))
        assertEquals(Duration.ofHours(24), delay("18:30"))
        assertEquals(Duration.ofHours(23), delay("19:30"))
    }
}
