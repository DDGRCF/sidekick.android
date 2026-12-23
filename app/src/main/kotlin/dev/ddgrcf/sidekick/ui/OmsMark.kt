package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import dev.ddgrcf.sidekick.R

/** Crop the adaptive icon's 108-unit layers to the 72-unit project mark. */
@Composable
internal fun OmsMark(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(24))) {
        val layer = Modifier.fillMaxSize().scale(1.5f)
        Image(painterResource(R.drawable.ic_launcher_background), null, layer)
        Image(painterResource(R.drawable.ic_launcher_foreground), null, layer)
    }
}
