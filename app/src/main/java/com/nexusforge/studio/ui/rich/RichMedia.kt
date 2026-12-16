package com.nexusforge.studio.ui.rich

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.ImageRef
import com.nexusforge.studio.richcontent.LatexParser
import com.nexusforge.studio.richcontent.MathBreak
import com.nexusforge.studio.richcontent.MathFrac
import com.nexusforge.studio.richcontent.MathItem
import com.nexusforge.studio.richcontent.MathRun
import com.nexusforge.studio.richcontent.MathSqrt
import com.nexusforge.studio.richcontent.Script
import com.nexusforge.studio.richcontent.maps
import com.nexusforge.studio.richcontent.s

// ---- images ---------------------------------------------------------------------------------------------------------

@Composable
private fun RemoteImage(url: String, alt: String, scale: ContentScale, modifier: Modifier = Modifier) {
    SubcomposeAsyncImage(
        model = url,
        contentDescription = alt.ifBlank { null },
        contentScale = scale,
        modifier = modifier,
        loading = { Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) } },
        error = {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Image couldn't be loaded", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (alt.isNotBlank()) Text(alt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    )
}

/** One image, scaled to the screen width, tap to open full screen. */
@Composable
fun ImageBlockUi(img: ImageRef) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().clickable { open = true }
        ) { RemoteImage(img.url, img.alt, ContentScale.Fit, Modifier.fillMaxWidth().heightIn(max = 320.dp)) }
        val caption = img.caption.ifBlank { img.alt }
        if (caption.isNotBlank()) Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) ZoomDialog(onDismiss = { open = false }) { RemoteImage(img.url, img.alt, ContentScale.Fit, Modifier.fillMaxSize()) }
}

/** A horizontally scrolling set of thumbnails; tapping one opens a full-screen viewer with Previous / Next. */
@Composable
fun GalleryBlockUi(images: List<ImageRef>, title: String? = null) {
    var viewing by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!title.isNullOrBlank()) Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            images.forEachIndexed { i, img ->
                Column(Modifier.width(170.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.clickable { viewing = i }
                    ) { RemoteImage(img.url, img.alt, ContentScale.Crop, Modifier.fillMaxWidth().height(120.dp)) }
                    val cap = img.caption.ifBlank { img.alt }
                    if (cap.isNotBlank()) Text(cap, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
            }
        }
    }
    if (viewing >= 0) {
        val img = images[viewing.coerceIn(0, images.lastIndex)]
        ZoomDialog(
            onDismiss = { viewing = -1 },
            resetKey = viewing,
            overlay = {
                Row(Modifier.align(Alignment.BottomCenter).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { viewing = (viewing - 1).coerceAtLeast(0) }, enabled = viewing > 0) { Text("Previous", style = MaterialTheme.typography.labelLarge) }
                    Text("${viewing + 1} / ${images.size}", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { viewing = (viewing + 1).coerceAtMost(images.lastIndex) }, enabled = viewing < images.lastIndex) { Text("Next", style = MaterialTheme.typography.labelLarge) }
                }
            }
        ) { RemoteImage(img.url, img.alt, ContentScale.Fit, Modifier.fillMaxSize()) }
    }
}

private fun imageOf(m: Map<String, Any?>) = ImageRef(m.s("url").orEmpty(), m.s("alt").orEmpty(), m.s("caption").orEmpty())

@Composable
fun ImageUi(c: Component) = ImageBlockUi(imageOf(c.props))

@Composable
fun GalleryUi(c: Component) = GalleryBlockUi(c.maps("images").map { imageOf(it) }, c.str("title"))

// ---- math ---------------------------------------------------------------------------------------------------------------

private fun AnnotatedString.Builder.appendRun(r: MathRun, base: TextUnit?) {
    withStyle(
        SpanStyle(
            fontStyle = if (r.italic) FontStyle.Italic else null,
            fontWeight = if (r.bold) FontWeight.Bold else null,
            baselineShift = when (r.script) { Script.SUP -> BaselineShift.Superscript; Script.SUB -> BaselineShift.Subscript; Script.NONE -> null },
            fontSize = if (r.script == Script.NONE) TextUnit.Unspecified else if (base != null) base * 0.72f else 0.72.em
        )
    ) { append(r.shown()) }
}

/** Inline math inside a paragraph: Greek letters, sub/superscripts and overlines as styled text; fractions flatten to a⁄b. */
fun AnnotatedString.Builder.appendMathInline(expr: String) {
    val runs = runCatching { LatexParser.inlineRuns(LatexParser.parse(expr)) }.getOrNull()
    if (runs == null) { append(expr); return }
    for (r in runs) appendRun(r, null)
}

/** A display equation, centred, with real stacked fractions and roots. Wide ones scroll sideways. */
@Composable
fun MathBlock(expr: String, modifier: Modifier = Modifier) {
    val lines = remember(expr) {
        val items = runCatching { LatexParser.parse(expr) }.getOrDefault(emptyList())
        val out = ArrayList<List<MathItem>>()
        var cur = ArrayList<MathItem>()
        for (it in items) { if (it === MathBreak) { out += cur; cur = ArrayList() } else cur += it }
        out += cur
        out.filter { it.isNotEmpty() }
    }
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (lines.isEmpty()) Text(expr, fontFamily = FontFamily.Monospace)
        for (line in lines) Box(Modifier.horizontalScroll(rememberScrollState())) { MathRow(line, 18.sp) }
    }
}

@Composable
private fun MathRow(items: List<MathItem>, size: TextUnit) {
    // Consecutive runs become one Text; fractions and roots are their own composables.
    val segments = remember(items) {
        val out = ArrayList<List<MathItem>>()
        var runs = ArrayList<MathItem>()
        for (item in items) {
            if (item is MathRun) runs += item
            else { if (runs.isNotEmpty()) { out += runs; runs = ArrayList() }; out += listOf(item) }
        }
        if (runs.isNotEmpty()) out += runs
        out
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (seg in segments) {
            val first = seg.first()
            when (first) {
                is MathFrac -> Column(Modifier.padding(horizontal = 3.dp).width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { MathRow(first.num, size * 0.85f) }
                    HorizontalDivider(Modifier.fillMaxWidth().padding(vertical = 1.dp), thickness = 1.dp)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { MathRow(first.den, size * 0.85f) }
                }
                is MathSqrt -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("√", fontSize = size * 1.25f, fontFamily = FontFamily.Serif)
                    Column(Modifier.width(IntrinsicSize.Max)) {
                        HorizontalDivider(Modifier.fillMaxWidth(), thickness = 1.dp)
                        MathRow(first.body, size)
                    }
                }
                else -> Text(
                    buildAnnotatedString { for (item in seg) if (item is MathRun) appendRun(item, size) },
                    fontSize = size, fontFamily = FontFamily.Serif
                )
            }
        }
    }
}

@Composable
fun MathUi(c: Component) {
    val tex = c.str("latex").orEmpty()
    if (c.bool("display") == false) {
        Text(buildAnnotatedString { appendMathInline(tex) }, style = MaterialTheme.typography.bodyLarge)
    } else MathBlock(tex)
}
