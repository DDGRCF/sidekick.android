package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth

@Composable
internal fun GrowthControls(growth: Growth, sprout: Boolean, experience: (Activity, String) -> Unit) {
    Text(
        tr(if (sprout) R.string.sprout_progress else R.string.avatar_progress, growth.steps),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({ experience(Activity.STUDY, "read") }, { Text(tr(R.string.sprout_study)) })
        AssistChip({ experience(Activity.TRAIN, "hyper_hop") }, { Text(tr(R.string.sprout_train)) })
        AssistChip({ experience(Activity.BOND, "love") }, { Text(tr(R.string.sprout_bond)) })
    }
}
