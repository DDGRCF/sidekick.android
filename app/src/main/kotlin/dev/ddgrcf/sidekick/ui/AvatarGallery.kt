package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.RoomModels
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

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

private class AvatarSection(val title: Int, catalog: List<Int>, val featured: List<Int>) {
    private val all = featured + (catalog - featured.toSet())

    fun visible(selected: Int, expanded: Boolean): List<Int> = when {
        expanded -> all
        selected in all && selected !in featured -> featured.dropLast(1) + selected
        else -> featured
    }
}

private val groups = listOf(
    AvatarSection(R.string.agent_avatar_group_figurines, RoomModels.dolls, listOf(3, 4, 5)),
    AvatarSection(R.string.agent_avatar_group_creatures, RoomModels.animals, listOf(14, 15, 16)),
    AvatarSection(R.string.agent_avatar_group_blocks, RoomModels.blocks, listOf(18, 20, 25)),
    AvatarSection(R.string.agent_avatar_group_heads, RoomModels.cubeDolls, listOf(28, 30, 32)),
)

internal fun avatarGroup(slot: Int) = RoomModels.section(slot)

@Composable
internal fun AvatarGallery(
    identity: AgentIdentity, group: Int, changeGroup: (Int) -> Unit, choose: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        groups.forEachIndexed { index, section ->
            val active = group == index
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(active, role = Role.Tab) { changeGroup(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(tr(section.title), Modifier.padding(vertical = 10.dp),
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    style = if (active) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                if (active) Spacer(Modifier.align(Alignment.BottomCenter).size(24.dp, 3.dp)
                    .background(colors.primary, CircleShape))
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        val columns = 3
        val space = 12.dp
        val tile = minOf(112.dp, (maxWidth - space * (columns - 1)) / columns)
        Column(Modifier.align(Alignment.TopCenter).selectableGroup(), verticalArrangement = Arrangement.spacedBy(space)) {
            for (row in groups[group].visible(identity.portrait, expanded).chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(space)) {
                    for (slot in row) {
                        val actor = PixelStack.character(slot)
                        val label = avatarCharacterLabel(actor.id)
                        val selected = slot == identity.portrait
                        val base = lerp(colors.surface, Color(actor.bgArgb), if (SidekickThemeExtras.colors.isDark) 0.09f else 0.62f)
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier.size(tile).clip(shape).background(if (selected) colors.primaryContainer else base)
                                .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                                .selectable(selected, role = Role.RadioButton) { choose(slot) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            AgentAvatar(identity.copy(portrait = slot), tile * 0.9f)
                            if (selected) Icon(Icons.Rounded.Check, null,
                                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(16.dp)
                                    .background(colors.primary, CircleShape).padding(2.dp),
                                tint = colors.onPrimary)
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(tr(if (expanded) R.string.avatar_fewer else R.string.avatar_more))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
    }
}
