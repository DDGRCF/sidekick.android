package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalModelCatalogTest {
    @Test
    fun resolvesAliasesIncludingFlm3TypoAndFilenames() {
        assertEquals(LocalModelCatalog.ID_MINICPM5_2B, LocalModelCatalog.byId("minicpm5-2b").id)
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, LocalModelCatalog.byId("flm3").id)
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, LocalModelCatalog.byId("LFM3-1.7B").id)

        assertEquals(LocalModelCatalog.ID_MINICPM5_2B, LocalModelCatalog.matchFilename("MiniCPM5-2B_int4.litertlm")?.id)
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, LocalModelCatalog.matchFilename("LFM3-1.7B_mixed_int4_ekv4096.litertlm")?.id)
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, LocalModelCatalog.matchFilename("LFM3-1.7B_int4.litertlm")?.id)
        assertNull(LocalModelCatalog.matchFilename("readme.txt"))
        val lfm = LocalModelCatalog.byId(LocalModelCatalog.ID_LFM3_1_7B)
        assertEquals(
            "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/resolve/main/LFM3-1.7B_mixed_int4_ekv4096.litertlm?download=true",
            lfm.defaultDownloadUrl,
        )
        assertEquals(
            "https://hf-mirror.com/litert-community/LFM3-1.7B-LiteRT/resolve/main/LFM3-1.7B_mixed_int4_ekv4096.litertlm?download=true",
            lfm.mirrorDownloadUrl(),
        )
    }

    @Test
    fun resolvesQwen3SpecAliasesFilenamesAndDownloadUrls() {
        assertEquals(LocalModelCatalog.ID_QWEN3_1_7B, LocalModelCatalog.byId("qwen3-1.7b").id)
        assertEquals(
            LocalModelCatalog.ID_QWEN3_1_7B,
            LocalModelCatalog.byId("Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm").id,
        )

        assertEquals(
            LocalModelCatalog.ID_QWEN3_1_7B,
            LocalModelCatalog.matchFilename("Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm")?.id,
        )
        assertNull(LocalModelCatalog.matchFilename("Qwen3_1.7B.litertlm"))
        assertNull(LocalModelCatalog.matchFilename("Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"))

        val qwen = LocalModelCatalog.byId(LocalModelCatalog.ID_QWEN3_1_7B)
        assertEquals("Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm", qwen.filename)
        assertEquals(
            "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm?download=true",
            qwen.defaultDownloadUrl,
        )
        assertEquals(
            "https://hf-mirror.com/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm?download=true",
            qwen.mirrorDownloadUrl(),
        )
    }

    @Test
    fun parsesThreeTierBackendPreferences() {
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey("auto"))
        assertEquals(LocalBackendPreference.GPU, LocalBackendPreference.fromKey("GPU"))
        assertEquals(LocalBackendPreference.CPU, LocalBackendPreference.fromKey("cpu"))
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey("unknown"))
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey(null))
    }
}
