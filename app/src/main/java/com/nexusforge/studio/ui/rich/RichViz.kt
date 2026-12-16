package com.nexusforge.studio.ui.rich

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.FlowLayout
import com.nexusforge.studio.richcontent.n
import com.nexusforge.studio.richcontent.s
import com.nexusforge.studio.richcontent.maps
import com.nexusforge.studio.richcontent.list
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val CHART_COLORS = listOf(Color(0xFFFF8A2B), Color(0xFF4F8CFF), Color(0xFF34C77B), Color(0xFFB36BFF), Color(0xFFFF5C7A), Color(0xFF2CC7D0))

private fun fmt(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.2f".format(d)

private class SeriesData(val name: String, val values: List<Double>)

@Suppress("UNCHECKED_CAST")
private fun mapsOf(a: Any?): List<Map<String, Any?>> = (a as? List<*>).orEmpty().mapNotNull { it as? Map<String, Any?> }

private fun seriesOf(list: List<Map<String, Any?>>): List<SeriesData> =
    list.map { s -> SeriesData(s.s("name").orEmpty(), (s.list("values")).mapNotNull { (it as? Number)?.toDouble() }) }.filter { it.values.isNotEmpty() }

// ---- fullscreen pinch-zoom viewer, shared by diagrams and images -----------------------------------------------

/** Full-screen viewer: pinch to zoom, drag to pan. Only opened on request, so it never fights list scrolling. */
@Composable
fun ZoomDialog(
    onDismiss: () -> Unit,
    /** Changing this resets zoom and pan (e.g. when the gallery moves to another image). */
    resetKey: Any? = null,
    /** Controls drawn on top of the zoomed content, unaffected by it. */
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var scale by remember(resetKey) { mutableStateOf(1f) }
            var offset by remember(resetKey) { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().clipToBounds().pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.6f, 6f)
                            offset += pan
                        }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)) { content() }
                }
                overlay()
                Row(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scale = 1f; offset = Offset.Zero }) { Text("Reset", style = MaterialTheme.typography.labelLarge) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
            }
        }
    }
}

// ---- charts ----------------------------------------------------------------------------------------------------

@Composable
fun ChartUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id + ".ds"
    val datasets = c.maps("datasets")
    val dsIndex = store.getInt(key, 0).coerceIn(0, (datasets.size - 1).coerceAtLeast(0))
    val labels: List<String>
    val series: List<SeriesData>
    if (datasets.size > 1) {
        labels = datasets[dsIndex].list("labels").map { it.toString() }
        series = seriesOf(mapsOf(datasets[dsIndex]["series"]))
    } else {
        labels = c.strs("labels")
        series = seriesOf(c.maps("series"))
    }
    if (series.isEmpty()) return
    val kind = c.str("kind") ?: "bar"
    val unit = c.str("unit")?.let { " $it" }.orEmpty()
    var menu by remember { mutableStateOf(false) }
    val axis = MaterialTheme.colorScheme.outline

    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("title").orEmpty(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (datasets.size > 1) {
                Box {
                    OutlinedButton(onClick = { menu = true }) {
                        Text(datasets[dsIndex].s("name") ?: "Dataset", style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        datasets.forEachIndexed { i, d -> DropdownMenuItem(text = { Text(d.s("name") ?: "Dataset ${i + 1}") }, onClick = { store.setInt(key, i); menu = false }) }
                    }
                }
            }
        }
        if (kind == "pie") {
            Canvas(Modifier.fillMaxWidth().height(170.dp)) { drawPie(series.first().values) }
            val values = series.first().values
            val total = values.filter { it > 0 }.sum().takeIf { it > 0 } ?: 1.0
            labels.forEachIndexed { i, label ->
                val v = values.getOrNull(i) ?: return@forEachIndexed
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fmt(v)}$unit  ·  ${(v.coerceAtLeast(0.0) / total * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            // Wide charts scroll sideways instead of squeezing every bar into a sliver on a phone.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val needed: Dp = (labels.size * 52).dp
                val width = if (needed > maxWidth) needed else maxWidth
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Canvas(Modifier.fillMaxWidth().height(150.dp)) { if (kind == "line") drawLines(series, labels.size, axis) else drawBars(series, labels.size, axis) }
                        Row(Modifier.fillMaxWidth()) {
                            for (l in labels) Text(l, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(Modifier.fillMaxWidth()) {
                            labels.indices.forEach { i ->
                                Text(series.joinToString("/") { fmt(it.values.getOrNull(i) ?: 0.0) }, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            if (series.any { it.name.isNotBlank() }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    series.forEachIndexed { i, s ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size]))
                            Text(s.name.ifBlank { "Series ${i + 1}" }, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        c.str("note")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun DrawScope.drawBars(series: List<SeriesData>, n: Int, axis: Color) {
    val all = series.flatMap { it.values }
    val maxV = max(all.max(), 0.0)
    val minV = min(all.min(), 0.0)
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val slot = this.size.width / n
    val barW = slot * 0.7f / series.size
    val zeroY = this.size.height - ((0.0 - minV) / range).toFloat() * this.size.height
    series.forEachIndexed { si, s ->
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

private fun DrawScope.drawLines(series: List<SeriesData>, n: Int, axis: Color) {
    val all = series.flatMap { it.values }
    val maxV = all.max()
    val minV = all.min()
    val range = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val pad = 10f
    val slot = this.size.width / n
    fun x(i: Int): Float = i * slot + slot / 2f
    fun y(v: Double): Float = pad + (1f - ((v - minV) / range).toFloat()) * (this.size.height - 2 * pad)
    drawLine(axis, Offset(0f, this.size.height - 1f), Offset(this.size.width, this.size.height - 1f), strokeWidth = 1f)
    series.forEachIndexed { si, s ->
        val color = CHART_COLORS[si % CHART_COLORS.size]
        val path = Path()
        s.values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        s.values.forEachIndexed { i, v -> drawCircle(color, radius = 5f, center = Offset(x(i), y(v))) }
    }
}

private fun DrawScope.drawPie(raw: List<Double>) {
    val values = raw.map { it.coerceAtLeast(0.0) }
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

// ---- diagrams ------------------------------------------------------------------------------------------------

private val TRIVIAL_EDGE_LABELS = setOf("down", "up", "next", "→", "↓", "->", "then")

@Composable
fun FlowUi(c: Component) {
    val nodes = c.maps("nodes")
    val edges = c.maps("edges")
    var fullscreen by remember { mutableStateOf(false) }
    var showConnections by remember { mutableStateOf(false) }
    val labelled = edges.filter { e -> e.s("label")?.let { it.length >= 2 && it.lowercase() !in TRIVIAL_EDGE_LABELS } == true }
    val names = nodes.associate { it.s("id").orEmpty() to it.s("label").orEmpty() }
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("title").orEmpty(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { fullscreen = true }) { Text("Zoom", style = MaterialTheme.typography.labelLarge) }
        }
        FlowBody(c)
        if (labelled.isNotEmpty()) {
            Text(
                (if (showConnections) "Hide connections" else "Connections (${labelled.size})"),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { showConnections = !showConnections }
            )
            if (showConnections) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (e in labelled) Text("${names[e.s("from")]} → ${names[e.s("to")]}: ${e.s("label")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (fullscreen) ZoomDialog(onDismiss = { fullscreen = false }) { Box(Modifier.padding(24.dp).width(340.dp)) { FlowBody(c) } }
}

@Composable
private fun FlowBody(c: Component) {
    val nodes = c.maps("nodes")
    val edges = c.maps("edges")
    val labels = nodes.associate { it.s("id").orEmpty() to it.s("label").orEmpty() }
    val layers = remember(c) { FlowLayout.layers(nodes.map { it.s("id").orEmpty() }, edges.map { it.s("from").orEmpty() to it.s("to").orEmpty() }) }
    val primary = MaterialTheme.colorScheme.primary
    val horizontal = c.str("direction") == "LR"

    @Composable
    fun NodeChip(id: String) {
        Surface(shape = RoundedCornerShape(10.dp), color = primary.copy(alpha = 0.12f), border = BorderStroke(1.dp, primary.copy(alpha = 0.5f))) {
            Text(labels[id].orEmpty(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
        }
    }

    if (horizontal) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            layers.forEachIndexed { li, layer ->
                if (li > 0) Text("→", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) { for (id in layer) NodeChip(id) }
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // A wide layer (a switch with five computers) wraps onto several rows instead of running off the screen.
            val perRow = max(1, (maxWidth / 120.dp).toInt())
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                layers.forEachIndexed { li, layer ->
                    if (li > 0) Text("↓", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (row in layer.chunked(perRow)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) { for (id in row) NodeChip(id) }
                    }
                }
            }
        }
    }
}
