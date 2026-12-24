package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.sin

internal data class RigIdentity(val tool: String, val portrait: Int, val name: String, val bio: String = "") {
    val label get() = if (name.equals(tool, ignoreCase = true)) name else "$name · $tool"
}

internal fun defaultRigIdentity(tool: String): RigIdentity {
    val slot = when (tool.lowercase()) {
        "rig" -> 0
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
            prefs.getInt("$k/avatar", fallback.portrait).takeIf { it in 0..8 } ?: fallback.portrait,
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

// 只缓存裁好的头像。图集解码在后台串行进行，避免列表中每一行持有完整图集。
private object Portraits {
    private val tiles = LruCache<Int, ImageBitmap>(27)
    fun image(pose: Int, slot: Int) = tiles[pose * 9 + slot]
    @Synchronized fun load(context: Context, pose: Int, slot: Int): ImageBitmap? {
        image(pose, slot)?.let { return it }
        val id = when (pose) { 1 -> R.raw.rig_smile; 2 -> R.raw.rig_work; else -> R.raw.rig_idle }
        val sheet = BitmapFactory.decodeResource(context.resources, id,
            BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 }) ?: return null
        val w = sheet.width / 3
        val h = sheet.height / 3
        if (w > 6 && h > 6) repeat(9) { i ->
            val tile = Bitmap.createBitmap(sheet, i % 3 * w + 2, i / 3 * h + 2, w - 4, h - 4)
            tiles.put(pose * 9 + i, tile.asImageBitmap())
        }
        return image(pose, slot)
    }
}

internal fun rigPose(phase: String, beat: Int): Int = when (phase) {
    "done", "finished" -> 1
    "working", "starting", "summarizing" -> if (beat in 28..32) 0 else 2
    "thinking" -> if (beat in 13..30) 2 else 0
    "idle" -> if (beat == 32) 1 else 0
    else -> 0
}

@Composable
internal fun RigPortrait(person: RigIdentity, size: Dp, phase: String = "still", modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val slot = person.portrait
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = lifecycle == Lifecycle.State.RESUMED && ValueAnimator.areAnimatorsEnabled()
    val looping = animate && phase in listOf("idle", "working", "thinking", "starting", "summarizing")
    var beat by remember(phase, looping) { mutableIntStateOf(0) }
    LaunchedEffect(phase, looping) {
        if (looping) while (true) {
            delay(110)
            beat = (beat + 1) % 40
        }
    }
    val pose = rigPose(phase, beat)
    var picture by remember(slot) { mutableStateOf(Portraits.image(pose, slot) ?: Portraits.image(0, slot)) }
    LaunchedEffect(pose, slot) {
        picture = Portraits.image(pose, slot) ?: withContext(Dispatchers.Default) { Portraits.load(context, pose, slot) }
    }
    val nod = remember { Animatable(0f) }
    LaunchedEffect(phase, animate) {
        nod.snapTo(0f)
        if (animate && phase in listOf("done", "finished")) {
            nod.animateTo(1f, tween(170))
            nod.animateTo(0f, spring(dampingRatio = .52f))
        }
    }
    val tilt = if (looping) rememberInfiniteTransition(label = "bot").animateFloat(
        0f, 6.283185f, infiniteRepeatable(tween(if (phase == "idle") 3900 else 1900, easing = LinearEasing)),
        label = "breath") else null
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        picture?.let {
            Image(it, null, Modifier.fillMaxSize().graphicsLayer {
                val t = tilt?.value ?: 0f
                val active = phase != "idle"
                rotationZ = sin(t) * (if (phase == "thinking") 7f else if (active) 3.5f else 1.6f)
                translationY = this.size.height * (sin(t * (if (active) 2f else 1f)) * .024f + nod.value * .05f)
                scaleX = 1.11f
                scaleY = 1.11f
            })
        }
    }
}

@Composable
internal fun RigWelcome(host: RigIdentity, tools: List<String>, people: RigIdentities, edit: (String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.clip(CircleShape).clickable(onClickLabel = tr(R.string.rig_edit)) { edit(host.tool) }
            .background(palette.primary.copy(alpha = .07f)).padding(9.dp)) {
            RigPortrait(host, 86.dp, "idle")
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
    var preview by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .navigationBarsPadding().imePadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.rig_edit) + " · " + original.tool, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    val d = defaultRigIdentity(original.tool)
                    slot = d.portrait; name = d.name; bio = ""; preview = false
                }) { Text(tr(R.string.rig_reset)) }
            }
            RigPortrait(original.copy(portrait = slot), 80.dp, if (preview) "working" else "idle")
            TextButton(onClick = { preview = !preview }) { Text(tr(if (preview) R.string.rig_rest else R.string.rig_preview)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(9) { index ->
                    val label = tr(R.string.rig_avatar, index + 1)
                    Box(Modifier.size(54.dp).semantics { contentDescription = label; selected = slot == index }
                        .clip(CircleShape).clickable { slot = index }.padding(2.dp)) {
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
