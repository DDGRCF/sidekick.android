package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import dev.ddgrcf.sidekick.motion.behavior.Visit
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

/** 头像选择和动作预览。 */
private fun avatarCharacterLabel(id: String): String = when (id) {
    "dino" -> tr(R.string.agent_avatar_dino)
    "dragon" -> tr(R.string.agent_avatar_dragon)
    "tiger" -> tr(R.string.agent_avatar_tiger)
    "lion" -> tr(R.string.agent_avatar_lion)
    "robot" -> tr(R.string.agent_avatar_robot)
    "cat" -> tr(R.string.agent_avatar_cat)
    "dog" -> tr(R.string.agent_avatar_dog)
    "bunny" -> tr(R.string.agent_avatar_bunny)
    "fox" -> tr(R.string.agent_avatar_fox)
    "azure_dragon" -> tr(R.string.agent_avatar_azure_dragon)
    "ember_dragon" -> tr(R.string.agent_avatar_ember_dragon)
    "frost_dragon" -> tr(R.string.agent_avatar_frost_dragon)
    "storm_dragon" -> tr(R.string.agent_avatar_storm_dragon)
    "koi_fish" -> tr(R.string.agent_avatar_koi_fish)
    "phoenix" -> tr(R.string.agent_avatar_phoenix)
    "spirit_deer" -> tr(R.string.agent_avatar_spirit_deer)
    "nine_tail_fox" -> tr(R.string.agent_avatar_nine_tail_fox)
    "star_jellyfish" -> tr(R.string.agent_avatar_star_jellyfish)
    "cube_bot" -> tr(R.string.agent_avatar_cube_bot)
    "cube_tv" -> tr(R.string.agent_avatar_cube_tv)
    "cube_knight" -> tr(R.string.agent_avatar_cube_knight)
    "cube_astro" -> tr(R.string.agent_avatar_cube_astro)
    "cube_arcade" -> tr(R.string.agent_avatar_cube_arcade)
    "cube_cat" -> tr(R.string.agent_avatar_cube_cat)
    "cube_dino" -> tr(R.string.agent_avatar_cube_dino)
    "cube_owl" -> tr(R.string.agent_avatar_cube_owl)
    "cube_core" -> tr(R.string.agent_avatar_cube_core)
    "head_bot" -> tr(R.string.agent_avatar_head_bot)
    "head_kitty" -> tr(R.string.agent_avatar_head_kitty)
    "head_tv" -> tr(R.string.agent_avatar_head_tv)
    "head_shiba" -> tr(R.string.agent_avatar_head_shiba)
    "head_frog" -> tr(R.string.agent_avatar_head_frog)
    "head_panda" -> tr(R.string.agent_avatar_head_panda)
    "head_dev" -> tr(R.string.agent_avatar_head_dev)
    "head_slime" -> tr(R.string.agent_avatar_head_slime)
    "sprout" -> tr(R.string.agent_avatar_sprout)
    "head_king" -> tr(R.string.agent_avatar_head_king)
    else -> id
}

private fun avatarMotionLabel(action: String): String = when (action) {
    "signature" -> tr(R.string.agent_avatar_signature)
    "roar" -> tr(R.string.agent_avatar_sig_roar)
    "fire_breath" -> tr(R.string.agent_avatar_sig_fire_breath)
    "pounce" -> tr(R.string.agent_avatar_sig_pounce)
    "king_roar" -> tr(R.string.agent_avatar_sig_king_roar)
    "laser_scan" -> tr(R.string.agent_avatar_sig_laser_scan)
    "purr_knead" -> tr(R.string.agent_avatar_sig_purr_knead)
    "tail_wag" -> tr(R.string.agent_avatar_sig_tail_wag)
    "hyper_hop" -> tr(R.string.agent_avatar_sig_hyper_hop)
    "foxfire" -> tr(R.string.agent_avatar_sig_foxfire)
    "idle" -> tr(R.string.agent_avatar_idle)
    "wave" -> tr(R.string.agent_avatar_wave)
    "thinking" -> tr(R.string.agent_avatar_thinking)
    "dispatch" -> tr(R.string.agent_avatar_dispatch)
    "working" -> tr(R.string.agent_avatar_working)
    "summarizing" -> tr(R.string.agent_avatar_summarizing)
    "approval" -> tr(R.string.agent_avatar_approval)
    "question" -> tr(R.string.agent_avatar_question)
    "done" -> tr(R.string.agent_avatar_done)
    "failed" -> tr(R.string.agent_avatar_failed)
    "stopped" -> tr(R.string.agent_avatar_stopped)
    "independent" -> tr(R.string.agent_avatar_independent)
    "dance" -> tr(R.string.agent_avatar_dance)
    "spin" -> tr(R.string.agent_avatar_spin)
    "jump" -> tr(R.string.agent_avatar_jump)
    "run" -> tr(R.string.agent_avatar_run)
    "squat" -> tr(R.string.agent_avatar_squat)
    "cartwheel" -> tr(R.string.agent_avatar_cartwheel)
    "bounce" -> tr(R.string.agent_avatar_bounce)
    "peek" -> tr(R.string.agent_avatar_peek)
    "shy" -> tr(R.string.agent_avatar_shy)
    "laugh" -> tr(R.string.agent_avatar_laugh)
    "angry" -> tr(R.string.agent_avatar_angry)
    "eat" -> tr(R.string.agent_avatar_eat)
    "sleep_yawn" -> tr(R.string.agent_avatar_sleep_yawn)
    "bow" -> tr(R.string.agent_avatar_bow)
    "nod" -> tr(R.string.agent_avatar_nod)
    "stretch" -> tr(R.string.agent_avatar_stretch)
    "cry" -> tr(R.string.agent_avatar_cry)
    "love" -> tr(R.string.agent_avatar_love)
    "surprised" -> tr(R.string.agent_avatar_surprised)
    "proud" -> tr(R.string.agent_avatar_proud)
    "confused" -> tr(R.string.agent_avatar_confused)
    "scared" -> tr(R.string.agent_avatar_scared)
    "clap" -> tr(R.string.agent_avatar_clap)
    "salute" -> tr(R.string.agent_avatar_salute)
    "peek_right" -> tr(R.string.agent_avatar_peek_right)
    "sing" -> tr(R.string.agent_avatar_sing)
    "flip" -> tr(R.string.agent_avatar_flip)
    "party" -> tr(R.string.agent_avatar_party)
    "coffee" -> tr(R.string.agent_avatar_coffee)
    "read" -> tr(R.string.agent_avatar_read)
    "search" -> tr(R.string.agent_avatar_search)
    "celebrate" -> tr(R.string.agent_avatar_celebrate)
    else -> action
}

/** 当前会话的像素头像编辑器：仅对本会话生效；点击「恢复默认」会清除并退回原工具图标。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentAvatarEditor(
    original: AgentIdentity,
    hasCustom: Boolean,
    dismiss: () -> Unit,
    save: (AgentIdentity, Visit) -> Unit,
    clear: () -> Unit,
) {
    var slot by rememberSaveable { mutableIntStateOf(original.portrait.coerceIn(0, PixelStack.characters.lastIndex)) }
    var name by rememberSaveable { mutableStateOf(original.name) }
    var bio by rememberSaveable { mutableStateOf(original.bio) }
    var record by rememberSaveable { mutableStateOf(original.growth?.encode()) }
    val key = LocalAvatarBridgeId.current + "/" + LocalSessionAvatarKey.current
    val growth = remember(record, key) { Growth.decode(record, key.hashCode()) }
    val isSprout = PixelStack.character(slot).id == "sprout"
    var preview by rememberSaveable { mutableStateOf("idle") }
    var dragYaw by remember { mutableStateOf<Float?>(null) }
    var play by remember { mutableIntStateOf(0) }
    var room by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val live = LocalAgentAvatarController.current
    val store = LocalAgentIdentities.current
    val alias = LocalSessionAvatarFallbackKey.current
    val session = LocalSessionAvatarKey.current
    val visit = remember(store, session, alias) { store?.friendships?.visit(session, alias) ?: Visit() }
    val previewFx = remember(live) {
        val snapshot = live?.director?.mind?.preview(SystemClock.uptimeMillis())
        if (snapshot == null) AgentAvatarController() else AgentAvatarController(snapshot)
    }
    val view = LocalView.current
    val palette = MaterialTheme.colorScheme
    val extras = SidekickThemeExtras.colors
    val haloAlpha = if (extras.isDark) 0.16f else 0.10f
    val choices = remember { PixelStack.characters.indices.toList() }
    var activeGroup by rememberSaveable { mutableIntStateOf(when {
        isSprout -> 2
        slot >= 27 -> 3
        slot >= 18 -> 2
        slot >= 9 -> 1
        else -> 0
    }) }
    val groupItems = when (activeGroup) {
        0 -> choices.filter { it in 0..8 }
        1 -> choices.filter { it in 9..17 }
        2 -> choices.filter { it in 18..26 || PixelStack.character(it).id == "sprout" }
        else -> choices.filter { it in 27..35 }
    }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (room) {
                AvatarRoom(original.copy(portrait = slot, growth = growth, name = name.ifBlank { original.name }),
                    visit, previewFx.director.mind) { room = false }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(R.string.agent_avatar_edit) + " · " + ToolVisuals.label(original.tool),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = { room = true }) { Text(tr(R.string.avatar_room)) }
                if (hasCustom) {
                    TextButton(onClick = clear) { Text(tr(R.string.agent_avatar_reset)) }
                }
            }
            Box(
                Modifier
                    .size(160.dp)
                    .background(
                        Brush.radialGradient(listOf(palette.primary.copy(alpha = haloAlpha), Color.Transparent)),
                        CircleShape,
                    )
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            dragYaw = (dragYaw ?: 0f) + dragAmount * 0.022f
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        previewFx.director.speciesId = PixelStack.character(slot).id
                        val dizzy = previewFx.tap()
                        if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
                    },
                contentAlignment = Alignment.Center,
            ) {
                key(play, slot) {
                    AgentAvatar(
                        identity = original.copy(portrait = slot, growth = growth),
                        size = 128.dp,
                        phase = preview,
                        yawOverride = dragYaw,
                        controller = previewFx,
                    )
                }
            }
            Text(
                tr(R.string.agent_avatar_drag_hint),
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurfaceVariant,
            )
            FeelingLabel(previewFx.director.mind, previewFx.wakeTick)
            GrowthControls(growth, isSprout) { activity, action ->
                record = growth.experience(activity).encode()
                previewFx.director.mind.learn(activity, SystemClock.uptimeMillis())
                preview = "idle"
                dragYaw = null
                previewFx.director.enqueue(listOf(AvatarReactionStep(action, 1400L)), AvatarPriority.USER)
                previewFx.touchWake()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { menu = true }) {
                        Text(tr(R.string.agent_avatar_motion) + " · " + avatarMotionLabel(preview))
                        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.padding(start = 2.dp).size(18.dp))
                    }
                    DropdownMenu(menu, { menu = false }) {
                        PixelStack.actions.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(avatarMotionLabel(action)) },
                                onClick = {
                                    preview = action; dragYaw = null; play++; menu = false
                                },
                            )
                        }
                    }
                }
                TextButton(onClick = {
                    dragYaw = null
                    previewFx.director.speciesId = PixelStack.character(slot).id
                    previewFx.onDemoScript()
                    SidekickHaptics.click(view)
                }) {
                    Text(tr(R.string.agent_avatar_demo_script))
                }
            }
            Row(
                Modifier.padding(top = 6.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeGroup == 0,
                    onClick = { activeGroup = 0 },
                    label = { Text(tr(R.string.agent_avatar_group_figurines)) },
                )
                FilterChip(
                    selected = activeGroup == 1,
                    onClick = { activeGroup = 1 },
                    label = { Text(tr(R.string.agent_avatar_group_creatures)) },
                )
                FilterChip(
                    selected = activeGroup == 2,
                    onClick = { activeGroup = 2 },
                    label = { Text(tr(R.string.agent_avatar_group_blocks)) },
                )
                FilterChip(
                    selected = activeGroup == 3,
                    onClick = { activeGroup = 3 },
                    label = { Text(tr(R.string.agent_avatar_group_heads)) },
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groupItems.chunked(5).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        rowItems.forEach { index ->
                            val label = avatarCharacterLabel(PixelStack.character(index).id)
                            val selectedAvatar = slot == index
                            Box(
                                Modifier
                                    .size(58.dp)
                                    .semantics { contentDescription = label; selected = selectedAvatar }
                                    .clip(CircleShape)
                                    .then(if (selectedAvatar) Modifier.border(2.dp, palette.primary, CircleShape) else Modifier)
                                    .clickable {
                                        slot = index; dragYaw = null; play++
                                        previewFx.director.speciesId = PixelStack.character(index).id
                                        previewFx.tap()
                                        SidekickHaptics.tick(view)
                                    }
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                AgentAvatar(original.copy(portrait = index, growth = growth), 52.dp)
                                if (selectedAvatar) Surface(
                                    Modifier.align(Alignment.BottomEnd),
                                    shape = CircleShape,
                                    color = palette.primary,
                                    border = BorderStroke(1.5.dp, palette.surfaceContainerLow),
                                ) {
                                    Icon(Icons.Rounded.Check, null, Modifier.padding(2.dp).size(13.dp), tint = palette.onPrimary)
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
                        label = { Text(tr(R.string.agent_avatar_nickname)) },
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
                        label = { Text(tr(R.string.agent_avatar_bio)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
            Text(
                tr(R.string.agent_avatar_local),
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
            )
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = name.isNotBlank(),
                onClick = {
                    live?.let {
                        previewFx.director.mind.applyTo(it.director.mind, SystemClock.uptimeMillis())
                        it.touchWake()
                    }
                    save(original.copy(portrait = slot, name = name.trim(), bio = bio.trim(),
                        growth = growth), visit)
                },
            ) { Text(tr(R.string.agent_avatar_apply)) }
        }
    }
}
