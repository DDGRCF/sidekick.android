package dev.ddgrcf.sidekick.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.ThemeMode

@Composable
internal fun AppearanceChoices(theme: ThemeMode, setTheme: (String) -> Unit) {
    ChoiceRow(Icons.Outlined.Contrast, tr(R.string.docklet_theme), theme.key,
        ThemeMode.entries.map { it.key to it.label }, setTheme)

    if (Build.VERSION.SDK_INT < 33) return
    val manager = LocalContext.current.getSystemService(LocaleManager::class.java) ?: return
    val locales = LocalConfiguration.current.locales
    // 显式选择与系统相同的语言时，系统可能不发配置变更。返回设置时也重新读取系统偏好。
    var preferred by remember(manager, locales) { mutableStateOf(manager.applicationLocales) }
    LifecycleResumeEffect(manager) {
        preferred = manager.applicationLocales
        onPauseOrDispose { }
    }
    val language = when (preferred.get(0)?.language) {
        "zh" -> "zh-Hans"
        "en" -> "en"
        else -> ""
    }
    SettingsRowDivider(insetWithIcon = true)
    ChoiceRow(Icons.Outlined.Translate, tr(R.string.docklet_language), language,
        listOf("" to tr(R.string.docklet_follow_system), "zh-Hans" to "简体中文", "en" to "English")) { tag ->
        val next = LocaleList.forLanguageTags(tag)
        manager.applicationLocales = next
        preferred = next
    }
}

@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    current: String,
    choices: List<Pair<String, String>>,
    select: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingsNavigationRow(
            icon = icon,
            title = title,
            trailingBadge = choices.first { it.first == current }.second,
            trailingBadgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
            trailingIcon = Icons.Rounded.ExpandMore,
            onClick = { open = true },
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false },
                modifier = Modifier.widthIn(min = 184.dp), shape = SettingsTokens.ControlShape) {
                for ((key, label) in choices) {
                    val active = key == current
                    DropdownMenuItem(
                        text = { Text(label) },
                        modifier = Modifier.semantics { selected = active },
                        trailingIcon = {
                            if (active) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.secondary)
                        },
                        onClick = {
                            open = false
                            if (!active) select(key)
                        },
                    )
                }
            }
        }
    }
}
