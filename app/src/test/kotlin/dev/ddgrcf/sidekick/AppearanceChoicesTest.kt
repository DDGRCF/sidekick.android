package dev.ddgrcf.sidekick

import android.app.LocaleManager
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.i18n.initializeStrings
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.ui.AppearanceChoices
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w360dp-h740dp")
class AppearanceChoicesTest {
    @get:Rule val ui = createComposeRule()

    @Test fun changeLanguageInPlaceAndKeepTheme() {
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        val changes = ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_LAYOUT_DIRECTION
        assertEquals(changes, info.configChanges and changes)
        val manager = checkNotNull(app.getSystemService(LocaleManager::class.java))
        val theme = mutableStateOf(ThemeMode.SYSTEM)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                Column {
                    AppearanceChoices(theme.value) { theme.value = ThemeMode.fromKey(it) }
                    Text(quantity(R.plurals.docklet_projects, 2))
                }
            }
        }
        ui.onNodeWithText("English").assertDoesNotExist()
        ui.onNodeWithText("主题").performClick()
        ui.onNodeWithText("深色").performClick()
        ui.onNodeWithText("语言").performClick()
        ui.onNodeWithText("English").performClick()
        ui.runOnIdle { assertEquals("en", manager.applicationLocales.toLanguageTags()) }
        // Robolectric 的 LocaleManager 只记录偏好，模拟系统向原页面分发英文资源。
        val en = Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags("en")) }
        try {
            ui.runOnIdle { initializeStrings(app.createConfigurationContext(en).resources) }
            ui.onNodeWithText("Theme").assertIsDisplayed()
            ui.onNodeWithText("Dark").assertIsDisplayed()
            ui.onNodeWithText("2 projects").assertIsDisplayed()
            ui.onNodeWithText("Language").performClick()
            ui.onNodeWithText("简体中文").performClick()
            ui.runOnIdle { assertEquals("zh-Hans", manager.applicationLocales.toLanguageTags()) }
            ui.onNodeWithText("Language").performClick()
            ui.onNodeWithText("Follow system").performClick()
            ui.runOnIdle { assertEquals("", manager.applicationLocales.toLanguageTags()) }
        } finally {
            ui.runOnIdle { initializeStrings(app.resources) }
        }
        ui.onNodeWithText("深色").assertIsDisplayed()
        ui.onNodeWithText("语言").assertIsDisplayed()
    }

    @Test @Config(sdk = [30])
    fun olderAndroidUsesSystemLanguage() {
        ui.setContent { SidekickTheme(darkTheme = true) { Column { AppearanceChoices(ThemeMode.SYSTEM) {} } } }
        ui.onNodeWithText("主题").assertIsDisplayed()
        ui.onNodeWithText("语言").assertDoesNotExist()
    }
}
