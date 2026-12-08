package app.chevino.core.llm

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val bytes: Long, val total: Long, val waitingForNetwork: Boolean) : ModelState
    data object Installed : ModelState
    data class Failed(val reason: DownloadError) : ModelState
}

/** Perché lo scaricamento del modello si è fermato. Le chiavi sono quelle scritte dal worker. */
enum class DownloadError(internal val key: String) {
    Checksum("checksum"),
    Network("network"),
    Storage("storage"),
    Unknown("unknown"),
    ;

    companion object {
        fun fromKey(key: String?): DownloadError = entries.firstOrNull { it.key == key } ?: if (key == null) Unknown else Network
    }
}

data class DeviceCheck(val supported: Boolean, val ramBytes: Long, val freeBytes: Long) {
    fun enoughRam(v: VlmVariant) = ramBytes >= v.minRamBytes
    fun enoughSpace(v: VlmVariant) = freeBytes >= v.totalBytes + VlmModel.SPARE_BYTES
}

data class VariantStatus(val variant: VlmVariant, val state: ModelState, val active: Boolean)

@Singleton
class ModelManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val work = WorkManager.getInstance(context)
    private val prefs = context.getSharedPreferences("ai_model", Context.MODE_PRIVATE)
    private val refresh = MutableStateFlow(0)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))

    /** L'utente può tenere il modello ma non usarlo in automatico. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** Stato di ogni variante; [VariantStatus.active] = quella usata per il riconoscimento. */
    val variants: Flow<List<VariantStatus>> = combine(
        VlmModel.variants.map { v -> work.getWorkInfosForUniqueWorkFlow(workName(v)) },
    ) { it.toList() }.let { infos ->
        combine(infos, refresh) { all, _ ->
            val active = activeVariant()
            VlmModel.variants.mapIndexed { i, v -> VariantStatus(v, stateOf(v, all[i].firstOrNull()), v == active) }
        }
    }.flowOn(Dispatchers.IO) // controlla i file su disco

    private fun stateOf(v: VlmVariant, info: WorkInfo?): ModelState = when {
        isInstalled(context, v) -> ModelState.Installed
        info == null -> ModelState.NotInstalled
        info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ->
            ModelState.Downloading(
                bytes = info.progress.getLong(ModelDownloadWorker.KEY_BYTES, partialBytes(v)),
                total = v.totalBytes,
                waitingForNetwork = info.state != WorkInfo.State.RUNNING,
            )
        info.state == WorkInfo.State.FAILED -> ModelState.Failed(DownloadError.fromKey(info.outputData.getString(ModelDownloadWorker.KEY_ERROR)))
        else -> ModelState.NotInstalled
    }

    fun deviceCheck(): DeviceCheck {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val root = File(context.filesDir, "models").apply { mkdirs() }
        return DeviceCheck(
            supported = "arm64-v8a" in Build.SUPPORTED_ABIS,
            ramBytes = mem.totalMem,
            freeBytes = root.usableSpace,
        )
    }

    /** La variante in uso: quella scelta se installata, altrimenti la prima installata. */
    /** Bloccante (controlla i file). */
    fun activeVariant(): VlmVariant? {
        val chosen = VlmModel.byId(prefs.getString(KEY_ACTIVE, null))
        if (chosen != null && isInstalled(context, chosen)) return chosen
        return VlmModel.variants.firstOrNull { isInstalled(context, it) }
    }

    fun setActive(v: VlmVariant) {
        prefs.edit().putString(KEY_ACTIVE, v.id).apply()
        refresh.value++
    }

    fun isInstalled(): Boolean = activeVariant() != null

    fun isEnabled(): Boolean = _enabled.value

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    fun download(v: VlmVariant, allowMobileData: Boolean) {
        // Appena scaricata, la nuova variante diventa quella in uso.
        prefs.edit().putString(KEY_ACTIVE, v.id).apply()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf(ModelDownloadWorker.KEY_VARIANT to v.id))
            .build()
        work.enqueueUniqueWork(workName(v), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(v: VlmVariant) {
        work.cancelUniqueWork(workName(v))
    }

    fun delete(v: VlmVariant) {
        work.cancelUniqueWork(workName(v))
        dir(context, v).deleteRecursively()
        work.pruneWork()
        refresh.value++
    }

    private fun partialBytes(v: VlmVariant): Long =
        dir(context, v).listFiles()?.filter { it.name.endsWith(".part") || it.name.endsWith(".gguf") }?.sumOf { it.length() } ?: 0L

    internal fun modelFile(v: VlmVariant) = File(dir(context, v), v.model.name)
    internal fun projectorFile(v: VlmVariant) = File(dir(context, v), v.projector.name)

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_ACTIVE = "active_variant"

        fun workName(v: VlmVariant) = "ai-model-download-${v.id}"

        fun dir(context: Context, v: VlmVariant) = File(context.filesDir, "models/${v.id}").apply { mkdirs() }

        /** File completo e verificato: il marcatore .ok si scrive solo dopo il controllo dello sha256. */
        fun isVerified(context: Context, v: VlmVariant, f: ModelFile): Boolean {
            val file = File(dir(context, v), f.name)
            return file.length() == f.size && File(dir(context, v), f.name + ".ok").exists()
        }

        fun isInstalled(context: Context, v: VlmVariant) = v.files.all { isVerified(context, v, it) }
    }
}
