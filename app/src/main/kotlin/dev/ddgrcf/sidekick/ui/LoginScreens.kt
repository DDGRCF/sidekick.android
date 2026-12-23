package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.AuthNavEvent
import dev.ddgrcf.sidekick.vm.AuthViewModel
import kotlin.math.roundToInt

@Composable
fun LoginScreen(
    vm: AuthViewModel,
    onLoggedIn: () -> Unit,
    onRequireTotp: (ticket: String, enrolled: Boolean) -> Unit,
    onDemoPreview: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val navEvent by vm.navEvent.collectAsStateWithLifecycle()

    LaunchedEffect(navEvent) {
        when (val ev = navEvent) {
            is AuthNavEvent.LoggedIn -> {
                vm.consumeNavEvent()
                onLoggedIn()
            }
            is AuthNavEvent.RequireTotp -> {
                vm.consumeNavEvent()
                onRequireTotp(ev.mfaTicket, ev.totpEnrolled)
            }
            AuthNavEvent.Idle -> Unit
        }
    }

    LoginContent(
        relayUrl = relayUrl,
        loading = loading,
        error = error,
        onRelayUrlChange = vm::setRelayUrl,
        onConnect = if (dev.ddgrcf.sidekick.BuildConfig.OFFICIAL) {
            { _ -> CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(vm.buildGitHubStartUrl())) }
        } else vm::loginLab,
        onDemoPreviewClick = onDemoPreview,
    )
}

@Composable
fun LoginContent(
    relayUrl: String,
    loading: Boolean,
    error: String?,
    onRelayUrlChange: (String) -> Unit,
    onConnect: (String) -> Unit,
    onDemoPreviewClick: (() -> Unit)? = null,
) {
    val official = dev.ddgrcf.sidekick.BuildConfig.OFFICIAL
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start,
        ) {
            OmsMark(Modifier.size(48.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                text = androidx.compose.ui.res.stringResource(dev.ddgrcf.sidekick.R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (official) tr(R.string.docklet_sign_in_to_connect_to_your) else tr(R.string.docklet_enter_a_one_time_connection_code),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(28.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_relay_server),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = relayUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            var code by remember { mutableStateOf("") }
            if (!official) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.trim().take(32) },
                    singleLine = true,
                    label = { Text(tr(R.string.docklet_one_time_connection_code)) },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!loading && code.isNotEmpty()) onConnect(code)
                        },
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onConnect(code) },
                enabled = !loading && (official || code.isNotEmpty()),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(if (loading) tr(R.string.docklet_connecting_2) else if (official) tr(R.string.docklet_sign_in_with_github) else tr(R.string.docklet_connect_to_workstation))
            }
            if (onDemoPreviewClick != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onDemoPreviewClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(tr(R.string.docklet_offline_preview))
                }
            }
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                ErrorBanner(error)
            }
        }
    }
}

@Composable
fun TotpScreen(
    mfaTicket: String,
    totpEnrolled: Boolean,
    vm: AuthViewModel,
    onLoggedIn: () -> Unit,
) {
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val navEvent by vm.navEvent.collectAsStateWithLifecycle()

    LaunchedEffect(navEvent) {
        if (navEvent is AuthNavEvent.LoggedIn) {
            vm.consumeNavEvent()
            onLoggedIn()
        }
    }

    TotpContent(
        totpEnrolled = totpEnrolled,
        loading = loading,
        error = error,
        onVerify = { code -> vm.verifyTotp(mfaTicket, code) },
    )
}

@Composable
fun TotpContent(
    totpEnrolled: Boolean,
    loading: Boolean,
    error: String?,
    onVerify: (String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var useRecovery by rememberSaveable { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(error) {
        if (!error.isNullOrBlank()) {
            shake.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    (-18f) at 50
                    18f at 110
                    (-12f) at 170
                    12f at 230
                    0f at 320
                },
            )
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(tr(R.string.docklet_two_step_verification), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    !totpEnrolled -> tr(R.string.docklet_first_set_up_totp_on_the)
                    useRecovery -> tr(R.string.docklet_enter_a_10_digit_one_time)
                    else -> tr(R.string.docklet_enter_the_6_digit_code_from)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(shake.value.roundToInt(), 0) },
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!useRecovery) {
                    OtpDigitsInput(
                        value = code,
                        onValueChange = { raw ->
                            val next = raw.filter { it.isDigit() }.take(6)
                            val reachedSix = next.length == 6 && code.length < 6
                            code = next
                            if (reachedSix && !loading) {
                                onVerify(next)
                            }
                        },
                        onDone = {
                            if (!loading && code.length == 6) onVerify(code)
                        },
                    )
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text(tr(R.string.docklet_recovery_code)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!loading && code.isNotBlank()) onVerify(code)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Button(
                    onClick = { onVerify(code) },
                    enabled = !loading && code.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(tr(R.string.docklet_verify))
                    }
                }

                TextButton(
                    onClick = {
                        useRecovery = !useRecovery
                        code = ""
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(if (useRecovery) tr(R.string.docklet_use_a_6_digit_totp_code) else tr(R.string.docklet_use_a_recovery_code))
                }

                if (!error.isNullOrBlank()) {
                    ErrorBanner(error)
                }
            }
        }
    }
}

@Composable
private fun OtpDigitsInput(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val extras = SidekickThemeExtras.colors

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(6) { idx ->
                    val char = value.getOrNull(idx)?.toString() ?: ""
                    val isCurrent = focused && (idx == value.length || (value.length == 6 && idx == 5))
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 54.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = when {
                                isCurrent -> MaterialTheme.colorScheme.primary
                                char.isNotEmpty() -> MaterialTheme.colorScheme.outline
                                else -> extras.hairline
                            },
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = char,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }
            }
        },
    )
}
