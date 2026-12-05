package app.chevino.core.recognition

import android.net.Uri
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RecognitionModule {
    /** Finché il modello AI non è integrato, il ripiego non è disponibile. */
    @Provides @Singleton
    fun aiFallback(): LabelAiFallback = object : LabelAiFallback {
        override fun isAvailable() = false
        override suspend fun recognize(photo: Uri, ocrText: String): LabelGuess? = null
    }
}
