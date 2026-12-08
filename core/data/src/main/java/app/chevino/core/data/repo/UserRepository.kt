package app.chevino.core.data.repo

import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.UserDao
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.UserRepository
import app.chevino.core.model.User
import app.chevino.core.model.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserRepositoryImpl @Inject constructor(
    private val dao: UserDao,
    private val identity: IdentityRepository,
    private val clock: ChangeClock,
) : UserRepository {
    override fun observeFriends(): Flow<List<User>> = dao.observeFriends().map { list -> list.map { it.toDomain() } }

    override suspend fun get(id: UserId): User? = dao.get(id.value)?.toDomain()

    override suspend fun syncSelf() {
        val me = identity.current() ?: return
        val existing = dao.get(me.userId)
        if (existing?.displayName == me.displayName && existing.isSelf) return
        dao.upsert(UserEntity(me.userId, me.displayName, isSelf = true, updatedAt = clock.next(), lastSyncAt = existing?.lastSyncAt))
    }
}
