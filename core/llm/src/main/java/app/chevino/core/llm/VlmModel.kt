package app.chevino.core.llm

/** Un file del modello, con dimensione e hash fissati: si scarica sempre esattamente questo. */
data class ModelFile(val name: String, val size: Long, val sha256: String) {
    val url: String get() = "https://huggingface.co/${VlmModel.REPO}/resolve/${VlmModel.REVISION}/$name"
}

/** Qwen3-VL 2B Instruct (Alibaba, licenza Apache 2.0), quantizzato a 4 bit, + proiettore visivo. */
object VlmModel {
    const val ID = "qwen3-vl-2b-instruct-q4km"
    const val DISPLAY_NAME = "Qwen3-VL 2B"
    const val REPO = "Qwen/Qwen3-VL-2B-Instruct-GGUF"
    const val REVISION = "52d6c8ffea26cc873ac5ad116f8631268d7eb503"
    const val LICENSE = "Apache 2.0"

    val model = ModelFile("Qwen3VL-2B-Instruct-Q4_K_M.gguf", 1_107_409_952, "089d75c52f4b7ffc56ba998ffc50aae89fcafc755f9e7208aacca281dca6c2ae")
    val projector = ModelFile("mmproj-Qwen3VL-2B-Instruct-Q8_0.gguf", 445_053_216, "f9a68fabba69c3b81e153367b2c7521030b0fa8bb0de400c9599c8e6725f9c82")
    val files = listOf(model, projector)
    val totalBytes: Long get() = files.sumOf { it.size }

    /** Sotto questa RAM il modello rischia di far chiudere l'app. */
    const val MIN_RAM_BYTES = 5L * 1024 * 1024 * 1024
    /** Spazio libero richiesto oltre al modello. */
    const val SPARE_BYTES = 200L * 1024 * 1024

    const val IMAGE_MAX_TOKENS = 256
    const val CONTEXT = 2048
    const val MAX_OUTPUT_TOKENS = 220
}
