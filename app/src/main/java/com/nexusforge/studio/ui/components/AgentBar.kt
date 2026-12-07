package com.nexusforge.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nexusforge.studio.data.AgentMode
import com.nexusforge.studio.data.core.Heuristics

private fun modeIcon(m: AgentMode): ImageVector = when (m) {
    AgentMode.AUTO -> Icons.Default.AutoAwesome
    AgentMode.PLAN -> Icons.Default.Checklist
    AgentMode.ASK -> Icons.Default.Lock
}

/**
 * The strip above the input: how much freedom the agent has (Auto / Plan first / Ask only), how hard it thinks,
 * how full the context is, and export. Horizontally scrollable so it never crowds a narrow phone.
 */
@Composable
fun AgentBar(
    mode: AgentMode,
    onMode: (AgentMode) -> Unit,
    thinking: String,
    onThinking: (String) -> Unit,
    contextTokens: Int,
    showExport: Boolean,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        var modeMenu by remember { mutableStateOf(false) }
        Box {
            BarChip(modeIcon(mode), mode.label, highlighted = mode != AgentMode.AUTO) { modeMenu = true }
            DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                for (m in AgentMode.entries) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(modeIcon(m), null, modifier = Modifier.size(18.dp)) },
                        text = { Column { Text(m.label, style = MaterialTheme.typography.bodyMedium); Text(m.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                        trailingIcon = { if (m == mode) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) },
                        onClick = { modeMenu = false; onMode(m) }
                    )
                }
            }
        }
        var thinkMenu by remember { mutableStateOf(false) }
        Box {
            BarChip(Icons.Default.Lightbulb, "Think: $thinking", highlighted = thinking != "auto") { thinkMenu = true }
            DropdownMenu(expanded = thinkMenu, onDismissRequest = { thinkMenu = false }) {
                for (l in listOf("auto", "low", "medium", "high")) {
                    DropdownMenuItem(
                        text = { Text(l.replaceFirstChar { it.uppercase() }) },
                        trailingIcon = { if (l == thinking) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) },
                        onClick = { thinkMenu = false; onThinking(l) }
                    )
                }
            }
        }
        if (contextTokens > 0) {
            Text(
                "ctx ${Heuristics.humanTokens(contextTokens)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (contextTokens > 60_000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showExport) BarChip(Icons.Default.Share, "Share chat", highlighted = false, onClick = onExport)
    }
}

@Composable
private fun BarChip(icon: ImageVector, label: String, highlighted: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = shape,
        color = if (highlighted) tint.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = if (highlighted) BorderStroke(1.dp, tint.copy(alpha = 0.4f)) else null,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
            Spacer(Modifier.width(0.dp))
        }
    }
}

/** Slash-command prompt templates. Typing "/" in the input offers them. */
data class SlashCommand(val command: String, val label: String, val prompt: String)

val SLASH_COMMANDS = listOf(
    SlashCommand("/review", "Review the code", "Review this project like a senior engineer. List the most important bugs, risks and improvements, ordered by impact, with file and line references."),
    SlashCommand("/fix", "Find and fix a bug", "Find and fix the bug described here, explain the root cause, and make the smallest correct change: "),
    SlashCommand("/tests", "Write tests", "Write meaningful tests for the most important logic in this project, matching the existing test style and tooling. Put them in the right folder."),
    SlashCommand("/explain", "Explain the codebase", "Explain how this project is structured and how the main flow works. Start with a short overview, then the key files."),
    SlashCommand("/refactor", "Refactor safely", "Refactor the code below for readability and structure without changing behavior. Make small, safe edits and update every reference: "),
    SlashCommand("/readme", "Write a README", "Write or improve README.md for this project: what it is, how to build and run it, and the folder layout. Base it on the real files."),
    SlashCommand("/feature", "Add a feature", "Implement this feature end to end, following the project's conventions. Plan briefly, then make the changes: "),
    SlashCommand("/commit", "Commit message", "Summarize everything that changed in this conversation as a clear commit message (subject line, then bullet points).")
)
