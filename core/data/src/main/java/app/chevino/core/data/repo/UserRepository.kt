package app.chevino.core.data.repo

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.UserDao
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.identity.IdentityRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserRepository @Inject constructor(
    private val dao: UserDao,
    private val identity: IdentityRepository,
    private val clock: ChangeClock,
) {
    /** Allinea la riga "self" della tabella utenti con l'identità (serve per mostrare gli autori). */
    suspend fun syncSelf() {
        val me = identity.current() ?: return
        val existing = dao.get(me.userId)
        if (existing?.displayName == me.displayName && existing.isSelf) return
        dao.upsert(UserEntity(me.userId, me.displayName, isSelf = true, updatedAt = clock.next()))
    }
}
