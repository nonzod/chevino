package app.chevino.core.model

/**
 * Esito di un'operazione che può fallire in modo previsto: o un valore, o un errore di dominio tipizzato.
 *
 * Gli errori attesi (casella occupata, bottiglie finite…) viaggiano come valori, non come eccezioni:
 * il chiamante è costretto a gestirli con un `when` esaustivo. Le eccezioni restano per i guasti veri
 * (disco, database) e per gli errori di programmazione.
 */
sealed interface Outcome<out E, out T> {
    data class Success<out T>(val value: T) : Outcome<Nothing, T>
    data class Failure<out E>(val error: E) : Outcome<E, Nothing>

    companion object {
        fun success(): Outcome<Nothing, Unit> = Success(Unit)
    }
}

fun <T> T.asSuccess(): Outcome<Nothing, T> = Outcome.Success(this)
fun <E> E.asFailure(): Outcome<E, Nothing> = Outcome.Failure(this)

inline fun <E, T, R> Outcome<E, T>.map(transform: (T) -> R): Outcome<E, R> = when (this) {
    is Outcome.Success -> Outcome.Success(transform(value))
    is Outcome.Failure -> this
}

inline fun <E, T, R> Outcome<E, T>.flatMap(transform: (T) -> Outcome<E, R>): Outcome<E, R> = when (this) {
    is Outcome.Success -> transform(value)
    is Outcome.Failure -> this
}

inline fun <E, T, R> Outcome<E, T>.fold(onFailure: (E) -> R, onSuccess: (T) -> R): R = when (this) {
    is Outcome.Success -> onSuccess(value)
    is Outcome.Failure -> onFailure(error)
}

inline fun <E, T> Outcome<E, T>.onSuccess(action: (T) -> Unit): Outcome<E, T> = also { if (it is Outcome.Success) action(it.value) }
inline fun <E, T> Outcome<E, T>.onFailure(action: (E) -> Unit): Outcome<E, T> = also { if (it is Outcome.Failure) action(it.error) }

fun <E, T> Outcome<E, T>.getOrNull(): T? = (this as? Outcome.Success)?.value
fun <E, T> Outcome<E, T>.errorOrNull(): E? = (this as? Outcome.Failure)?.error
