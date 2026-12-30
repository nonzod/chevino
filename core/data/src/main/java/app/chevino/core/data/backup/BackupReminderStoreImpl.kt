package app.chevino.core.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.chevino.core.domain.BackupReminderDates
import app.chevino.core.domain.BackupReminderStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.reminderStore: DataStore<Preferences> by preferencesDataStore(name = "backup_reminder")

@Singleton
class BackupReminderStoreImpl @Inject constructor(@ApplicationContext private val context: Context) : BackupReminderStore {
    private object Keys {
        val SINCE = longPreferencesKey("since")
        val NOTIFIED_AT = longPreferencesKey("notified_at")
    }

    override suspend fun dates(): BackupReminderDates =
        context.reminderStore.data.first().let { BackupReminderDates(it[Keys.SINCE], it[Keys.NOTIFIED_AT]) }

    override suspend fun restart(now: Long) {
        context.reminderStore.edit { it[Keys.SINCE] = now }
    }

    override suspend fun notified(now: Long) {
        context.reminderStore.edit { it[Keys.NOTIFIED_AT] = now }
    }
}
