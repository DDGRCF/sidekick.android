// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.nav

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.SidekickMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import dev.ddgrcf.sidekick.ui.OmsMark
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.ddgrcf.sidekick.BuildConfig
import dev.ddgrcf.sidekick.service.RelayForegroundService
import dev.ddgrcf.sidekick.ui.BridgeScreen
import dev.ddgrcf.sidekick.ui.DemoPreviewFlow
import dev.ddgrcf.sidekick.ui.HomeScreen
import dev.ddgrcf.sidekick.ui.LoginScreen
import dev.ddgrcf.sidekick.ui.PairScreen
import dev.ddgrcf.sidekick.ui.SessionScreen
import dev.ddgrcf.sidekick.ui.SettingsScreen
import dev.ddgrcf.sidekick.ui.TotpScreen
import dev.ddgrcf.sidekick.vm.AuthViewModel
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import kotlinx.serialization.json.Json

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NavDeepLinkEntryPoint {
    fun database(): SidekickDatabase
}

@Composable
fun SidekickNavHost(authViewModel: AuthViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val isLoggedIn by authViewModel.isLoggedIn.collectAsStateWithLifecycle()
    val themeMode by authViewModel.themeMode.collectAsStateWithLifecycle()

    if (isLoggedIn == null) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                OmsMark(Modifier.size(48.dp))
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            }
        }
        return
    }

    val routeJson = remember { Json { ignoreUnknownKeys = true } }
    val backStack = rememberSaveable(
        saver = listSaver<SnapshotStateList<AppRoute>, String>(
            save = { list -> list.map { routeJson.encodeToString(AppRoute.serializer(), it) } },
            restore = { saved ->
                mutableStateListOf<AppRoute>().apply {
                    saved.forEach { raw ->
                        runCatching { routeJson.decodeFromString(AppRoute.serializer(), raw) }
                            .getOrNull()
                            ?.let(::add)
                    }
                    if (isEmpty()) {
                        add(if (isLoggedIn == true) AppRoute.HomeRoute else AppRoute.LoginRoute)
                    }
                }
            },
        ),
    ) {
        mutableStateListOf<AppRoute>(
            if (isLoggedIn == true) AppRoute.HomeRoute else AppRoute.LoginRoute,
        )
    }

    var lastLoggedIn by rememberSaveable { mutableStateOf(isLoggedIn) }

    val popBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    LaunchedEffect(isLoggedIn) {
        val loggedIn = isLoggedIn
        if (loggedIn == true) {
            RelayForegroundService.start(context)
            RelayForegroundService.scheduleReconnectWorker(context)
        } else {
            RelayForegroundService.stop(context)
        }
        if (lastLoggedIn != loggedIn && loggedIn != null) {
            lastLoggedIn = loggedIn
            val cur = backStack.lastOrNull()
            if (loggedIn) {
                if (cur is AppRoute.LoginRoute || cur is AppRoute.TotpRoute) {
                    backStack.clear()
                    backStack.add(AppRoute.HomeRoute)
                }
            } else {
                if (cur !is AppRoute.LoginRoute && cur !is AppRoute.TotpRoute && cur !is AppRoute.DemoRoute) {
                    backStack.clear()
                    backStack.add(AppRoute.LoginRoute)
                }
            }
        }
    }

    // Notification deep links: MainActivity hands tap intents over through
    // PendingNavIntents; resolve the session row for route parameters and push
    // the session screen (or fall back to its bridge when the row is gone).
    val pendingNav by PendingNavIntents.sessionRequests.collectAsStateWithLifecycle()
    LaunchedEffect(isLoggedIn) {
        val expected = BuildConfig.HANDOFF_SHA256
        if (isLoggedIn != true || expected.isEmpty()) return@LaunchedEffect
        val state = context.getSharedPreferences("upgrade_handoff", 0)
        if (state.getString("handled", null) == expected) return@LaunchedEffect
        val db = EntryPointAccessors.fromApplication(context, NavDeepLinkEntryPoint::class.java).database()
        val route = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            findHandoff(db, authViewModel.pairedWorkstations(), expected)
        }
        state.edit().putString("handled", expected).apply()
        if (route == null || pendingNav != null || PendingNavIntents.sessionRequests.value != null) return@LaunchedEffect
        val top = backStack.lastOrNull()
        if (top is AppRoute.SessionRoute && top.bridgeId == route.bridgeId && top.convId == route.convId) {
            backStack[backStack.lastIndex] = route
        } else if (top == AppRoute.HomeRoute) {
            backStack.add(AppRoute.BridgeRoute(route.bridgeId, tr(R.string.docklet_workstation)))
            backStack.add(route)
        }
    }
    LaunchedEffect(pendingNav, isLoggedIn) {
        val target = pendingNav ?: return@LaunchedEffect
        if (isLoggedIn != true) return@LaunchedEffect
        PendingNavIntents.consume()
        if (target.sid.matches(Regex("rig:[a-f0-9]{32}"))) {
            // 同一任务的审批和完成会先后到达。每次点击都重新定位，避免恢复到旧弹窗。
            val route = AppRoute.BridgeRoute(target.bridgeId, tr(R.string.docklet_workstation),
                target.sid.removePrefix("rig:"), android.os.SystemClock.elapsedRealtimeNanos())
            val current = backStack.lastOrNull() as? AppRoute.BridgeRoute
            if (current?.bridgeId == target.bridgeId && current.rigKey.isNotEmpty()) {
                backStack[backStack.lastIndex] = route
            } else backStack.add(route)
            return@LaunchedEffect
        }
        val top = backStack.lastOrNull()
        if (top is AppRoute.SessionRoute && top.bridgeId == target.bridgeId && top.sid == target.sid) {
            return@LaunchedEffect
        }
        val db = EntryPointAccessors.fromApplication(context, NavDeepLinkEntryPoint::class.java).database()
        val entity = runCatching { db.sessionDao().getOne(target.bridgeId, target.sid) }.getOrNull()
        if (entity != null) {
            backStack.add(
                AppRoute.SessionRoute(
                    bridgeId = target.bridgeId,
                    sid = target.sid,
                    tool = entity.tool,
                    title = entity.title ?: target.sid,
                    convId = entity.convId.orEmpty(),
                    structuredHistory = true,
                ),
            )
        } else {
            backStack.add(AppRoute.BridgeRoute(target.bridgeId, target.bridgeId))
        }
    }

    NavDisplay(
        backStack = backStack,
        transitionSpec = { SidekickMotion.page(back = false) },
        popTransitionSpec = { SidekickMotion.page(back = true) },
        onBack = popBack,
        entryProvider = entryProvider {
            entry<AppRoute.LoginRoute> {
                LoginScreen(
                    vm = authViewModel,
                    onLoggedIn = {
                        backStack.clear()
                        backStack.add(AppRoute.HomeRoute)
                    },
                    onRequireTotp = { ticket, enrolled ->
                        backStack.add(AppRoute.TotpRoute(ticket, enrolled))
                    },
                    onDemoPreview = { backStack.add(AppRoute.DemoRoute) },
                )
            }
            entry<AppRoute.TotpRoute> { route ->
                TotpScreen(
                    mfaTicket = route.mfaTicket,
                    totpEnrolled = route.totpEnrolled,
                    vm = authViewModel,
                    onLoggedIn = {
                        backStack.clear()
                        backStack.add(AppRoute.HomeRoute)
                    },
                )
            }
            entry<AppRoute.HomeRoute> {
                HomeScreen(
                    vm = hiltViewModel(),
                    onOpenBridge = { dev ->
                        backStack.add(AppRoute.BridgeRoute(dev.id, dev.name))
                    },
                    onOpenPair = {
                        backStack.add(AppRoute.PairRoute)
                    },
                    onOpenSettings = {
                        backStack.add(AppRoute.SettingsRoute)
                    },
                )
            }
            entry<AppRoute.BridgeRoute> { route ->
                RouteViewModelScope(route) {
                    BridgeScreen(
                        bridgeId = route.bridgeId,
                        bridgeName = route.bridgeName,
                        rigKey = route.rigKey,
                        vm = hiltViewModel(),
                        onBack = popBack,
                        onOpenSession = { sid, tool, title, convId, structured ->
                            backStack.add(
                                AppRoute.SessionRoute(
                                    bridgeId = route.bridgeId,
                                    sid = sid,
                                    tool = tool,
                                    title = title,
                                    convId = convId,
                                    structuredHistory = structured,
                                ),
                            )
                        },
                        onOpenHistory = { backStack.add(historyPreview(it)) },
                        onOpenHit = { entry, seq, id ->
                            backStack.add(historyPreview(entry).copy(historySeq = seq, historyMessageId = id))
                        },
                    )
                }
            }
            entry<AppRoute.SessionRoute> { route ->
                RouteViewModelScope(route) {
                    SessionScreen(
                        bridgeId = route.bridgeId,
                        sid = route.sid,
                        tool = route.tool,
                        title = route.title,
                        convId = route.convId,
                        structuredHistory = route.structuredHistory,
                        historyOnly = route.historyOnly,
                        historySeq = route.historySeq,
                        historyMessageId = route.historyMessageId,
                        historyResumable = route.historyResumable,
                        parentId = route.parentId,
                        relation = route.relation,
                        onOpenOrigin = { parent ->
                            val destination = historyPreview(parent)
                            val existing = backStack.indexOfLast {
                                it is AppRoute.SessionRoute && it.bridgeId == parent.bridgeId &&
                                    it.tool == parent.tool && it.convId == parent.convId
                            }
                            if (existing < 0) backStack.add(destination)
                            else while (backStack.lastIndex > existing) backStack.removeLastOrNull()
                        },
                        pendingResume = route.pendingResume,
                        resumeCwd = route.resumeCwd,
                        initialTerminalMode = route.initialTerminalMode || route.tool.equals("shell", ignoreCase = true),
                        vm = hiltViewModel(),
                        onBack = popBack,
                        onOpenSession = { targetSid, targetTool, targetTitle, targetConvId, targetStructured ->
                            if (backStack.lastOrNull() is AppRoute.SessionRoute) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(
                                AppRoute.SessionRoute(
                                    bridgeId = route.bridgeId,
                                    sid = targetSid,
                                    tool = targetTool,
                                    title = targetTitle,
                                    convId = targetConvId,
                                    structuredHistory = targetStructured,
                                    initialTerminalMode = targetTool.equals("shell", ignoreCase = true),
                                ),
                            )
                        },
                        onOpenSessionWithMode = { targetSid, targetTool, targetTitle, targetConvId, targetStructured, openTerminal ->
                            if (backStack.lastOrNull() is AppRoute.SessionRoute) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(
                                AppRoute.SessionRoute(
                                    bridgeId = route.bridgeId,
                                    sid = targetSid,
                                    tool = targetTool,
                                    title = targetTitle,
                                    convId = targetConvId,
                                    structuredHistory = targetStructured,
                                    initialTerminalMode = openTerminal,
                                ),
                            )
                        },
                    )
                }
            }
            entry<AppRoute.PairRoute> {
                RouteViewModelScope("pair") {
                    PairScreen(
                        vm = hiltViewModel(),
                        onBack = popBack,
                        onPaired = {
                            backStack.clear()
                            backStack.add(AppRoute.HomeRoute)
                        },
                    )
                }
            }
            entry<AppRoute.SettingsRoute> {
                RouteViewModelScope("settings") {
                    SettingsScreen(
                        vm = hiltViewModel(),
                        onBack = popBack,
                        onLoggedOut = {
                            backStack.clear()
                            backStack.add(AppRoute.LoginRoute)
                        },
                    )
                }
            }
            entry<AppRoute.DemoRoute> {
                DemoPreviewFlow(
                    themeModeKey = themeMode,
                    onSetThemeMode = authViewModel::setThemeMode,
                    onExit = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                )
            }
        },
    )
}

private class ScopedViewModelStoreOwner(
    private val parent: ViewModelStoreOwner,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = (parent as HasDefaultViewModelProviderFactory).defaultViewModelProviderFactory

    override val defaultViewModelCreationExtras: CreationExtras
        get() = (parent as HasDefaultViewModelProviderFactory).defaultViewModelCreationExtras
}

@Composable
private fun RouteViewModelScope(
    routeKey: Any,
    content: @Composable () -> Unit,
) {
    val parent = LocalViewModelStoreOwner.current
    val activity = LocalContext.current as? android.app.Activity
    if (parent !is HasDefaultViewModelProviderFactory) {
        content()
        return
    }
    val owner = remember(routeKey, parent) { ScopedViewModelStoreOwner(parent) }
    DisposableEffect(owner) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                owner.viewModelStore.clear()
            }
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}
