package app.chevino.core.llm

/** Un file del modello, con dimensione e hash fissati: si scarica sempre esattamente questo. */
data class ModelFile(val name: String, val size: Long, val sha256: String)

/** Una variante del modello visivo: file, revisione fissata e requisiti. */
data class VlmVariant(
    val id: String,
    val displayName: String,
    val repo: String,
    val revision: String,
    val model: ModelFile,
    val projector: ModelFile,
    /** RAM totale minima consigliata (byte, come riportata da Android). */
    val minRamBytes: Long,
    /** Secondi per etichetta misurati su un Pixel 8a, caricamento compreso (la prima volta circa 20-40 in più). */
    val typicalSeconds: IntRange,
) {
    val files: List<ModelFile> get() = listOf(model, projector)
    val totalBytes: Long get() = files.sumOf { it.size }
    fun url(f: ModelFile) = "https://huggingface.co/$repo/resolve/$revision/${f.name}"
}

/** Qwen3-VL Instruct (Alibaba, licenza Apache 2.0), quantizzato a 4 bit, + proiettore visivo Q8. */
object VlmModel {
    const val LICENSE = "Apache 2.0"

    val QWEN3_VL_2B = VlmVariant(
        id = "qwen3-vl-2b-instruct-q4km",
        displayName = "Qwen3-VL 2B",
        repo = "Qwen/Qwen3-VL-2B-Instruct-GGUF",
        revision = "52d6c8ffea26cc873ac5ad116f8631268d7eb503",
        model = ModelFile("Qwen3VL-2B-Instruct-Q4_K_M.gguf", 1_107_409_952, "089d75c52f4b7ffc56ba998ffc50aae89fcafc755f9e7208aacca281dca6c2ae"),
        projector = ModelFile("mmproj-Qwen3VL-2B-Instruct-Q8_0.gguf", 445_053_216, "f9a68fabba69c3b81e153367b2c7521030b0fa8bb0de400c9599c8e6725f9c82"),
        minRamBytes = 5L * 1024 * 1024 * 1024,
        typicalSeconds = 40..60,
    )

    val QWEN3_VL_4B = VlmVariant(
        id = "qwen3-vl-4b-instruct-q4km",
        displayName = "Qwen3-VL 4B",
        repo = "Qwen/Qwen3-VL-4B-Instruct-GGUF",
        revision = "1cd86afb9a95c410a6038ab3b40d8b578c892266",
        model = ModelFile("Qwen3VL-4B-Instruct-Q4_K_M.gguf", 2_497_281_664, "66358cb18bb6b3b1b6675aa412c7a88ef01d228f481184d13668e5201c730a0a"),
        projector = ModelFile("mmproj-Qwen3VL-4B-Instruct-Q8_0.gguf", 453_974_304, "30ba2c7dd3127a4561b6cba9d13d0f711c91bdb38742e2f56d73c8cb596bd06d"),
        // I telefoni da 8 GB riportano ~7,3-7,7 GB totali.
        minRamBytes = 7_000_000_000,
        typicalSeconds = 110..130,
    )

    val variants = listOf(QWEN3_VL_2B, QWEN3_VL_4B)
    fun byId(id: String?) = variants.firstOrNull { it.id == id }

    /** Spazio libero richiesto oltre al modello. */
    const val SPARE_BYTES = 200L * 1024 * 1024
    const val IMAGE_MAX_TOKENS = 256
    const val CONTEXT = 2560
    const val MAX_OUTPUT_TOKENS = 260
}
