package dev.ddgrcf.sidekick

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.nav.SidekickNavHost
import dev.ddgrcf.sidekick.service.LivePromotion
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.ui.theme.ThemeMode
import dev.ddgrcf.sidekick.vm.AuthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var socketManagerProvider: dagger.Lazy<RelaySocketManager>

    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntent(intent)
        handleNavIntent(intent)
        setContent {
            val modeKey by authViewModel.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (ThemeMode.fromKey(modeKey)) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            LaunchedEffect(darkTheme) {
                if (darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                    )
                }
            }

            SidekickTheme(darkTheme = darkTheme) {
                SidekickNavHost(authViewModel = authViewModel)
                dev.ddgrcf.sidekick.ui.AppUpdateDialog()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dev.ddgrcf.sidekick.ui.AppUpdates.check(applicationContext)
        dev.ddgrcf.sidekick.nav.ActiveSessionTracker.appForeground = true
        lifecycleScope.launch(Dispatchers.IO) {
            socketManagerProvider.get().onAppForeground()
            LivePromotion.refresh(applicationContext)
        }
    }

    override fun onPause() {
        dev.ddgrcf.sidekick.nav.ActiveSessionTracker.appForeground = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOAuthIntent(intent)
        handleNavIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == BuildConfig.AUTH_SCHEME && uri.host == "auth" && uri.path == "/callback") {
            val code = uri.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                authViewModel.handleOAuthCallback(code)
            }
        }
    }

    private fun handleNavIntent(intent: Intent?) {
        val bridgeId = intent?.getStringExtra(EXTRA_NAV_BRIDGE_ID).orEmpty()
        val sid = intent?.getStringExtra(EXTRA_NAV_SESSION_ID).orEmpty()
        if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            dev.ddgrcf.sidekick.nav.PendingNavIntents.requestSession(bridgeId, sid)
            // Consume the extras so a later configuration-change recreate does not
            // re-trigger the same navigation.
            intent?.removeExtra(EXTRA_NAV_BRIDGE_ID)
            intent?.removeExtra(EXTRA_NAV_SESSION_ID)
        }
    }

    companion object {
        const val EXTRA_NAV_BRIDGE_ID = "dev.ddgrcf.sidekick.extra.NAV_BRIDGE_ID"
        const val EXTRA_NAV_SESSION_ID = "dev.ddgrcf.sidekick.extra.NAV_SESSION_ID"
    }
}
