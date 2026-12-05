package app.chevino.core.data.repo

import android.content.Context
import app.chevino.core.data.ChangeClock
import app.chevino.core.data.db.DescriptorDao
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.model.DescriptorKind
import app.chevino.core.model.Ids
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class DescriptorCategory(val key: String, val kind: DescriptorKind, val labelIt: String, val labelEn: String)

@Singleton
class DescriptorRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DescriptorDao,
    private val clock: ChangeClock,
) {
    @Serializable private data class SeedItem(val id: String, val it: String, val en: String)
    @Serializable private data class SeedCategory(val key: String, val kind: DescriptorKind, val it: String, val en: String, val items: List<SeedItem>)
    @Serializable private data class Seed(val version: Int, val categories: List<SeedCategory>)

    private val seed: Seed by lazy {
        val text = context.assets.open("descriptors.json").bufferedReader().use { it.readText() }
        Json.decodeFromString<Seed>(text)
    }

    /** Categorie in ordine di presentazione, più la categoria dei tag personalizzati. */
    val categories: List<DescriptorCategory> by lazy {
        seed.categories.map { DescriptorCategory(it.key, it.kind, it.it, it.en) } +
            DescriptorKind.entries.map { DescriptorCategory(CUSTOM, it, "I miei", "Mine") }
    }

    fun observeAll(): Flow<List<DescriptorEntity>> = dao.observeAll()

    /** Inserisce i descrittori predefiniti mancanti (idempotente). */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val total = seed.categories.sumOf { it.items.size }
        if (dao.countPredefined() >= total) return@withContext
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

    /** Aggiunge un tag personalizzato (la stessa etichetta vale per entrambe le lingue). */
    suspend fun addCustom(kind: DescriptorKind, label: String): DescriptorEntity {
        val clean = label.trim().replace(Regex("\\s+"), " ").take(40)
        require(clean.isNotEmpty())
        val d = DescriptorEntity(
            id = Ids.newId(), kind = kind, category = CUSTOM, labelIt = clean, labelEn = clean,
            predefined = false, createdBy = clock.selfId(), updatedAt = clock.next(),
        )
        dao.upsert(d)
        return d
    }

    companion object {
        const val CUSTOM = "custom"
        const val SYSTEM = "system"
        /** Timestamp fisso dei predefiniti: identici su tutti i telefoni, non generano conflitti. */
        const val SEED_HLC = "000000000000000-00000-seed"
    }
}
