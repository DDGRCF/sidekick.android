package dev.ddgrcf.sidekick.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

internal data class RigIdentity(val tool: String, val portrait: Int, val name: String, val bio: String = "") {
    val label get() = if (name.equals(tool, ignoreCase = true)) name else "$name · $tool"
}

internal fun defaultRigIdentity(tool: String): RigIdentity {
    val slot = when (tool.lowercase()) {
        "rig" -> RIVE_BUNNY
        "pi" -> 1
        "codex" -> 2
        "claude" -> 3
        "omp" -> 4
        "opencode" -> 5
        "devin" -> 6
        "grok" -> 7
        "agy", "antigravity" -> 8
        else -> 1 + tool.toByteArray().fold(0) { acc, byte -> (acc + byte.toInt().and(255)) % 8 }
    }
    return RigIdentity(tool, slot, tool.replaceFirstChar { it.uppercaseChar() })
}

// 仅改变本机展示。请求仍使用服务端下发的工具标识。
@Stable
internal class RigIdentities(context: Context, private val bridge: String) {
    private val prefs = context.getSharedPreferences("rig-identities", Context.MODE_PRIVATE)
    private var revision by mutableIntStateOf(0)
    private fun key(tool: String) = "${bridge.length}:$bridge:$tool"

    operator fun get(tool: String): RigIdentity {
        revision
        val fallback = defaultRigIdentity(tool)
        val k = key(tool)
        return RigIdentity(tool,
            prefs.getInt("$k/avatar", fallback.portrait).takeIf { it in 0..RIVE_BUNNY } ?: fallback.portrait,
            prefs.getString("$k/name", null)?.takeIf { it.isNotBlank() } ?: fallback.name,
            prefs.getString("$k/bio", null).orEmpty())
    }

    fun save(item: RigIdentity) {
        val k = key(item.tool)
        prefs.edit().putInt("$k/avatar", item.portrait)
            .putString("$k/name", item.name.trim()).putString("$k/bio", item.bio.trim()).apply()
        revision++
    }
}

@Composable
internal fun rememberRigIdentities(bridge: String): RigIdentities {
    val app = LocalContext.current.applicationContext
    return remember(app, bridge) { RigIdentities(app, bridge) }
}

@Composable
internal fun RigWelcome(
    host: RigIdentity,
    tools: List<String>,
    people: RigIdentities,
    showSuggestButton: Boolean = false,
    onSuggest: () -> Unit = {},
    edit: (String) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extras = SidekickThemeExtras.colors
    val haloAlpha = if (extras.isDark) 0.16f else 0.10f
    Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(136.dp).background(
                Brush.radialGradient(listOf(palette.primary.copy(alpha = haloAlpha), Color.Transparent)),
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.clip(CircleShape).clickable(onClickLabel = tr(R.string.rig_edit)) { edit(host.tool) }
                .padding(6.dp)) {
                var greeting by remember(host.portrait) { mutableStateOf(host.portrait == RIVE_BUNNY) }
                LaunchedEffect(host.portrait) {
                    if (greeting) {
                        kotlinx.coroutines.delay(1250)
                        greeting = false
                    }
                }
                RigPortrait(host, 92.dp, if (greeting) "wave" else "idle")
                Surface(
                    Modifier.align(Alignment.BottomEnd),
                    shape = CircleShape,
                    color = palette.surface.copy(alpha = 0.92f),
                    border = BorderStroke(0.5.dp, extras.hairline),
                ) {
                    Icon(Icons.Rounded.Edit, tr(R.string.rig_edit),
                        Modifier.padding(5.dp).size(12.dp), tint = palette.onSurfaceVariant)
                }
            }
        }
        Text(host.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall)
        Text(host.bio.ifBlank { tr(R.string.rig_intro) }, Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
        if (tools.isNotEmpty()) {
            Text(tr(R.string.rig_team), Modifier.padding(top = 24.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    tools.forEach { tool ->
                        val p = people[tool]
                        Column(Modifier.width(76.dp).clickable { edit(tool) }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            RigPortrait(p, 42.dp)
                            Text(p.name, Modifier.padding(top = 5.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        if (showSuggestButton) {
            Surface(
                onClick = onSuggest,
                modifier = Modifier.padding(top = 20.dp),
                shape = RoundedCornerShape(50),
                color = palette.surfaceContainerLow,
                border = BorderStroke(0.5.dp, extras.hairline),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.Lightbulb, null, Modifier.size(16.dp), tint = palette.primary)
                    Text(tr(R.string.rig_suggest), style = MaterialTheme.typography.labelLarge,
                        color = palette.onSurface)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigIdentityEditor(original: RigIdentity, dismiss: () -> Unit, save: (RigIdentity) -> Unit) {
    var slot by rememberSaveable { mutableIntStateOf(original.portrait) }
    var name by rememberSaveable { mutableStateOf(original.name) }
    var bio by rememberSaveable { mutableStateOf(original.bio) }
    var preview by rememberSaveable { mutableStateOf("idle") }
    var play by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    val extras = SidekickThemeExtras.colors
    val haloAlpha = if (extras.isDark) 0.16f else 0.10f
    val avatarChoices = remember { listOf(RIVE_BUNNY, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .navigationBarsPadding().imePadding().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.rig_edit) + " · " + original.tool, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    val d = defaultRigIdentity(original.tool)
                    slot = d.portrait; name = d.name; bio = ""; preview = "idle"
                }) { Text(tr(R.string.rig_reset)) }
            }
            Box(
                Modifier.size(124.dp).background(
                    Brush.radialGradient(listOf(palette.primary.copy(alpha = haloAlpha), Color.Transparent)),
                    CircleShape,
                ),
                contentAlignment = Alignment.Center,
            ) {
                key(play, slot) { RigPortrait(original.copy(portrait = slot), 88.dp, preview) }
            }
            Box {
                TextButton(onClick = { menu = true }) {
                    Text(tr(R.string.rig_motion) + " · " + rigMotionLabel(preview))
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.padding(start = 2.dp).size(18.dp))
                }
                DropdownMenu(menu, { menu = false }) {
                    val actions = dev.ddgrcf.sidekick.motion.BotMotion.actions
                    (if (slot == RIVE_BUNNY) listOf("blink") + actions else actions).forEach { action ->
                        DropdownMenuItem(text = { Text(rigMotionLabel(action)) }, onClick = {
                            preview = action; play++; menu = false
                        })
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                avatarChoices.chunked(6).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        rowItems.forEach { index ->
                            val label = when (index) {
                                RIVE_BUNNY -> tr(R.string.rig_rive)
                                9 -> tr(R.string.rig_pixel)
                                else -> tr(R.string.rig_avatar, index + 1)
                            }
                            val selectedAvatar = slot == index
                            Box(Modifier.size(52.dp).semantics { contentDescription = label; selected = selectedAvatar }
                                .clip(CircleShape)
                                .then(if (selectedAvatar) Modifier.border(2.dp, palette.primary, CircleShape) else Modifier)
                                .clickable {
                                    if (index != RIVE_BUNNY && preview == "blink") preview = "idle"
                                    slot = index; play++
                                }.padding(3.dp)) {
                                RigPortrait(original.copy(portrait = index), 46.dp)
                                if (selectedAvatar) Surface(
                                    Modifier.align(Alignment.BottomEnd),
                                    shape = CircleShape,
                                    color = palette.primary,
                                    border = BorderStroke(1.5.dp, palette.surfaceContainerLow),
                                ) {
                                    Icon(Icons.Rounded.Check, null, Modifier.padding(2.dp).size(13.dp),
                                        tint = palette.onPrimary)
                                }
                            }
                        }
                    }
                }
            }
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(0.5.dp, extras.hairline),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    TextField(
                        value = name,
                        onValueChange = { if (it.length <= 24) name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr(R.string.rig_nickname)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = extras.hairline)
                    TextField(
                        value = bio,
                        onValueChange = { if (it.length <= 80) bio = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                        label = { Text(tr(R.string.rig_bio)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
            Text(tr(R.string.rig_local), Modifier.fillMaxWidth().padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            Button(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = name.isNotBlank(), onClick = {
                save(original.copy(portrait = slot, name = name.trim(), bio = bio.trim()))
            }) { Text(tr(R.string.rig_apply)) }
        }
    }
}

private fun rigMotionLabel(action: String): String = when (action) {
    "blink" -> tr(R.string.rig_blink)
    "idle" -> tr(R.string.rig_idle)
    "wave" -> tr(R.string.rig_wave)
    "dispatch" -> tr(R.string.rig_dispatch)
    else -> rigStatus(action)
}
