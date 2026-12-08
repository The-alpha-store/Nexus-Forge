package com.nexusforge.studio.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.studio.data.core.FlowLayout
import com.nexusforge.studio.data.core.UiSpec
import com.nexusforge.studio.data.core.UiSpecParser
import com.nexusforge.studio.data.core.UrlPolicy
import com.nexusforge.studio.ui.components.CodeCard
import com.nexusforge.studio.ui.theme.ErrorRed
import com.nexusforge.studio.ui.theme.SuccessGreen
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** What interactive pieces of a reply can do to the conversation. Provided once, at the app root. */
class ChatActions(
    /** Sends text as the user's next message (a tapped choice, a submitted form). */
    val send: (String) -> Unit = {},
    /** False while the agent is busy, so a tap can't queue a second request. */
    val canSend: Boolean = true
)

val LocalChatActions = staticCompositionLocalOf { ChatActions() }

private val AMBER = Color(0xFFF59E0B)
private val CHART_COLORS = listOf(Color(0xFFFF8A2B), Color(0xFF4F8CFF), Color(0xFF34C77B), Color(0xFFB36BFF), Color(0xFFFF5C7A), Color(0xFF2CC7D0))

/**
 * Entry point for a ```ui fenced block. While the block is still streaming in nothing is parsed (a half-written
 * JSON object would be rejected and flicker); once complete it is validated and drawn natively. Anything that
 * doesn't validate is shown as a normal code card, so a bad block never hides what the model wrote.
 */
@Composable
fun UiBlock(json: String, open: Boolean) {
    if (open) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text("Preparing interactive block…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val spec = remember(json) { UiSpecParser.parse(json) }
    if (spec == null) {
        CodeCard(code = json, language = "json", title = "Interactive block (couldn't be rendered)", showShare = false, modifier = Modifier.padding(vertical = 4.dp))
        return
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        when (spec) {
            is UiSpec.Choices -> ChoicesBlock(spec, json)
            is UiSpec.Quiz -> QuizBlock(spec, json)
            is UiSpec.Chart -> ChartBlock(spec)
            is UiSpec.Steps -> StepsBlock(spec, json)
            is UiSpec.Flow -> FlowBlock(spec)
            is UiSpec.Callout -> CalloutBlock(spec)
            is UiSpec.Expandable -> ExpandableBlock(spec, json)
            is UiSpec.Pick -> PickBlock(spec, json)
            is UiSpec.Slider -> SliderBlock(spec, json)
            is UiSpec.Toggle -> ToggleBlock(spec, json)
            is UiSpec.Button -> ButtonBlock(spec)
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun UiCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private fun fmt(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.2f".format(d)

/** Tap-to-reply options. The tapped text is sent as the user's next message. */
@Composable
private fun ChoicesBlock(spec: UiSpec.Choices, key: String) {
    val actions = LocalChatActions.current
    val primary = MaterialTheme.colorScheme.primary
    var picked by rememberSaveable(key) { mutableStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        spec.options.forEachIndexed { i, text ->
            val chosen = picked == i
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (chosen) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (chosen) primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().alpha(if (!chosen && picked >= 0) 0.5f else 1f)
                    .clickable(enabled = picked < 0 && actions.canSend) { picked = i; actions.send(text) }
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(if (chosen) Icons.Default.Check else Icons.Default.ChevronRight, null, tint = if (chosen) primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun QuizBlock(spec: UiSpec.Quiz, key: String) {
    var sel by rememberSaveable(key) { mutableStateOf(-1) }
    val answered = sel >= 0
    UiCard {
        Text(spec.question, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        spec.options.forEachIndexed { i, option ->
            val tone: Color? = when {
                !answered -> null
                i == spec.correct -> SuccessGreen
                i == sel -> ErrorRed
                else -> null
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = tone?.copy(alpha = 0.14f) ?: Color.Transparent,
                border = BorderStroke(1.dp, tone ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().clickable(enabled = !answered) { sel = i }
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background((tone ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) { Text(('A' + i).toString(), style = MaterialTheme.typography.labelSmall, color = tone ?: MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(option, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (tone != null) Icon(if (tone == SuccessGreen) Icons.Default.Check else Icons.Default.ErrorOutline, null, tint = tone, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (answered) {
            Text(
                if (sel == spec.correct) "Correct" else "Not quite. The answer is ${'A' + spec.correct}.",
                style = MaterialTheme.typography.labelLarge, color = if (sel == spec.correct) SuccessGreen else ErrorRed
            )
            if (spec.explanation.isNotBlank()) Text(spec.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { sel = -1 }) { Text("Try again", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

// ---- charts ---------------------------------------------------------------------------------

@Composable
private fun ChartBlock(spec: UiSpec.Chart) {
    val axis = MaterialTheme.colorScheme.outline
    UiCard {
        if (spec.title.isNotBlank()) Text(spec.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxWidth().height(if (spec.kind == "pie") 170.dp else 150.dp)) {
            when (spec.kind) {
                "pie" -> drawPie(spec)
                "line" -> drawLines(spec, axis)
                else -> drawBars(spec, axis)
            }
        }
        if (spec.kind == "pie") {
            val values = spec.series.first().values
            val total = values.filter { it > 0 }.sum().takeIf { it > 0 } ?: 1.0
            spec.labels.forEachIndexed { i, label ->
                val v = values.getOrNull(i) ?: return@forEachIndexed
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fmt(v)}  ·  ${(v.coerceAtLeast(0.0) / total * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                for (l in spec.labels) {
                    Text(l, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val all = spec.series.flatMap { it.values }
            Text("min ${fmt(all.min())}  ·  max ${fmt(all.max())}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (spec.series.any { it.name.isNotBlank() }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    spec.series.forEachIndexed { i, s ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                            Text(s.name.ifBlank { "Series ${i + 1}" }, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBars(spec: UiSpec.Chart, axis: Color) {
    val all = spec.series.flatMap { it.values }
    val maxV = maxOf(all.max(), 0.0)
    val minV = minOf(all.min(), 0.0)
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val n = spec.labels.size
    val slot = this.size.width / n
    val barW = slot * 0.7f / spec.series.size
    val zeroY = this.size.height - ((0.0 - minV) / range).toFloat() * this.size.height
    spec.series.forEachIndexed { si, s ->
        s.values.forEachIndexed { i, v ->
            val y = this.size.height - ((v - minV) / range).toFloat() * this.size.height
            drawRect(
                color = CHART_COLORS[si % CHART_COLORS.size],
                topLeft = Offset(i * slot + slot * 0.15f + si * barW, min(y, zeroY)),
                size = Size(barW, abs(zeroY - y).coerceAtLeast(1f))
            )
        }
    }
    drawLine(axis, Offset(0f, zeroY), Offset(this.size.width, zeroY), strokeWidth = 1f)
}

private fun DrawScope.drawLines(spec: UiSpec.Chart, axis: Color) {
    val all = spec.series.flatMap { it.values }
    val maxV = all.max()
    val minV = all.min()
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val n = spec.labels.size
    val pad = 10f
    fun x(i: Int) = if (n == 1) this.size.width / 2 else pad + i * (this.size.width - 2 * pad) / (n - 1)
    fun y(v: Double) = pad + (1f - ((v - minV) / range).toFloat()) * (this.size.height - 2 * pad)
    drawLine(axis, Offset(0f, this.size.height - 1f), Offset(this.size.width, this.size.height - 1f), strokeWidth = 1f)
    spec.series.forEachIndexed { si, s ->
        val color = CHART_COLORS[si % CHART_COLORS.size]
        val path = Path()
        s.values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        s.values.forEachIndexed { i, v -> drawCircle(color, radius = 5f, center = Offset(x(i), y(v))) }
    }
}

private fun DrawScope.drawPie(spec: UiSpec.Chart) {
    val values = spec.series.first().values.map { it.coerceAtLeast(0.0) }
    val total = values.sum().takeIf { it > 0 } ?: return
    val d = min(this.size.width, this.size.height)
    var start = -90f
    values.forEachIndexed { i, v ->
        val sweep = (v / total * 360.0).toFloat()
        drawArc(
            color = CHART_COLORS[i % CHART_COLORS.size], startAngle = start, sweepAngle = sweep, useCenter = true,
            topLeft = Offset((this.size.width - d) / 2f, (this.size.height - d) / 2f), size = Size(d, d)
        )
        start += sweep
    }
}

// ---- guided content ---------------------------------------------------------------------------

@Composable
private fun StepsBlock(spec: UiSpec.Steps, key: String) {
    var cur by rememberSaveable(key) { mutableStateOf(0) }
    val n = spec.steps.size
    val step = spec.steps[cur.coerceIn(0, n - 1)]
    UiCard {
        if (spec.title.isNotBlank()) Text(spec.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text("Step ${cur + 1} of $n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { (cur + 1f) / n }, modifier = Modifier.fillMaxWidth())
        Text(step.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        if (step.body.isNotBlank()) MarkdownText(step.body.replace("```ui", "```json"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { cur = (cur - 1).coerceAtLeast(0) }, enabled = cur > 0) { Text("Back", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { cur = (cur + 1).coerceAtMost(n - 1) }, enabled = cur < n - 1) { Text("Next", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** A simple top-to-bottom flow diagram: nodes grouped in layers by longest path, edge labels listed below. */
@Composable
private fun FlowBlock(spec: UiSpec.Flow) {
    val layers = remember(spec) { FlowLayout.layers(spec.nodes, spec.edges) }
    val primary = MaterialTheme.colorScheme.primary
    val names = remember(spec) { spec.nodes.associate { it.id to it.label } }
    UiCard {
        if (spec.title.isNotBlank()) Text(spec.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        layers.forEachIndexed { li, layer ->
            if (li > 0) Text("↓", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                for (node in layer) {
                    Surface(shape = RoundedCornerShape(10.dp), color = primary.copy(alpha = 0.12f), border = BorderStroke(1.dp, primary.copy(alpha = 0.5f))) {
                        Text(node.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
        val labelled = spec.edges.filter { it.label.isNotBlank() }
        if (labelled.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (e in labelled) {
                    Text("${names[e.from]} → ${names[e.to]}: ${e.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CalloutBlock(spec: UiSpec.Callout) {
    val color = when (spec.tone) { "warning" -> AMBER; "success" -> SuccessGreen; "error" -> ErrorRed; else -> MaterialTheme.colorScheme.primary }
    val icon = when (spec.tone) { "warning" -> Icons.Default.Warning; "success" -> Icons.Default.Check; "error" -> Icons.Default.ErrorOutline; else -> Icons.Default.Info }
    Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.10f), border = BorderStroke(1.dp, color.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (spec.title.isNotBlank()) Text(spec.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (spec.body.isNotBlank()) MarkdownText(spec.body.replace("```ui", "```json"))
            }
        }
    }
}

@Composable
private fun ExpandableBlock(spec: UiSpec.Expandable, key: String) {
    var open by rememberSaveable(key) { mutableStateOf(spec.open) }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(spec.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
            }
            if (open && spec.body.isNotBlank()) Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { MarkdownText(spec.body.replace("```ui", "```json")) }
        }
    }
}

// ---- controls ---------------------------------------------------------------------------------

@Composable
private fun SubmitButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun PickBlock(spec: UiSpec.Pick, key: String) {
    val actions = LocalChatActions.current
    var sel by rememberSaveable(key) { mutableStateOf(-1) }
    var sent by rememberSaveable(key) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    UiCard {
        if (spec.label.isNotBlank()) Text(spec.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        if (spec.kind == "radio") {
            spec.options.forEachIndexed { i, o ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !sent) { sel = i }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = sel == i, onClick = { sel = i }, enabled = !sent)
                    Text(o, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !sent) {
                    Text(spec.options.getOrNull(sel) ?: "Choose…", style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    spec.options.forEachIndexed { i, o -> DropdownMenuItem(text = { Text(o) }, onClick = { sel = i; menu = false }) }
                }
            }
        }
        if (spec.submit != null) {
            SubmitButton(spec.submit, enabled = sel >= 0 && !sent && actions.canSend) {
                sent = true
                actions.send((spec.label.ifBlank { "Selection" }) + ": " + spec.options[sel])
            }
        }
    }
}

@Composable
private fun SliderBlock(spec: UiSpec.Slider, key: String) {
    val actions = LocalChatActions.current
    var value by rememberSaveable(key) { mutableStateOf(spec.start.toFloat()) }
    var sent by rememberSaveable(key) { mutableStateOf(false) }
    val intervals = ((spec.max - spec.min) / spec.step).roundToInt().coerceIn(1, 200)
    fun snap(v: Float): Float = (spec.min + ((v - spec.min) / spec.step).roundToInt() * spec.step).coerceIn(spec.min, spec.max).toFloat()
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(spec.label.ifBlank { "Value" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(fmt(snap(value).toDouble()) + (if (spec.unit.isNotBlank()) " ${spec.unit}" else ""), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = { value = snap(it) }, valueRange = spec.min.toFloat()..spec.max.toFloat(), steps = intervals - 1, enabled = !sent)
        if (spec.submit != null) {
            SubmitButton(spec.submit, enabled = !sent && actions.canSend) {
                sent = true
                actions.send(spec.label.ifBlank { "Value" } + ": " + fmt(snap(value).toDouble()) + (if (spec.unit.isNotBlank()) " ${spec.unit}" else ""))
            }
        }
    }
}

@Composable
private fun ToggleBlock(spec: UiSpec.Toggle, key: String) {
    val actions = LocalChatActions.current
    var on by rememberSaveable(key) { mutableStateOf(spec.start) }
    var sent by rememberSaveable(key) { mutableStateOf(false) }
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (spec.kind == "checkbox") Checkbox(checked = on, onCheckedChange = { on = it }, enabled = !sent)
            Text(spec.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (spec.kind == "switch") Switch(checked = on, onCheckedChange = { on = it }, enabled = !sent)
        }
        if (spec.submit != null) {
            SubmitButton(spec.submit, enabled = !sent && actions.canSend) {
                sent = true
                actions.send(spec.label + ": " + if (on) "yes" else "no")
            }
        }
    }
}

@Composable
private fun ButtonBlock(spec: UiSpec.Button) {
    val actions = LocalChatActions.current
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    var done by rememberSaveable(spec.label, spec.value) { mutableStateOf(false) }
    Row {
        Button(
            onClick = {
                when (spec.action) {
                    "send" -> { done = true; actions.send(spec.value) }
                    "copy" -> { clipboard.setText(AnnotatedString(spec.value)); done = true }
                    "open" -> UrlPolicy.safe(spec.value)?.let { runCatching { uri.openUri(it) } }
                }
            },
            enabled = if (spec.action == "send") (!done && actions.canSend) else true
        ) { Text(if (done && spec.action == "copy") "Copied" else spec.label, style = MaterialTheme.typography.labelLarge) }
    }
}
