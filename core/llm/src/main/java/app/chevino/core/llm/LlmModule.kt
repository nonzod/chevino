package app.chevino.core.llm

import app.chevino.core.recognition.LabelAiFallback
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class LlmModule {
    @Binds abstract fun aiFallback(impl: VlmLabelFallback): LabelAiFallback
}
