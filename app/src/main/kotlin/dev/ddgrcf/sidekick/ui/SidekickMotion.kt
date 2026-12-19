package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

internal object SidekickMotion {
    const val Press = 110
    const val Control = 160
    const val Swap = 180
    const val Disclosure = 220
    const val Page = 260

    fun page(back: Boolean): ContentTransform {
        val direction = if (back) -1 else 1
        val enter = slideInHorizontally(tween(Page, easing = FastOutSlowInEasing)) { direction * it / 10 } +
            fadeIn(tween(Swap))
        val exit = slideOutHorizontally(tween(Disclosure)) { -direction * it / 20 } + fadeOut(tween(Control))
        return enter togetherWith exit
    }
}
