package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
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

// Punch the prompt through the plate so the same glyph works on every toolbar surface.
internal val TerminalIcon: ImageVector by lazy {
    val outline = "M7 3 H17 Q22.75 3 22.75 8.75 V15.25 Q22.75 21 17 21 H7 " +
        "Q1.25 21 1.25 15.25 V8.75 Q1.25 3 7 3 Z " +
        "M5.6 8.45 Q4.6 7.25 6.1 7.25 H7.9 Q8.6 7.25 9.2 7.9 L12.3 11.2 " +
        "Q13.05 12 12.3 12.8 L9.2 16.1 Q8.6 16.75 7.9 16.75 H6.1 " +
        "Q4.6 16.75 5.6 15.55 L8.95 12 Z " +
        "M12.5 16.75 Q11.65 16.75 12.2 16 L13.55 14.55 Q13.9 14.2 14.5 14.2 " +
        "H18 Q18.85 14.2 18.85 15.05 V15.9 Q18.85 16.75 18 16.75 Z"
    ImageVector.Builder("OmsTerminal", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = PathParser().parsePathString(outline).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        )
        .build()
}
