package dev.ddgrcf.sidekick.core.llm

enum class LocalBackendPreference(val key: String, private val chineseLabel: String) {
    AUTO("auto", "自动"),
    GPU("gpu", "GPU"),
    CPU("cpu", "CPU"),
    ;

    val label: String get() = if (this == AUTO && java.util.Locale.getDefault().language != "zh") "Auto" else chineseLabel

    companion object {
        fun fromKey(key: String?): LocalBackendPreference =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: AUTO
    }
}

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val filename: String,
    val approxSizeBytes: Long,
    val defaultDownloadUrl: String,
    val summary: String,
    val defaultMaxTokens: Int = 4096,
    val maxSupportedTokens: Int = defaultMaxTokens,
    val preferCpuInAuto: Boolean = false,
    val resetEnginePerConversation: Boolean = false,
    val aliases: List<String> = emptyList(),
    val quantization: String = "int4",
    val architecture: String = "",
    val repoSlug: String = "",
) {
    fun mirrorDownloadUrl(): String =
        defaultDownloadUrl.replace("https://huggingface.co/", "https://hf-mirror.com/")
}

object LocalModelCatalog {
    const val ID_MINICPM5_2B = "minicpm5-2b"
    const val ID_QWEN3_5_2B = "qwen3.5-2b"
    const val ID_LFM3_1_7B = "lfm3-1.7b"
    const val ID_QWEN3_1_7B = "qwen3-1.7b"

    val CONTEXT_LENGTH_OPTIONS: List<Pair<Int, String>> get() = listOf(
        0 to (if (java.util.Locale.getDefault().language == "zh") "自动" else "Auto"),
        2048 to "2K",
        4096 to "4K",
        8192 to "8K",
    )

    private val ekvTagRe = Regex("ekv(\\d+)", RegexOption.IGNORE_CASE)

    fun normalizeRequestedMaxTokens(tokens: Int): Int =
        if (tokens in setOf(0, 2048, 4096, 8192)) tokens else 0

    fun resolveEffectiveMaxTokens(
        spec: LocalModelSpec,
        requestedMaxTokens: Int,
        modelFileName: String = spec.filename,
    ): Int {
        val base = if (requestedMaxTokens <= 0) {
            spec.defaultMaxTokens
        } else {
            requestedMaxTokens.coerceIn(1024, 8192)
        }
        val ekvCap = ekvTagRe.find(modelFileName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (ekvCap != null && ekvCap > 0) minOf(base, ekvCap) else base
    }

    val specs: List<LocalModelSpec> get() = listOf(
        LocalModelSpec(
            id = ID_MINICPM5_2B,
            displayName = "MiniCPM5-2B (int4)",
            filename = "MiniCPM5-2B_int4.litertlm",
            approxSizeBytes = 1_553_670_064L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/MiniCPM5-2B/resolve/main/MiniCPM5-2B_int4.litertlm?download=true",
            summary = (if (java.util.Locale.getDefault().language == "zh") "面壁 2B 端侧主力，中文理解与代码总结精度高（约 1.55 GB）" else "MiniCPM 2B flagship on-device model with strong Chinese comprehension and code summarization (about 1.55 GB)"),
            defaultMaxTokens = 4096,
            aliases = listOf("minicpm5-2b", "minicpm5", "MiniCPM5-2B_int4.litertlm"),
            quantization = "int4",
            architecture = (if (java.util.Locale.getDefault().language == "zh") "面壁 2B 端侧语言模型" else "MiniCPM 2B on-device language model"),
            repoSlug = "litert-community/MiniCPM5-2B",
        ),
        LocalModelSpec(
            id = ID_QWEN3_5_2B,
            displayName = "Qwen3.5-2B (int8)",
            filename = "Qwen3.5-2B_int8.litertlm",
            approxSizeBytes = 2_119_843_840L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B_int8.litertlm?download=true",
            summary = (if (java.util.Locale.getDefault().language == "zh") "阿里 Qwen3.5 2.3B 混合线性注意力，int8 精度更高，中文归纳与多步理解更强（约 1.97 GB，自动模式优先 CPU）" else "Alibaba Qwen3.5 2.3B hybrid linear attention, with higher int8 precision and stronger Chinese summarization and multi-step understanding (about 1.97 GB; Auto mode prefers CPU)"),
            defaultMaxTokens = 4096,
            maxSupportedTokens = 4096,
            preferCpuInAuto = true,
            resetEnginePerConversation = true,
            aliases = listOf(
                "qwen3.5-2b",
                "qwen35-2b",
                "qwen3.5",
                "qwen35",
                "Qwen3.5-2B_int8.litertlm",
            ),
            quantization = "int8 dynamic (GatedDeltaNet gates fp32)",
            architecture = (if (java.util.Locale.getDefault().language == "zh") "Qwen3.5 2.3B 混合线性注意力" else "Qwen3.5 2.3B hybrid linear attention"),
            repoSlug = "litert-community/Qwen3.5-2B",
        ),
        LocalModelSpec(
            id = ID_LFM3_1_7B,
            displayName = "LFM3-1.7B (mixed int4)",
            filename = "LFM3-1.7B_mixed_int4_ekv4096.litertlm",
            approxSizeBytes = 1_440_000_000L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/resolve/main/LFM3-1.7B_mixed_int4_ekv4096.litertlm?download=true",
            summary = (if (java.util.Locale.getDefault().language == "zh") "Liquid AI 1.7B 三混合架构，KV 内存更省、预填充快，适合自动标题与快速汇总（约 1.44 GB）" else "Liquid AI 1.7B triple-hybrid architecture with lower KV memory use and fast prefill, suited to automatic titles and quick summaries (about 1.44 GB)"),
            defaultMaxTokens = 4096,
            aliases = listOf(
                "lfm3-1.7b",
                "flm3-1.7b",
                "lfm3",
                "flm3",
                "LFM3-1.7B_mixed_int4_ekv4096.litertlm",
                "LFM3-1.7B_int4.litertlm",
            ),
            quantization = "mixed int4 / int8",
            architecture = (if (java.util.Locale.getDefault().language == "zh") "Liquid AI 1.7B 三混合架构" else "Liquid AI 1.7B triple-hybrid architecture"),
            repoSlug = "litert-community/LFM3-1.7B-LiteRT",
        ),
        LocalModelSpec(
            id = ID_QWEN3_1_7B,
            displayName = "Qwen3-1.7B (int4)",
            filename = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            approxSizeBytes = 977_184_032L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm?download=true",
            summary = (if (java.util.Locale.getDefault().language == "zh") "阿里 Qwen3 1.7B 动态 int4，中文理解与工具调用均衡，体积最小（约 0.93 GB）" else "Alibaba Qwen3 1.7B dynamic int4, balancing Chinese comprehension and tool use in the smallest package (about 0.93 GB)"),
            defaultMaxTokens = 4096,
            aliases = listOf(
                "qwen3-1.7b",
                "qwen3_1.7b",
                "qwen3",
                "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            ),
            quantization = "dynamic int4 (block-32)",
            architecture = (if (java.util.Locale.getDefault().language == "zh") "Qwen3 1.7B 稠密 Transformer" else "Qwen3 1.7B dense Transformer"),
            repoSlug = "litert-community/Qwen3-1.7B",
        ),
    )

    fun byId(id: String?): LocalModelSpec {
        val norm = id?.trim()?.lowercase().orEmpty()
        if (norm == "flm3" || norm == "flm3-1.7b") return specs.first { it.id == ID_LFM3_1_7B }
        return specs.firstOrNull { spec ->
            spec.id == norm || spec.aliases.any { it.equals(norm, ignoreCase = true) }
        } ?: specs.first()
    }

    fun matchFilename(name: String): LocalModelSpec? {
        val low = name.trim().lowercase()
        if (!low.endsWith(".litertlm")) return null
        return when {
            !low.contains("-vl") &&
                !low.contains("_vl") &&
                (low.contains("qwen3.5-2b") || low.contains("qwen35-2b") || low.contains("qwen35_2b")) ->
                byId(ID_QWEN3_5_2B)
            low.contains("minicpm5") || low.contains("minicpm") -> byId(ID_MINICPM5_2B)
            low.contains("lfm3") || low.contains("flm3") -> byId(ID_LFM3_1_7B)
            // Only the int4 `Qwen3-1.7B_*` artifact: the int8 `Qwen3_1.7B.litertlm`
            // file must not be picked up under an int4 spec.
            low.contains("qwen3-1.7b") -> byId(ID_QWEN3_1_7B)
            else -> null
        }
    }
}
