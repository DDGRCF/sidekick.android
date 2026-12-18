package dev.ddgrcf.sidekick.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GitHubUpdateTest {
    @get:Rule val compose = createComposeRule()
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private fun asset(name: String) = """{"state":"uploaded","name":"$name","size":3,"digest":"sha256:$hash"}"""
    private fun build(tag: String, engine: Boolean = true, draft: Boolean = false): String {
        val files = mutableListOf(asset("sidekick-$tag-arm64-v8a-release.apk"))
        if (engine) files.add(asset("sidekick-engine.apk"))
        return """{"tag_name":"$tag","draft":$draft,"prerelease":${"-rc" in tag},"assets":[${files.joinToString()}]}"""
    }

    @Test fun channelsAndVersionOrder() {
        val releases = "[${build("v0.4.0-rc10")},${build("v0.3.8")},${build("v0.3.28")},${build("v9.0.0", draft = true)}]"
        assertEquals("v0.3.28", selectRelease(releases, "0.3.9", false)?.tag)
        assertNull(selectRelease(releases, "0.3.28", false))
        assertEquals("v0.4.0-rc10", selectRelease(releases, "0.4.0-rc9", false)?.tag)
        assertEquals("v0.3.28", selectRelease("[${build("v0.3.28")}]", "0.3.28-rc5", false)?.tag)
    }

    @Test fun missingEngineCannotSilentlyRemoveInstalledEngine() {
        val mainOnly = "[${build("v1.0.0", false)}]"
        assertEquals(3L, selectRelease(mainOnly, "0.3.28", false)!!.bytes)
        assertTrue(runCatching { selectRelease(mainOnly, "0.3.28", true) }.isFailure)
        assertTrue(runCatching { selectRelease(mainOnly.replace(hash, "bad"), "0.3.28", false) }.isFailure)
        assertEquals(6L, selectRelease("[${build("v1.0.0")}]", "0.3.28", true)!!.bytes)
    }

    @Test fun requiresExactSizeAndDigest() = runBlocking {
        val asset = UpdateAsset("base.apk", 3L, hash)
        for (text in listOf("abc", "ab", "abcd", "abd")) {
            val result = runCatching { copyUpdateAsset(text.byteInputStream(), ByteArrayOutputStream(), asset) {} }
            assertEquals(text == "abc", result.isSuccess)
        }
    }

    @Test fun newVersionIsVisibleAndClickable() {
        var clicks = 0
        val release = selectRelease("[${build("v1.0.0")}]", "0.3.28", true)!!
        compose.setContent { AppUpdateHomeBanner(release) { clicks++ } }
        compose.onNodeWithText("发现新版本 v1.0.0").performClick()
        assertEquals(1, clicks)
    }
}
