package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun resolvesQwen35SpecAliasesFilenamesAndExcludesVl() {
        val spec = LocalModelCatalog.byId(LocalModelCatalog.ID_QWEN3_5_2B)
        assertEquals(LocalModelCatalog.ID_QWEN3_5_2B, spec.id)
        assertEquals(LocalModelCatalog.ID_QWEN3_5_2B, LocalModelCatalog.byId("qwen35").id)
        assertEquals(LocalModelCatalog.ID_QWEN3_5_2B, LocalModelCatalog.byId("Qwen3.5-2B_int8.litertlm").id)
        assertTrue(spec.preferCpuInAuto)
        assertTrue(spec.resetEnginePerConversation)
        assertEquals(
            LocalModelCatalog.ID_QWEN3_5_2B,
            LocalModelCatalog.matchFilename("Qwen3.5-2B_int8.litertlm")?.id,
        )
        assertNull(LocalModelCatalog.matchFilename("Qwen3.5-2B-VL_int8.litertlm"))
        assertEquals(
            "https://huggingface.co/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B_int8.litertlm?download=true",
            spec.defaultDownloadUrl,
        )
        assertEquals(
            "https://hf-mirror.com/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B_int8.litertlm?download=true",
            spec.mirrorDownloadUrl(),
        )
        // Ensure inserting Qwen3.5 did not break the flm3 alias lookup.
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, LocalModelCatalog.byId("flm3").id)
    }

    @Test
    fun resolvesEffectiveMaxTokensAndRespectsEkvCap() {
        val minicpm = LocalModelCatalog.byId(LocalModelCatalog.ID_MINICPM5_2B)
        val lfm = LocalModelCatalog.byId(LocalModelCatalog.ID_LFM3_1_7B)

        assertEquals(4096, LocalModelCatalog.resolveEffectiveMaxTokens(minicpm, 0))
        assertEquals(2048, LocalModelCatalog.resolveEffectiveMaxTokens(minicpm, 2048))
        assertEquals(8192, LocalModelCatalog.resolveEffectiveMaxTokens(minicpm, 8192))
        assertEquals(
            4096,
            LocalModelCatalog.resolveEffectiveMaxTokens(lfm, 8192, "LFM3-1.7B_mixed_int4_ekv4096.litertlm"),
        )
        assertEquals(
            2048,
            LocalModelCatalog.resolveEffectiveMaxTokens(lfm, 4096, "LFM3-1.7B_mixed_int4_ekv2048.litertlm"),
        )
        assertEquals(0, LocalModelCatalog.normalizeRequestedMaxTokens(9999))
        assertEquals(8192, LocalModelCatalog.normalizeRequestedMaxTokens(8192))
    }
}
