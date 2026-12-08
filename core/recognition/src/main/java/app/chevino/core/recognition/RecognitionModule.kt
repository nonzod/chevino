package app.chevino.core.recognition

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Il LabelAiFallback reale è fornito dal modulo :core:llm. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RecognitionModule {
    @Binds abstract fun reader(impl: LabelRecognizer): WineLabelReader
}
