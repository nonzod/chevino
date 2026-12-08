package app.chevino.core.data.repo

import android.content.Context
import app.chevino.core.common.IoDispatcher
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.DescriptorDao
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.toDomain
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.model.Descriptor
import app.chevino.core.model.DescriptorCategory
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.Ids
import app.chevino.core.model.TextNorm
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DescriptorRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DescriptorDao,
    private val clock: ChangeClock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DescriptorRepository {
    @Serializable private data class SeedItem(val id: String, val it: String, val en: String)
    @Serializable private data class SeedCategory(val key: String, val kind: DescriptorKind, val it: String, val en: String, val items: List<SeedItem>)
    @Serializable private data class Seed(val version: Int, val categories: List<SeedCategory>)

    /** Letto una volta sola dagli asset (vedi [seed]: sempre fuori dal main). */
    private val seedData: Seed by lazy {
        val text = context.assets.open(SEED_ASSET).bufferedReader().use { it.readText() }
        Json.decodeFromString<Seed>(text)
    }

    private suspend fun seed(): Seed = withContext(io) { seedData }

    override suspend fun categories(): List<DescriptorCategory> =
        seed().categories.map { DescriptorCategory(it.key, it.kind, it.it, it.en) } +
            DescriptorKind.entries.map { DescriptorCategory(Descriptor.CUSTOM_CATEGORY, it, CUSTOM_IT, CUSTOM_EN) }

    override fun observeAll(): Flow<List<Descriptor>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun ensureSeeded() {
        val seed = seed()
        val total = seed.categories.sumOf { it.items.size }
        if (dao.countPredefined() >= total) return
        val items = seed.categories.flatMap { c ->
            c.items.map {
                DescriptorEntity(
                    id = it.id, kind = c.kind, category = c.key, labelIt = it.it, labelEn = it.en,
                    predefined = true, createdBy = SYSTEM, updatedAt = SEED_HLC,
                )
            }
        }
        dao.insertIfMissing(items)
    }

    /** La stessa etichetta vale per entrambe le lingue. */
    override suspend fun addCustom(kind: DescriptorKind, label: String): Descriptor? {
        val clean = TextNorm.collapseSpaces(label).take(Descriptor.MAX_LABEL)
        if (clean.isEmpty()) return null
        val d = DescriptorEntity(
            id = Ids.newId(), kind = kind, category = Descriptor.CUSTOM_CATEGORY, labelIt = clean, labelEn = clean,
            predefined = false, createdBy = clock.selfId(), updatedAt = clock.next(),
        )
        dao.upsert(d)
        return d.toDomain()
    }

    private companion object {
        const val SEED_ASSET = "descriptors.json"
        const val SYSTEM = "system"
        const val CUSTOM_IT = "I miei"
        const val CUSTOM_EN = "Mine"

        /** Timestamp fisso dei predefiniti: identici su tutti i telefoni, non generano conflitti. */
        const val SEED_HLC = "000000000000000-00000-seed"
    }
}
