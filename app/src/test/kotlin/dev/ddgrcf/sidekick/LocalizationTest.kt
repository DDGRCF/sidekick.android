package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.i18n.quantity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = SidekickApp::class)
class LocalizationTest {
    @Test
    @Config(qualifiers = "en")
    fun englishStrings() {
        assertEquals("Copy", tr(R.string.terminal_selection_copy))
        assertEquals("New project", tr(R.string.docklet_new_project_2))
        assertEquals("1 project", quantity(R.plurals.docklet_projects, 1))
        assertEquals("2 projects", quantity(R.plurals.docklet_projects, 2))
        assertEquals("Could not upload 1%.jpg: offline", tr(R.string.docklet_upload_error, "1%.jpg", "offline"))
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun chineseStrings() {
        assertEquals("复制", tr(R.string.terminal_selection_copy))
        assertEquals("新建工程", tr(R.string.docklet_new_project_2))
        assertEquals("附件上传失败 (1%.jpg): 离线", tr(R.string.docklet_upload_error, "1%.jpg", "离线"))
    }
}
