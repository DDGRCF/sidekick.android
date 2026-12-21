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

    @Test fun updateIncludesOnlyPreviouslyInstalledEngines() {
        val files = listOf("sidekick-v1.0.0-arm64-v8a-release.apk", "sidekick-engine.apk", "sidekick-video.apk")
        val json = """[{"tag_name":"v1.0.0","assets":[${files.joinToString { asset(it) }}]}]"""
        for (ai in listOf(false, true)) for (video in listOf(false, true)) {
            val release = checkNotNull(selectRelease(json, "0.3.37", ai, video))
            assertEquals(ai, NativeEngine.AI in release.splits)
            assertEquals(video, NativeEngine.VIDEO in release.splits)
            assertEquals(3L * (1 + release.splits.size), release.bytes)
        }
        assertTrue(runCatching { selectRelease("[${build("v1.0.0")}]", "0.3.37", true, true) }.isFailure)
    }

    @Test fun previewAcceptsOneIncomingVideoTrackOnly() {
        val offer = "v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\na=sendonly\r\n"
        assertTrue(videoOnlyOffer(offer))
        assertFalse(videoOnlyOffer(offer.replace("sendonly", "sendrecv")))
        assertFalse(videoOnlyOffer(offer + "m=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"))
        assertFalse(videoOnlyOffer(offer + "m=application 9 UDP/DTLS/SCTP webrtc-datachannel\r\n"))
        val pointer = "m=application 0 UDP/DTLS/SCTP webrtc-datachannel\r\n"
        assertTrue(videoOnlyOffer(offer + pointer, true))
        assertFalse(videoOnlyOffer(offer, true))
        assertFalse(videoOnlyOffer(offer + pointer + pointer, true))
        assertFalse(videoOnlyOffer(offer + offer))
    }

    @Test fun videoInstallPromptDoesNotStartDownloadOnOpen() {
        val previous = engineStatus
        compose.setContent { EngineInstaller(NativeEngine.VIDEO) }
        compose.onNodeWithText("屏幕预览引擎").assertExists()
        compose.onNodeWithText("下载并安装").assertExists()
        compose.onNodeWithText("本地推理引擎").assertDoesNotExist()
        assertEquals(previous, engineStatus)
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
