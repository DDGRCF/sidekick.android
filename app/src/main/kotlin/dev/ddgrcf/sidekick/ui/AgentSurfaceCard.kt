package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeQuestionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi

@Composable
internal fun AgentSurfaceCard(
    request: RuntimeRequestUi,
    modifier: Modifier,
    submit: (List<RuntimeAnswerInput>, Boolean) -> Unit,
) {
    val form = remember(request) { A2uiForm.parse(request) }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().testTag("agent_surface"),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, SidekickThemeExtras.colors.hairline),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(R.string.chat_local_tool), modifier = Modifier.weight(1f),
                    color = colors.primary, style = MaterialTheme.typography.labelLarge,
                )
                RequestCountdown(request.deadlineMs)
                if (request.dismissible) {
                    TextButton(onClick = { submit(emptyList(), true) }) { Text(tr(R.string.docklet_cancel)) }
                }
            }
            if (form == null) {
                Text(tr(R.string.chat_invalid_surface))
                return@Column
            }
            for (node in form.ordered) {
                when (node.type) {
                    "Text" -> Text(
                        text = node.properties["text"].toString(),
                        style = when (node.properties["variant"]) {
                            "h2" -> MaterialTheme.typography.titleLarge
                            "caption" -> MaterialTheme.typography.bodySmall
                            else -> MaterialTheme.typography.bodyLarge
                        },
                        color = if (node.properties["variant"] == "caption") colors.onSurfaceVariant else colors.onSurface,
                    )
                    "Divider" -> HorizontalDivider(color = SidekickThemeExtras.colors.hairline)
                    "TextField", "ChoicePicker" -> AgentField(request, request.questions.first { it.id == node.id })
                    "Button" -> {
                        val button = request.questions.last().options.first { it.id == node.id }
                        val enabled = request.validAnswers(form.answers(node.id))
                        val click = {
                            val now = System.currentTimeMillis()
                            form.event(node.id, now)?.let { form.respond(it, now, submit) }
                            Unit
                        }
                        val bounds = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("agent_action_${node.id}")
                        if (form.actions.keys.first() == node.id) {
                            Button(onClick = click, enabled = enabled, modifier = bounds) { Text(button.label) }
                        } else {
                            OutlinedButton(onClick = click, enabled = enabled, modifier = bounds) { Text(button.label) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentField(request: RuntimeRequestUi, question: RuntimeQuestionUi) {
    val id = question.id
    if (question.options.isEmpty()) {
        OutlinedTextField(
            value = request.custom[id].orEmpty(),
            onValueChange = { if (it.toByteArray().size <= 4096) request.custom[id] = it },
            label = { Text(question.question) },
            modifier = Modifier.fillMaxWidth().testTag("agent_field_$id"),
            maxLines = 4,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(question.question, style = MaterialTheme.typography.titleSmall)
        val picked = request.selections[id].orEmpty()
        val extras = SidekickThemeExtras.colors
        question.options.forEach { option ->
            val selected = option.id in picked
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f),
                border = BorderStroke(
                    width = if (selected) 1.dp else 0.5.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(
                        selected = selected,
                        role = if (question.multiSelect) Role.Checkbox else Role.RadioButton,
                        onClick = {
                            request.selections[id] = when {
                                !question.multiSelect -> setOf(option.id)
                                selected -> picked - option.id
                                else -> picked + option.id
                            }
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (question.multiSelect) Checkbox(selected, null) else RadioButton(selected, null)
                    Text(
                        option.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
