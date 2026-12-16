package com.nexusforge.studio.ui.rich

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.ComponentStateStore
import com.nexusforge.studio.richcontent.ControlValues
import com.nexusforge.studio.richcontent.RichContentParser
import com.nexusforge.studio.ui.components.CodeCard
import com.nexusforge.studio.ui.markdown.MarkdownText
import com.nexusforge.studio.ui.theme.ErrorRed
import com.nexusforge.studio.ui.theme.SuccessGreen

private val AMBER = Color(0xFFF59E0B)

// ---- entry points -------------------------------------------------------------------------------------

/**
 * A ```ui fenced block. While it is still streaming in nothing is parsed (half a JSON object is never valid and
 * would flicker); once complete it is validated and drawn natively. A payload that doesn't validate is shown as an
 * ordinary code card with the reason, so a bad block never hides what the model wrote.
 */
@Composable
fun RichBlockUi(raw: String, open: Boolean) {
    if (open) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text("Preparing interactive block…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val result = remember(raw) { RichContentParser.parseComponent(raw) }
    val comp = result.component
    if (comp == null) {
        UnrenderableBlock(raw, result.problems.firstOrNull())
        return
    }
    RichRoot(comp, raw)
}

/** A plain ```json fence inside a component body: a component if it validates as one, otherwise ordinary code. */
@Composable
fun EmbeddedJsonBlock(code: String, language: String?, title: String) {
    val comp = remember(code) { RichContentParser.asEmbeddedComponent(code) }
    if (comp != null) RichRoot(comp, code) else CodeCard(code = code, language = language, title = title, showShare = true, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun UnrenderableBlock(raw: String, problem: String?) {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CodeCard(code = raw, language = "json", title = "Interactive block (couldn't be rendered)", showShare = false)
        if (problem != null) Text(problem, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RichRoot(comp: Component, raw: String) {
    val shared = LocalComponentStore.current
    val own = rememberComponentStore(comp.id + ":" + raw.hashCode())
    CompositionLocalProvider(
        LocalComponentStore provides (shared ?: own),
        LocalRootComponent provides comp
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { RenderComponent(comp) }
    }
}

// ---- dispatcher ------------------------------------------------------------------------------------------

@Composable
fun RenderComponent(c: Component) {
    when (c.type) {
        "panel" -> PanelUi(c)
        "form" -> FormUi(c)
        "steps" -> StepsUi(c)
        "expandable" -> ExpandableUi(c)
        "quiz" -> QuizUi(c)
        "switch" -> SwitchUi(c)
        "checkbox" -> CheckboxUi(c)
        "radio" -> RadioUi(c)
        "dropdown" -> DropdownUi(c)
        "slider" -> SliderUi(c)
        "text" -> TextFieldUi(c)
        "date" -> DateUi(c)
        "button" -> ButtonUi(c)
        "choices" -> ChoicesUi(c)
        "summary" -> SummaryUi(c)
        "callout" -> CalloutUi(c)
        "markdown" -> MarkdownBody(c.str("body").orEmpty())
        "chart" -> ChartUi(c)
        "flow" -> FlowUi(c)
        "image" -> ImageUi(c)
        "gallery" -> GalleryUi(c)
        "math" -> MathUi(c)
        "simulation" -> SimulationUi(c)
        "progress" -> ProgressUi(c)
        else -> Unit
    }
}

/** Markdown inside a component. One level deeper, so nested blocks are bounded. */
@Composable
fun MarkdownBody(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    CompositionLocalProvider(LocalRichDepth provides LocalRichDepth.current + 1) { MarkdownText(raw = text, modifier = modifier) }
}

// ---- shared building blocks ---------------------------------------------------------------------------

@Composable
fun UiCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (LocalInCard.current) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = modifier.fillMaxWidth()
        ) {
            CompositionLocalProvider(LocalInCard provides true) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
            }
        }
    }
}

@Composable
fun CardTitle(title: String?, subtitle: String? = null) {
    if (!title.isNullOrBlank()) Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---- containers --------------------------------------------------------------------------------------------

@Composable
private fun PanelUi(c: Component) {
    UiCard {
        CardTitle(c.str("title"), c.str("description"))
        for (child in c.children) RenderComponent(child)
        if (c.bool("summary") == true) SummaryUi(Component("summary", c.id + ".live", 1, mapOf("title" to "Live summary")))
    }
}

@Composable
private fun StepsUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id + ".i"
    val n = c.children.size
    val cur = store.getInt(key, 0).coerceIn(0, n - 1)
    val step = c.children[cur]
    UiCard {
        CardTitle(c.str("title"))
        Text("Step ${cur + 1} of $n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { (cur + 1f) / n }, modifier = Modifier.fillMaxWidth())
        StepContent(step)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { store.setInt(key, (cur - 1).coerceAtLeast(0)) }, enabled = cur > 0) { Text("Back", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { store.setInt(key, (cur + 1).coerceAtMost(n - 1)) }, enabled = cur < n - 1) { Text("Next", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** A step's title, markdown body (which may itself contain nested blocks) and child components. */
@Composable
fun StepContent(step: Component) {
    Text(step.str("title").orEmpty(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    val body = step.str("body")
    if (!body.isNullOrBlank()) {
        CompositionLocalProvider(LocalIdPrefix provides LocalIdPrefix.current + step.id + "/") { MarkdownBody(body) }
    }
    for (child in step.children) RenderComponent(child)
}

@Composable
private fun ExpandableUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id + ".open"
    val open = store.getBool(key, c.bool("open") ?: false)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { store.setBool(key, !open) }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.str("title").orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).rotate(if (open) 180f else 0f))
            }
            if (open) {
                CompositionLocalProvider(LocalInCard provides true, LocalIdPrefix provides LocalIdPrefix.current + c.id + "/") {
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        c.str("body")?.let { MarkdownBody(it) }
                        for (child in c.children) RenderComponent(child)
                    }
                }
            }
        }
    }
}

// ---- simple display components ---------------------------------------------------------------------------

@Composable
private fun CalloutUi(c: Component) {
    val color = when (c.str("tone")) { "warning" -> AMBER; "success" -> SuccessGreen; "error" -> ErrorRed; else -> MaterialTheme.colorScheme.primary }
    val icon = when (c.str("tone")) { "warning" -> Icons.Default.Warning; "success" -> Icons.Default.Check; "error" -> Icons.Default.ErrorOutline; else -> Icons.Default.Info }
    Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.10f), border = BorderStroke(1.dp, color.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                c.str("title")?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                c.str("body")?.let { MarkdownBody(it) }
            }
        }
    }
}

@Composable
private fun ProgressUi(c: Component) {
    val max = c.num("max") ?: 100.0
    val v = (c.num("value") ?: 0.0)
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("label") ?: "Progress", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("${(v / max * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        LinearProgressIndicator(progress = { (v / max).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

/** Live summary of the controls in this block: updates as the user interacts. */
@Composable
fun SummaryUi(c: Component) {
    val store: ComponentStateStore = currentStore()
    val root = LocalRootComponent.current
    val prefix = LocalIdPrefix.current
    val wanted = c.strs("fields")
    val controls = (root?.flatten().orEmpty()).filter {
        (com.nexusforge.studio.richcontent.ComponentRegistry.isControl(it.type) || (it.type == "button" && it.str("action") == "toggle")) &&
            (wanted.isEmpty() || it.id in wanted)
    }
    UiCard {
        CardTitle(c.str("title") ?: "Summary")
        if (controls.isEmpty()) Text("Nothing to summarise yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (k in controls) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(ControlValues.label(k), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(ControlValues.display(k, store, prefix), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            }
        }
    }
}
