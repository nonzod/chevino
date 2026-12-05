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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ModelState {
    data object NotInstalled : ModelState
    data class Downloading(val bytes: Long, val total: Long, val waitingForNetwork: Boolean) : ModelState
    data object Installed : ModelState
    data class Failed(val reason: String?) : ModelState
}

data class DeviceCheck(val supported: Boolean, val ramBytes: Long, val freeBytes: Long) {
    val enoughRam: Boolean get() = ramBytes >= VlmModel.MIN_RAM_BYTES
    val enoughSpace: Boolean get() = freeBytes >= VlmModel.totalBytes + VlmModel.SPARE_BYTES
}

@Singleton
class ModelManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val work = WorkManager.getInstance(context)
    private val prefs = context.getSharedPreferences("ai_model", Context.MODE_PRIVATE)
    private val refresh = MutableStateFlow(0)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))

    /** L'utente può tenere il modello ma non usarlo in automatico. */
    val enabled: Flow<Boolean> = _enabled

    val state: Flow<ModelState> = combine(work.getWorkInfosForUniqueWorkFlow(WORK), refresh) { infos, _ ->
        val info = infos.firstOrNull()
        when {
            isInstalled() -> ModelState.Installed
            info == null -> ModelState.NotInstalled
            info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ->
                ModelState.Downloading(
                    bytes = info.progress.getLong(ModelDownloadWorker.KEY_BYTES, partialBytes()),
                    total = VlmModel.totalBytes,
                    waitingForNetwork = info.state != WorkInfo.State.RUNNING,
                )
            info.state == WorkInfo.State.FAILED -> ModelState.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR))
            else -> ModelState.NotInstalled
        }
    }

    fun deviceCheck(): DeviceCheck {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val dir = dir(context)
        val already = VlmModel.files.sumOf { File(dir, it.name).takeIf(File::exists)?.length() ?: 0L } + partialBytes()
        return DeviceCheck(
            supported = "arm64-v8a" in Build.SUPPORTED_ABIS,
            ramBytes = mem.totalMem,
            freeBytes = dir.usableSpace + already,
        )
    }

    fun isInstalled(): Boolean = isInstalled(context)

    fun isEnabled(): Boolean = _enabled.value

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    fun download(allowMobileData: Boolean) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf())
            .build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel() {
        work.cancelUniqueWork(WORK)
    }

    fun delete() {
        work.cancelUniqueWork(WORK)
        dir(context).deleteRecursively()
        work.pruneWork()
        refresh.value++
    }

    private fun partialBytes(): Long =
        dir(context).listFiles()?.filter { it.name.endsWith(".part") }?.sumOf { it.length() } ?: 0L

    internal fun modelFile() = File(dir(context), VlmModel.model.name)
    internal fun projectorFile() = File(dir(context), VlmModel.projector.name)

    companion object {
        const val WORK = "ai-model-download"
        private const val KEY_ENABLED = "enabled"

        fun dir(context: Context) = File(context.filesDir, "models/${VlmModel.ID}").apply { mkdirs() }

        /** File completo e verificato: il marcatore .ok si scrive solo dopo il controllo dello sha256. */
        fun isVerified(context: Context, f: ModelFile): Boolean {
            val file = File(dir(context), f.name)
            return file.length() == f.size && File(dir(context), f.name + ".ok").exists()
        }

        fun isInstalled(context: Context) = VlmModel.files.all { isVerified(context, it) }
    }
}
