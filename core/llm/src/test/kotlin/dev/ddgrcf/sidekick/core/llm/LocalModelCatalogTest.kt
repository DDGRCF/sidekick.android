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
    fun parsesThreeTierBackendPreferences() {
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey("auto"))
        assertEquals(LocalBackendPreference.GPU, LocalBackendPreference.fromKey("GPU"))
        assertEquals(LocalBackendPreference.CPU, LocalBackendPreference.fromKey("cpu"))
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey("unknown"))
        assertEquals(LocalBackendPreference.AUTO, LocalBackendPreference.fromKey(null))
    }
}
