package app.chevino.core.common

import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Dispatcher per l'I/O bloccante (file, rete, flussi di byte). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher

/** Dispatcher per il calcolo (immagini, modelli, statistiche). */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DefaultDispatcher

/**
 * Scope che vive quanto l'app: per il lavoro che non deve fermarsi quando si chiude una schermata
 * (ripristino di un backup, impronte delle foto, sessione di sync). Un errore in una coroutine
 * non cancella le altre (SupervisorJob) e viene registrato invece di chiudere l'app.
 */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object CoroutinesModule {
    @Provides @IoDispatcher fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides @DefaultDispatcher fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides @Singleton @ApplicationScope
    fun applicationScope(@DefaultDispatcher dispatcher: CoroutineDispatcher): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatcher + loggingHandler("ChevinoApp"))
}

/** Gestore che registra gli errori non gestiti di uno scope di lunga vita. */
fun loggingHandler(tag: String) = CoroutineExceptionHandler { _, e -> Log.e(tag, "errore non gestito", e) }

/**
 * Come [runCatching], ma non intercetta la cancellazione: una coroutine cancellata deve fermarsi,
 * non proseguire come se l'operazione fosse semplicemente fallita.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
