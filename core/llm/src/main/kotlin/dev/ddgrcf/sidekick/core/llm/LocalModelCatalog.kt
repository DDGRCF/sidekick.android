package dev.ddgrcf.sidekick.core.llm

enum class LocalBackendPreference(val key: String, val label: String) {
    AUTO("auto", "自动"),
    GPU("gpu", "GPU"),
    CPU("cpu", "CPU"),
    ;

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
    const val ID_LFM3_1_7B = "lfm3-1.7b"

    val specs: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = ID_MINICPM5_2B,
            displayName = "MiniCPM5-2B (int4)",
            filename = "MiniCPM5-2B_int4.litertlm",
            approxSizeBytes = 1_553_670_064L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/MiniCPM5-2B/resolve/main/MiniCPM5-2B_int4.litertlm?download=true",
            summary = "面壁 2B 端侧主力，中文理解与代码总结精度高（约 1.55 GB）",
            defaultMaxTokens = 4096,
            aliases = listOf("minicpm5-2b", "minicpm5", "MiniCPM5-2B_int4.litertlm"),
            quantization = "int4",
            architecture = "面壁 2B 端侧语言模型",
            repoSlug = "litert-community/MiniCPM5-2B",
        ),
        LocalModelSpec(
            id = ID_LFM3_1_7B,
            displayName = "LFM3-1.7B (mixed int4)",
            filename = "LFM3-1.7B_mixed_int4_ekv4096.litertlm",
            approxSizeBytes = 1_440_000_000L,
            defaultDownloadUrl = "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/resolve/main/LFM3-1.7B_mixed_int4_ekv4096.litertlm?download=true",
            summary = "Liquid AI 1.7B 三混合架构，KV 内存更省、预填充快，适合自动标题与快速汇总（约 1.44 GB）",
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
            architecture = "Liquid AI 1.7B 三混合架构",
            repoSlug = "litert-community/LFM3-1.7B-LiteRT",
        ),
    )

    fun byId(id: String?): LocalModelSpec {
        val norm = id?.trim()?.lowercase().orEmpty()
        if (norm == "flm3" || norm == "flm3-1.7b") return specs[1]
        return specs.firstOrNull { spec ->
            spec.id == norm || spec.aliases.any { it.equals(norm, ignoreCase = true) }
        } ?: specs.first()
    }

    fun matchFilename(name: String): LocalModelSpec? {
        val low = name.trim().lowercase()
        if (!low.endsWith(".litertlm")) return null
        return when {
            low.contains("minicpm5") || low.contains("minicpm") -> specs[0]
            low.contains("lfm3") || low.contains("flm3") -> specs[1]
            else -> null
        }
    }
}
