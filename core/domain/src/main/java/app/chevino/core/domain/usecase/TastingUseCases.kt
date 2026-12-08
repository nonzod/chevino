package app.chevino.core.domain.usecase

import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.TastingRepository
import app.chevino.core.domain.TransactionRunner
import app.chevino.core.model.CellarId
import app.chevino.core.model.DomainError
import app.chevino.core.model.Outcome
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingId
import javax.inject.Inject

/** Annullamento della transazione con un errore di dominio come motivo. */
private class Abort(val error: DomainError) : Exception(null, null, false, false)

/** Esegue [block] in transazione; un [Outcome.Failure] restituito da [step] annulla tutto. */
internal suspend fun <T> TransactionRunner.atomically(block: suspend AtomicScope.() -> T): Outcome<DomainError, T> = try {
    Outcome.Success(inTransaction { AtomicScope.block() })
} catch (a: Abort) {
    Outcome.Failure(a.error)
}

internal object AtomicScope {
    /** Il valore se riuscito; altrimenti annulla la transazione. */
    fun <T> Outcome<DomainError, T>.orAbort(): T = when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> throw Abort(error)
    }
}

/**
 * Salva una bevuta e, se richiesto, toglie la bottiglia da [bottleCellar] — tutto o niente.
 *
 * Se le bottiglie sono finite nel frattempo (es. dopo un sync) non si salva nulla e torna
 * [app.chevino.core.model.CellarError.NotEnoughBottles]: l'utente può riprovare senza bottiglia
 * e la bevuta non viene duplicata.
 */
class SaveTasting @Inject constructor(
    private val tastings: TastingRepository,
    private val cellars: CellarRepository,
    private val tx: TransactionRunner,
) {
    /** [id]: bevuta da modificare, o null per una nuova (che riceve [newId], se dato). */
    suspend operator fun invoke(
        id: TastingId?,
        draft: TastingDraft,
        bottleCellar: CellarId?,
        newId: TastingId? = null,
    ): Outcome<DomainError, TastingId> = tx.atomically {
        val saved = tastings.save(id, draft, newId).orAbort()
        cellars.setTastingBottle(saved, draft.vintageId, bottleCellar, draft.date).orAbort()
        saved
    }
}

/** Elimina una bevuta propria e rimette in cantina la bottiglia che aveva tolto. */
class DeleteTasting @Inject constructor(
    private val tastings: TastingRepository,
    private val cellars: CellarRepository,
    private val tx: TransactionRunner,
) {
    suspend operator fun invoke(id: TastingId): Outcome<DomainError, Unit> = tx.atomically {
        val t = tastings.delete(id).orAbort()
        cellars.setTastingBottle(t.id, t.vintageId, null, t.date).orAbort()
    }
}

/** Cantine da cui si può prendere una bottiglia: la prima scelta valida, altrimenti la prima disponibile. */
fun chooseBottleCellar(take: Boolean, preferred: CellarId?, available: List<CellarId>): CellarId? =
    if (!take) null else available.firstOrNull { it == preferred } ?: available.firstOrNull()

