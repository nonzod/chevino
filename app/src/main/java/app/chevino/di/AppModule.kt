package app.chevino.di

import android.content.Context
import app.chevino.R
import app.chevino.core.data.photo.PhotoEmbedder
import app.chevino.core.domain.AppStrings
import app.chevino.core.recognition.LabelEmbedder
import app.chevino.label.LabelReadingScheduler
import app.chevino.label.LabelReadingWorker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Collega i moduli tra loro senza farli dipendere l'uno dall'altro. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    fun photoEmbedder(embedder: LabelEmbedder): PhotoEmbedder = PhotoEmbedder(embedder::embed)

    @Provides
    fun labelReading(@ApplicationContext context: Context): LabelReadingScheduler =
        LabelReadingScheduler { LabelReadingWorker.start(context) }

    /** Testi che il dominio salva nei dati (nella lingua del telefono). */
    @Provides @Singleton
    fun appStrings(@ApplicationContext context: Context): AppStrings = object : AppStrings {
        override val defaultCellarName: String get() = context.getString(R.string.cellar_default_name)
    }
}
