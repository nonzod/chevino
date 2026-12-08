package app.chevino.core.sync

import app.chevino.core.domain.PeerSync
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {
    @Binds abstract fun peerSync(impl: NearbySync): PeerSync
}
