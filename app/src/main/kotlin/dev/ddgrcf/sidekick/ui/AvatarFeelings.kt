package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.behavior.CompanionMind
import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.motion.behavior.Temperament
import dev.ddgrcf.sidekick.motion.behavior.Familiarity
import kotlinx.coroutines.delay

internal fun Feeling.label() = tr(when (this) {
    Feeling.CALM -> R.string.avatar_calm
    Feeling.HAPPY -> R.string.avatar_happy
    Feeling.CURIOUS -> R.string.avatar_curious
    Feeling.WORRIED -> R.string.avatar_worried
    Feeling.TIRED -> R.string.avatar_tired
})

internal fun Familiarity.label() = tr(when (this) {
    Familiarity.NEW -> R.string.avatar_new
    Familiarity.FAMILIAR -> R.string.avatar_familiar
    Familiarity.CLOSE -> R.string.avatar_close
})

@Composable
internal fun FeelingLabel(mind: CompanionMind, tick: Int, traits: Temperament) {
    val owner = LocalLifecycleOwner.current
    val feeling by produceState(mind.feeling(SystemClock.uptimeMillis()), mind, tick, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = mind.feeling(SystemClock.uptimeMillis())
                delay(2000)
            }
        }
    }
    val nature = tr(when {
        maxOf(traits.energy, traits.sociability, traits.curiosity) < 0.52f -> R.string.avatar_trait_quiet
        traits.energy >= maxOf(traits.sociability, traits.curiosity) -> R.string.avatar_trait_active
        traits.sociability >= traits.curiosity -> R.string.avatar_trait_social
        else -> R.string.avatar_trait_curious
    })
    Text("$nature · ${feeling.label()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
