package app.chevino.di

import app.chevino.core.data.search.PhotoEmbedder
import app.chevino.core.recognition.LabelEmbedder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Collega i moduli tra loro senza farli dipendere l'uno dall'altro. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    fun photoEmbedder(embedder: LabelEmbedder): PhotoEmbedder = PhotoEmbedder { file -> embedder.embed(file) }
}
