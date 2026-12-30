package app.chevino.core.llm

import android.content.Context
import android.util.Log

/** Accesso JNI a llama.cpp. Tutte le chiamate sono bloccanti: usarle da un thread di lavoro. */
internal object LlmNative {
    @Volatile private var initialized = false
    @Volatile var loadError: Throwable? = null
        private set

    /** Carica le librerie native; false se il telefono non è supportato (es. non ARM64). */
    @Synchronized
    fun ensureInit(context: Context): Boolean {
        if (initialized) return true
        if (loadError != null) return false
        return try {
            System.loadLibrary("chevino_llm")
            val dir = context.applicationInfo.nativeLibraryDir
            nativeInit(dir)
            val devices = nativeDeviceCount()
            check(devices > 0) { "nessun modulo CPU di llama.cpp in $dir" }
            Log.i(TAG, "llama.cpp pronto: $devices dispositivi")
            initialized = true
            true
        } catch (t: Throwable) {
            Log.e(TAG, "AI non disponibile", t)
            loadError = t
            false
        }
    }

    val marker: String get() = nativeMarker()

    external fun nativeInit(libDir: String)
    external fun nativeLoad(modelPath: String, mmprojPath: String, nThreads: Int, nCtx: Int, imageMaxTokens: Int): Long
    external fun nativeGenerate(handle: Long, rgb: ByteArray, width: Int, height: Int, prompt: String, maxTokens: Int, prefixPath: String): ByteArray?
    external fun nativeCancel(handle: Long)
    external fun nativeFree(handle: Long)
    private external fun nativeMarker(): String
    private external fun nativeDeviceCount(): Int

    private const val TAG = "ChevinoLlm"
}
