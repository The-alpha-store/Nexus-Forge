package com.nexusforge.studio.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nexusforge.studio.data.AgentMode
import com.nexusforge.studio.data.core.Heuristics
import com.nexusforge.studio.ui.theme.SuccessGreen

/**
 * One rounded composer card, the pattern GitHub Copilot and Antigravity settled on: the text on top,
 * a toolbar underneath holding what shapes the answer (mode, model, thinking), then context and send.
 * The text field is a borderless BasicTextField so the card, not the field, carries the outline.
 */
@Composable
fun ChatInputBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    isRunning: Boolean,
    mode: AgentMode,
    onMode: (AgentMode) -> Unit,
    thinking: String,
    onThinking: (String) -> Unit,
    modelLabel: String,
    modelReady: Boolean,
    onPickModel: () -> Unit,
    contextTokens: Int,
    onMention: () -> Unit,
    /** Opens the picture picker; the button is hidden when null. */
    onAttach: (() -> Unit)? = null,
    /** True when pictures are waiting, so a message with no text can still be sent. */
    hasAttachments: Boolean = false,
    modifier: Modifier = Modifier,
    topStrip: @Composable () -> Unit = {}
) {
    val canSend = !isRunning && (value.text.isNotBlank() || hasAttachments)
    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 8.dp)) {
        topStrip()
        // One quiet line at rest; opens to two rows once you start typing, like Claude's composer.
        var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        val expanded = focused || value.text.isNotEmpty() || hasAttachments
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!expanded && onAttach != null) PlusButton(onAttach)
                    Box(Modifier.weight(1f).padding(horizontal = 12.dp).heightIn(min = 40.dp, max = 168.dp), contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty()) {
                            Text(
                                if (isRunning) "Nexus is working…" else "Ask Nexus",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                        )
                    }
                    if (!expanded) SendButton(canSend, isRunning, onSend, onStop)
                }
                if (expanded) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onAttach != null) PlusButton(onAttach)
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) { ModelPill(modelLabel, thinking, modelReady, onPickModel) }
                        if (contextTokens > 0) ContextRing(contextTokens)
                        SendButton(canSend, isRunning, onSend, onStop)
                    }
                }
            }
        }
    }
}

/** Agent mode and thinking level, shown in the + sheet so the composer stays clean. */
@Composable
fun RunOptions(mode: AgentMode, onMode: (AgentMode) -> Unit, thinking: String, onThinking: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ThinkChip(thinking, onThinking)
        ModeChip(mode, onMode)
    }
}

@Composable
private fun PlusButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Default.Add, contentDescription = "Attach and options") }
}

@Composable
private fun ModelPill(label: String, thinking: String, ready: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!ready) Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(thinking.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A small ring that fills as the conversation grows, with the token estimate beside it. */
@Composable
private fun ContextRing(tokens: Int) {
    val frac = (tokens / 128_000f).coerceIn(0f, 1f)
    val hot = tokens > 90_000
    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CircularProgressIndicator(
            progress = { frac.coerceAtLeast(0.04f) },
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = if (hot) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Text(Heuristics.humanTokens(tokens), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SendButton(canSend: Boolean, isRunning: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    val active = canSend || isRunning
    val brush = SolidColor(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(brush).clickable(enabled = active) { if (isRunning) onStop() else onSend() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (isRunning) Icons.Default.Stop else Icons.Default.ArrowUpward,
            contentDescription = if (isRunning) "Stop" else "Send",
            tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
    }
}
