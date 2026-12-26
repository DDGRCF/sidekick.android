package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth

@Composable
internal fun GrowthControls(
    growth: Growth, sprout: Boolean, preview: Int, select: (Int) -> Unit,
    experience: (Activity, String) -> Unit,
) {
    val stages = listOf(R.string.growth_young, R.string.growth_growing, R.string.growth_mature,
        R.string.growth_awake, R.string.growth_mythic)
    val form = growth.form
    Text(tr(R.string.growth_status, tr(stages[form.stage]), growth.ageDays, growth.tasks),
        style = MaterialTheme.typography.titleSmall)
    LinearProgressIndicator(progress = { form.maturity }, modifier = Modifier.fillMaxWidth())
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in -1..4) {
            FilterChip(selected = preview == i, onClick = { select(i) },
                modifier = Modifier.testTag("growth_stage_$i"),
                label = { Text(tr(if (i < 0) R.string.growth_current else stages[i])) })
        }
    }
    Text(if (preview >= 0) tr(R.string.growth_preview, tr(stages[preview])) else tr(R.string.growth_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
