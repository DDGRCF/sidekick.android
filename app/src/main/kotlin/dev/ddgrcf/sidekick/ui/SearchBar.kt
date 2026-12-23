package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

// Keep both bars measured at their final width while the IME animates.
@Composable
internal fun SearchBarTransition(searching: Boolean, content: @Composable (Boolean) -> Unit) {
    AnimatedContent(
        targetState = searching,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            val sign = if (targetState) 1 else -1
            val enter = fadeIn(tween(SidekickMotion.Swap)) +
                slideInHorizontally(tween(SidekickMotion.Swap)) { sign * it / 40 }
            val exit = fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { -sign * it / 40 }
            (enter togetherWith exit).using(null)
        },
        label = "searchBar",
    ) { active -> content(active) }
}

/**
 * Unified search input harmonised with Sidekick's surface hierarchy.
 *
 * Uses `surfaceContainerLow` in light mode and `surfaceContainer` in dark mode so it lifts
 * subtly off both page backgrounds and ModalBottomSheets without looking heavy. Tapping
 * anywhere on the bar focuses the input; inline metadata (`trailingContent`) sits left of
 * the clear chip.
 */
@Composable
internal fun SidekickSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    focusRequester: FocusRequester? = null,
    clearContentDescription: String = tr(R.string.docklet_clear_search),
    fieldTestTag: String? = null,
    onSearch: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val internalFocus = remember { FocusRequester() }
    val activeFocus = focusRequester ?: internalFocus
    val tapInteraction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }

    val containerColor = if (extras.isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor by animateColorAsState(
        targetValue = if (focused) MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f) else extras.hairline,
        animationSpec = tween(150),
        label = "search_border_color",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) 1.dp else 0.5.dp,
        animationSpec = tween(150),
        label = "search_border_width",
    )
    val iconTint by animateColorAsState(
        targetValue = if (focused) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(150),
        label = "search_icon_tint",
    )

    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(
                interactionSource = tapInteraction,
                indication = null,
            ) {
                runCatching { activeFocus.requestFocus() }
                keyboardController?.show()
            },
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { if (onSearch != null) onSearch() else keyboardController?.hide() },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(activeFocus)
                        .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
                        .onFocusChanged { focused = it.isFocused },
                )
            }
            Row(
                modifier = Modifier.animateContentSize(tween(140), alignment = Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (trailingContent != null) {
                    Spacer(Modifier.width(4.dp))
                    trailingContent()
                }
                if (value.isEmpty()) {
                    Spacer(Modifier.width(8.dp))
                } else {
                    IconButton(
                        onClick = {
                            SidekickHaptics.tick(view)
                            onValueChange("")
                            onClear?.invoke()
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(20.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = clearContentDescription,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * In-place top-bar search row. Matches `ChatComposer`'s 24dp pill shape and
 * replaces the title bar content smoothly instead of pushing a second row below it.
 */
@Composable
internal fun SidekickTopSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    closeContentDescription: String = tr(R.string.docklet_close_search),
    barHeight: Dp = 64.dp,
    fieldTestTag: String? = null,
    onSearch: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    fieldTrailingContent: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val view = LocalView.current
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .padding(start = 4.dp, end = if (actions != null) 4.dp else 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    SidekickHaptics.tick(view)
                    onClose()
                },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = closeContentDescription,
                )
            }
            SidekickSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = placeholder,
                shape = RoundedCornerShape(24.dp),
                focusRequester = focusRequester,
                fieldTestTag = fieldTestTag,
                onSearch = onSearch,
                onClear = onClear,
                trailingContent = fieldTrailingContent,
                modifier = Modifier.weight(1f),
            )
            if (actions != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}
