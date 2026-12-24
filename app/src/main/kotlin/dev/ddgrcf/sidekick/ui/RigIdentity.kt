package dev.ddgrcf.sidekick.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr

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
internal fun RigWelcome(host: RigIdentity, tools: List<String>, people: RigIdentities, edit: (String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.clip(CircleShape).clickable(onClickLabel = tr(R.string.rig_edit)) { edit(host.tool) }
            .background(palette.primary.copy(alpha = .07f)).padding(9.dp)) {
            var greeting by remember(host.portrait) { mutableStateOf(host.portrait == RIVE_BUNNY) }
            LaunchedEffect(host.portrait) {
                if (greeting) {
                    kotlinx.coroutines.delay(1250)
                    greeting = false
                }
            }
            RigPortrait(host, 86.dp, if (greeting) "wave" else "idle")
            Surface(Modifier.align(Alignment.BottomEnd), shape = CircleShape, color = palette.primary) {
                Icon(Icons.Rounded.Edit, tr(R.string.rig_edit), Modifier.padding(6.dp).size(14.dp))
            }
        }
        Text(host.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineSmall)
        Text(host.bio.ifBlank { tr(R.string.rig_intro) }, Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
            style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
        if (tools.isNotEmpty()) {
            Text(tr(R.string.rig_team), Modifier.padding(top = 26.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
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
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .navigationBarsPadding().imePadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.rig_edit) + " · " + original.tool, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    val d = defaultRigIdentity(original.tool)
                    slot = d.portrait; name = d.name; bio = ""; preview = "idle"
                }) { Text(tr(R.string.rig_reset)) }
            }
            key(play, slot) { RigPortrait(original.copy(portrait = slot), 80.dp, preview) }
            Box {
                TextButton(onClick = { menu = true }) {
                    Text(tr(R.string.rig_motion) + " · " + rigMotionLabel(preview))
                    Text(" ⌄")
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
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(RIVE_BUNNY, 0, 9, 1, 2, 3, 4, 5, 6, 7, 8).forEach { index ->
                    val label = when (index) {
                        RIVE_BUNNY -> tr(R.string.rig_rive)
                        9 -> tr(R.string.rig_pixel)
                        else -> tr(R.string.rig_avatar, index + 1)
                    }
                    Box(Modifier.size(54.dp).semantics { contentDescription = label; selected = slot == index }
                        .clip(CircleShape).clickable {
                            if (index != RIVE_BUNNY && preview == "blink") preview = "idle"
                            slot = index; play++
                        }.padding(2.dp)) {
                        RigPortrait(original.copy(portrait = index), 50.dp)
                        if (slot == index) Surface(Modifier.align(Alignment.BottomEnd), shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary) {
                            Icon(Icons.Rounded.Check, null, Modifier.padding(2.dp).size(15.dp))
                        }
                    }
                }
            }
            OutlinedTextField(name, { if (it.length <= 24) name = it }, Modifier.fillMaxWidth().padding(top = 12.dp),
                singleLine = true, label = { Text(tr(R.string.rig_nickname)) })
            OutlinedTextField(bio, { if (it.length <= 80) bio = it }, Modifier.fillMaxWidth().padding(top = 6.dp),
                singleLine = true, label = { Text(tr(R.string.rig_bio)) })
            Text(tr(R.string.rig_local), Modifier.fillMaxWidth().padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank(), onClick = {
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
