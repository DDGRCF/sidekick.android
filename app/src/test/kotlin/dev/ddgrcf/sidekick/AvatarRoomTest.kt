package dev.ddgrcf.sidekick

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AvatarRoomTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inviteAndSwitchBetweenSparAndSolo() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext<Context>(), "test-room")
        val host = AgentIdentity("pi", 5, "Host")
        store.save("host", host)
        store.save("guest", AgentIdentity("codex", 20, "Guest"))
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                CompositionLocalProvider(LocalAgentIdentities provides store, LocalSessionAvatarKey provides "host") {
                    AvatarRoom(host) {}
                }
            }
        }
        compose.onNodeWithText(tr(R.string.avatar_spar)).assertIsNotEnabled()
        compose.onNodeWithText("Guest").performClick()
        compose.onNodeWithText(tr(R.string.avatar_spar)).assertIsEnabled().performClick()
        compose.onNodeWithText(tr(R.string.avatar_spar)).assertIsSelected()
        compose.waitUntil(6000) { compose.onAllNodesWithTag("room_playfield").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("room_playfield").performTouchInput { click(percentOffset(.9f, .86f)) }
        compose.onNodeWithText(tr(R.string.avatar_solo)).performClick()
        compose.onNodeWithText(tr(R.string.avatar_solo)).assertIsSelected()
        compose.onNodeWithText(tr(R.string.avatar_spar)).assertIsNotSelected()
        repeat(3) {
            compose.onNodeWithText(tr(R.string.avatar_spar)).performClick()
            compose.onNodeWithText(tr(R.string.avatar_solo)).performClick()
        }
        compose.onNodeWithTag("room_playfield").assertIsDisplayed()
        compose.onNodeWithText(tr(R.string.avatar_chat)).performClick()
        compose.onNodeWithText("Guest").performClick()
        compose.onNodeWithText(tr(R.string.avatar_chat)).assertIsNotEnabled().assertIsNotSelected()
        compose.onNodeWithText(tr(R.string.avatar_auto)).assertIsSelected()
    }
}
