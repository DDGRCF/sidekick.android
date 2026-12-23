package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

/**
 * Shared visual grammar for every screen and sub-page under Settings.
 *
 * One card shape (14dp), one control/button corner radius (12dp), one touch-target floor (48dp),
 * and one grouped-container rhythm keep top-level rows, switches, copy rows, and action buttons
 * visually consistent across every settings sub-section.
 */
internal object SettingsTokens {
    val CardShape = RoundedCornerShape(14.dp)
    val ControlShape = RoundedCornerShape(12.dp)
    val MinActionHeight = 48.dp
    val HorizontalMargin = 16.dp
    val RowHorizontalPadding = 16.dp
    val CardContentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    val ActionRowSpacing = 8.dp
    val ButtonContentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    val LeadingIconSize = 20.dp
    val ButtonIconSize = 18.dp
}

internal enum class SettingsAction { Primary, Secondary, Quiet, Destructive }

@Composable
internal fun SettingsButton(
    action: SettingsAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val target = modifier.heightIn(min = SettingsTokens.MinActionHeight)
    val palette = when (action) {
        SettingsAction.Primary -> ButtonDefaults.buttonColors()
        SettingsAction.Quiet -> ButtonDefaults.textButtonColors()
        SettingsAction.Destructive -> ButtonDefaults.buttonColors(
            containerColor = colors.errorContainer, contentColor = colors.onErrorContainer,
        )
        SettingsAction.Secondary -> ButtonDefaults.buttonColors(
            containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
        )
    }
    Button(
        onClick = onClick, modifier = target, enabled = enabled,
        shape = SettingsTokens.ControlShape, contentPadding = SettingsTokens.ButtonContentPadding,
        elevation = null, colors = palette, content = content,
    )
}

@Composable
internal fun SettingsSectionTitle(
    title: String,
    trailing: String? = null,
    isFirst: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = if (isFirst) 8.dp else 20.dp,
                bottom = 8.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = SettingsTokens.CardShape,
        border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsTokens.HorizontalMargin),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun SettingsRowDivider(insetWithIcon: Boolean = false) {
    HairlineDivider(
        modifier = Modifier.padding(
            start = if (insetWithIcon) 50.dp else 16.dp,
            end = 16.dp,
        ),
    )
}

@Composable
internal fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    trailingIcon: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
    trailingBadge: String? = null,
    trailingBadgeColor: Color = MaterialTheme.colorScheme.secondary,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                SidekickHaptics.tick(view)
                onClick()
            }
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(SettingsTokens.LeadingIconSize),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingBadge.isNullOrBlank()) {
            Text(
                text = trailingBadge,
                style = MaterialTheme.typography.labelMedium,
                color = trailingBadgeColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                SidekickHaptics.tick(view)
                onCheckedChange(!checked)
            }
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (icon == null) 12.dp else 14.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.size(SettingsTokens.LeadingIconSize),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = { next ->
                SidekickHaptics.tick(view)
                onCheckedChange(next)
            },
        )
    }
}

@Composable
internal fun SettingsCopyRow(
    icon: ImageVector,
    label: String,
    value: String,
    canCopy: Boolean,
    onCopy: () -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (canCopy) {
                    Modifier.clickable {
                        SidekickHaptics.tick(view)
                        onCopy()
                    }
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = 60.dp)
            .padding(start = SettingsTokens.RowHorizontalPadding, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SettingsTokens.LeadingIconSize),
        )
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canCopy) {
            IconButton(
                onClick = {
                    SidekickHaptics.tick(view)
                    onCopy()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = tr(R.string.docklet_copy_2, label),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
