package app.chevino.core.domain

import app.chevino.core.model.CellarError
import app.chevino.core.model.CellarId
import app.chevino.core.model.Outcome
import app.chevino.core.model.Tasting
import app.chevino.core.model.TastingBottle
import app.chevino.core.model.TastingDraft
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.TastingError
import app.chevino.core.model.TastingId
import app.chevino.core.model.UserId
import app.chevino.core.model.VintageId
import app.chevino.core.model.Wine
import app.chevino.core.model.WineDraft
import app.chevino.core.model.WineError
import app.chevino.core.model.WineId
import app.chevino.core.model.Vintage
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import kotlinx.coroutines.flow.Flow
import java.lang.reflect.Proxy
import java.time.LocalDate

/** Implementa un'interfaccia lanciando un errore per ogni metodo non sovrascritto. */
inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ ->
    throw UnsupportedOperationException("${m.name} non usato in questo test")
} as T

/** Stato in memoria condiviso dai finti repository; la transazione lo ripristina in caso di errore. */
class FakeStore {
    var tastings = mapOf<TastingId, Tasting>()
    /** Bottiglie per (cantina, annata). */
    var stock = mapOf<Pair<CellarId, VintageId>, Int>()
    var takenBy = mapOf<TastingId, TastingBottle>()
    var wines = mapOf<WineId, Wine>()
    var vintages = mapOf<VintageId, Vintage>()

    private class Snapshot(
        val tastings: Map<TastingId, Tasting>,
        val stock: Map<Pair<CellarId, VintageId>, Int>,
        val takenBy: Map<TastingId, TastingBottle>,
        val wines: Map<WineId, Wine>,
        val vintages: Map<VintageId, Vintage>,
    )

    val tx = object : TransactionRunner {
        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            val snap = Snapshot(tastings, stock, takenBy, wines, vintages)
            return try {
                block()
            } catch (e: Throwable) {
                tastings = snap.tastings; stock = snap.stock; takenBy = snap.takenBy; wines = snap.wines; vintages = snap.vintages
                throw e
            }
        }
    }
}

val ME = UserId("me")

class FakeTastings(private val store: FakeStore, private var counter: Int = 0) : TastingRepository by unused() {
    override fun newId() = TastingId("t${++counter}")

    override suspend fun get(id: TastingId) = store.tastings[id]

    override suspend fun save(id: TastingId?, draft: TastingDraft, newId: TastingId?): Outcome<TastingError, TastingId> {
        val tid = id ?: newId ?: newId()
        val existing = store.tastings[tid]
        if (id != null && existing == null) return TastingError.NotFound.asFailure()
        store.tastings = store.tastings + (tid to Tasting(tid, draft.vintageId, ME, draft.date, draft.rating, draft.review, draft.place, draft.descriptorIds))
        return tid.asSuccess()
    }

    override suspend fun delete(id: TastingId): Outcome<TastingError, Tasting> {
        val t = store.tastings[id] ?: return TastingError.NotFound.asFailure()
        store.tastings = store.tastings - id
        return t.asSuccess()
    }

    override fun observeForWine(wineId: WineId): Flow<List<TastingEntry>> = throw UnsupportedOperationException()
}

class FakeCellars(private val store: FakeStore) : CellarRepository by unused() {
    override suspend fun tastingBottle(tastingId: TastingId) = store.takenBy[tastingId]

    override suspend fun setTastingBottle(tastingId: TastingId, vintageId: VintageId, cellarId: CellarId?, date: LocalDate): Outcome<CellarError, Unit> {
        store.takenBy[tastingId]?.let { old ->
            val key = old.cellarId to old.vintageId
            store.stock = store.stock + (key to (store.stock[key] ?: 0) + 1)
            store.takenBy = store.takenBy - tastingId
        }
        if (cellarId != null) {
            val key = cellarId to vintageId
            val n = store.stock[key] ?: 0
            if (n < 1) return CellarError.NotEnoughBottles.asFailure()
            store.stock = store.stock + (key to n - 1)
            store.takenBy = store.takenBy + (tastingId to TastingBottle(cellarId, vintageId))
        }
        return Outcome.success()
    }
}

class FakeWines(private val store: FakeStore, private var counter: Int = 0) : WineRepository by unused() {
    override suspend fun saveWine(id: WineId?, draft: WineDraft): Outcome<WineError, WineId> {
        if (!draft.isValid) return WineError.MissingName.asFailure()
        val wid = id ?: WineId("w${++counter}")
        store.wines = store.wines + (wid to Wine(wid, draft.producer, draft.name, createdBy = ME))
        return wid.asSuccess()
    }

    override suspend fun addVintage(wineId: WineId, year: Int?): Outcome<WineError, VintageId> {
        if (year != null && year !in Vintage.YEARS) return WineError.InvalidYear(year).asFailure()
        val vid = VintageId("v${++counter}")
        store.vintages = store.vintages + (vid to Vintage(vid, wineId, year))
        return vid.asSuccess()
    }
}
