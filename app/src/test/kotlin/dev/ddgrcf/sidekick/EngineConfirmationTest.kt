package dev.ddgrcf.sidekick.ui

import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class EngineConfirmationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun diagnosticHistoryIsBoundedPrivateAndClearable() {
        val app = RuntimeEnvironment.getApplication()
        val log = EngineLog(app)
        log.clear()
        repeat(81) { log.record("事件 #$it") }
        log.failure("读取失败", SecurityException("content://private/secret.apk"))
        val saved = EngineLog(app).read()
        assertEquals(80, saved.lines().size)
        assertEquals(true, saved.lines().first().endsWith("读取失败 · SecurityException"))
        assertEquals(false, saved.contains("private"))
        var copied = ""
        compose.setContent { EngineDiagnostics { _, value -> copied = value } }
        compose.onNodeWithText("引擎诊断日志").performClick()
        compose.onNodeWithText("复制").performClick()
        assertEquals(saved, copied.substringAfter("\n"))
        compose.onNodeWithText("清除").performClick()
        compose.onNodeWithText("暂无记录", substring = true).assertIsDisplayed()
        compose.onNodeWithText("复制").assertIsNotEnabled()
        compose.onNodeWithText("清除").assertIsNotEnabled()
        assertEquals("", log.read())
    }

    @Test fun videoEngineStillAllowsImport() {
        compose.setContent { EngineInstaller(NativeEngine.VIDEO) }
        compose.onNodeWithText("导入引擎").assertIsDisplayed()
    }

    @Test fun foregroundConfirmationCanBeRetriedAndErrorsRemainVisible() {
        val app = RuntimeEnvironment.getApplication()
        val receiver = EngineInstallReceiver()
        fun report(status: Int, confirmation: Intent? = null, session: Int = 42) {
            compose.runOnIdle {
                receiver.onReceive(app, Intent(NativeEngine.VIDEO.split)
                    .putExtra(PackageInstaller.EXTRA_SESSION_ID, session)
                    .putExtra(PackageInstaller.EXTRA_STATUS, status)
                    .putExtra(Intent.EXTRA_INTENT, confirmation))
            }
        }
        compose.setContent { EngineInstaller() }
        report(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("test.install"))
        compose.onNodeWithText("打开安装确认").assertIsDisplayed()
        assertEquals("test.install", shadowOf(app).nextStartedActivity.action)
        report(PackageInstaller.STATUS_FAILURE_ABORTED, session = 41)
        compose.onNodeWithText("打开安装确认").performClick()
        assertEquals("test.install", shadowOf(app).nextStartedActivity.action)
        report(PackageInstaller.STATUS_FAILURE_STORAGE)
        compose.onNodeWithText("存储空间不足，请清理后重试").assertIsDisplayed()
        compose.onNodeWithText("打开安装确认").assertDoesNotExist()
        compose.onNodeWithText("导入引擎").assertIsDisplayed()
        compose.onNodeWithText("下载并安装").assertIsDisplayed()
        report(PackageInstaller.STATUS_PENDING_USER_ACTION)
        compose.onNodeWithText("系统未返回安装确认窗口，请重试").assertIsDisplayed()
    }
}
