package app.chevino.core.data.sync

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.SyncDao
import app.chevino.core.data.db.UserEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Dati degli amici toccati da una sessione di sync. */
@Singleton
class SyncPeers @Inject constructor(
    private val dao: SyncDao,
    private val clock: ChangeClock,
) {
    /** Registra (o aggiorna il nome di) un amico appena conosciuto. */
    suspend fun rememberFriend(userId: String, name: String) {
        if (userId.isBlank()) return
        val existing = dao.usersById(listOf(userId)).firstOrNull()
        if (existing?.isSelf == true) return
        if (existing == null || existing.displayName != name) {
            dao.upsertUsers(listOf(UserEntity(userId, name, false, clock.next(), existing?.lastSyncAt)))
        }
    }

    suspend fun markSynced(userId: String, at: Long = System.currentTimeMillis()) = dao.markSynced(userId, at)
}
