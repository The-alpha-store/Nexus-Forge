package com.nexusforge.studio.ui.rich

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.LogicSim
import com.nexusforge.studio.richcontent.QuizEngine
import com.nexusforge.studio.ui.theme.ErrorRed
import com.nexusforge.studio.ui.theme.MonoFamily
import com.nexusforge.studio.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

// ---- quiz --------------------------------------------------------------------------------------------------------

@Composable
fun QuizUi(c: Component) {
    val store = currentStore()
    val prefix = LocalIdPrefix.current
    val engine = remember(c, store) { QuizEngine(prefix + c.id, QuizEngine.from(c), store) }
    val reviewKey = prefix + c.id + ".review"
    if (engine.total == 0) return

    UiCard {
        CardTitle(c.str("title"))
        if (engine.submitted && !store.getBool(reviewKey)) QuizResult(engine, onReview = { q -> engine.goTo(q); store.setBool(reviewKey, true) }, onRestart = { engine.restart(); store.setBool(reviewKey, false) })
        else QuizQuestionView(engine, reviewing = engine.submitted, onResults = { store.setBool(reviewKey, false) })
    }
}

@Composable
private fun QuizQuestionView(engine: QuizEngine, reviewing: Boolean, onResults: () -> Unit) {
    val i = engine.index
    val q = engine.questions[i]
    val chosen = engine.answer(i)
    val primary = MaterialTheme.colorScheme.primary

    Text("Question ${i + 1} of ${engine.total}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LinearProgressIndicator(progress = { (i + 1f) / engine.total }, modifier = Modifier.fillMaxWidth())
    // Jump dots: filled = answered, ringed = the current question.
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in 0 until engine.total) {
            val done = engine.answer(k) != null
            val tone: Color = when {
                reviewing -> if (engine.isCorrect(k)) SuccessGreen else ErrorRed
                done -> primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(if (done || reviewing) tone.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { engine.goTo(k) },
                contentAlignment = Alignment.Center
            ) { Text("${k + 1}", fontSize = 11.sp, fontWeight = if (k == i) FontWeight.Bold else FontWeight.Normal, color = if (k == i) primary else tone) }
        }
    }
    Text(q.question, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    q.options.forEachIndexed { oi, text ->
        val picked = chosen == oi
        val tone: Color? = when {
            reviewing && oi == q.correct -> SuccessGreen
            reviewing && picked -> ErrorRed
            picked -> primary
            else -> null
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = tone?.copy(alpha = 0.14f) ?: Color.Transparent,
            border = BorderStroke(1.dp, tone ?: MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().clickable(enabled = !reviewing) { engine.select(i, oi) }
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(22.dp).clip(CircleShape).background((tone ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Text(('A' + oi).toString(), style = MaterialTheme.typography.labelSmall, color = tone ?: MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (reviewing && oi == q.correct) Icon(Icons.Default.Check, null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                else if (reviewing && picked) Icon(Icons.Default.ErrorOutline, null, tint = ErrorRed, modifier = Modifier.size(18.dp))
            }
        }
    }
    if (reviewing) {
        Text(
            if (engine.isCorrect(i)) "Correct" else if (chosen == null) "Not answered. The answer is ${'A' + q.correct}." else "Not quite. The answer is ${'A' + q.correct}.",
            style = MaterialTheme.typography.labelLarge, color = if (engine.isCorrect(i)) SuccessGreen else ErrorRed
        )
        if (q.explanation.isNotBlank()) Text(q.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { engine.previous() }, enabled = i > 0) { Text("Previous", style = MaterialTheme.typography.labelLarge) }
        Spacer(Modifier.weight(1f))
        if (reviewing) {
            OutlinedButton(onClick = onResults) { Text("Results", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.size(8.dp))
            Button(onClick = { engine.next() }, enabled = i < engine.total - 1) { Text("Next", style = MaterialTheme.typography.labelLarge) }
        } else if (i < engine.total - 1) {
            Button(onClick = { engine.next() }) { Text("Next", style = MaterialTheme.typography.labelLarge) }
        } else {
            Button(onClick = { engine.submit() }, enabled = engine.allAnswered) { Text("Submit", style = MaterialTheme.typography.labelLarge) }
        }
    }
    if (!reviewing && !engine.allAnswered) {
        Text("${engine.answeredCount} of ${engine.total} answered. Answer every question to submit.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else if (!reviewing && i < engine.total - 1) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { engine.submit() }) { Text("Submit now", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun QuizResult(engine: QuizEngine, onReview: (Int) -> Unit, onRestart: () -> Unit) {
    val tone = if (engine.percent >= 70) SuccessGreen else if (engine.percent >= 40) Color(0xFFF59E0B) else ErrorRed
    Text("Your score", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${engine.score} / ${engine.total}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = tone)
        Text("${engine.percent}%", style = MaterialTheme.typography.bodyLarge, color = tone, modifier = Modifier.padding(bottom = 5.dp))
    }
    LinearProgressIndicator(progress = { engine.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = tone)
    Text(
        when { engine.percent == 100 -> "Perfect score."; engine.percent >= 70 -> "Well done."; engine.percent >= 40 -> "Getting there. Review the explanations."; else -> "Keep practising. Review each answer below." },
        style = MaterialTheme.typography.bodyMedium
    )
    for (k in 0 until engine.total) {
        val ok = engine.isCorrect(k)
        Row(Modifier.fillMaxWidth().clickable { onReview(k) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (ok) Icons.Default.Check else Icons.Default.ErrorOutline, null, tint = if (ok) SuccessGreen else ErrorRed, modifier = Modifier.size(18.dp))
            Text("${k + 1}. ${engine.questions[k].question}", style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.weight(1f))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onReview(0) }) { Text("Review answers", style = MaterialTheme.typography.labelLarge) }
        Button(onClick = onRestart) { Text("Restart", style = MaterialTheme.typography.labelLarge) }
    }
}

// ---- logic simulations ---------------------------------------------------------------------------------------------

@Composable
private fun Led(on: Boolean) {
    Surface(
        modifier = Modifier.size(34.dp), shape = CircleShape,
        color = if (on) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, if (on) SuccessGreen else MaterialTheme.colorScheme.outline)
    ) {}
}

@Composable
private fun SignalRow(name: String, hint: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, fontFamily = MonoFamily)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (on) "1" else "0", fontFamily = MonoFamily, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun TableRowCells(cells: List<String>, bold: Boolean, highlight: Boolean) {
    val bg = if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent
    Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(6.dp)).padding(vertical = 3.dp)) {
        for (cell in cells) Text(cell, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = MonoFamily, fontSize = 12.sp, fontWeight = if (bold || highlight) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
fun SimulationUi(c: Component) {
    if (c.str("kind") == "mux") MuxSim(c) else DemuxSim(c)
}

@Composable
private fun DemuxSim(c: Component) {
    val store = currentStore()
    val p = LocalIdPrefix.current + c.id
    val d = store.getBool("$p.D")
    val s1 = store.getBool("$p.S1")
    val s0 = store.getBool("$p.S0")
    val auto = store.getBool("$p.auto")
    val outs = LogicSim.demux(d, s1, s0)
    val table = remember { LogicSim.demuxTable() }
    val rowIndex = (if (d) 4 else 0) + (if (s1) 2 else 0) + (if (s0) 1 else 0)

    // Automatic demonstration: walk through all eight D/S1/S0 combinations, one every 1.4 s.
    LaunchedEffect(auto) {
        if (auto) {
            var n = store.getInt("$p.step", 0)
            while (true) {
                delay(1400)
                n = (n + 1) % 8
                store.setInt("$p.step", n)
                store.setBool("$p.D", n and 4 != 0); store.setBool("$p.S1", n and 2 != 0); store.setBool("$p.S0", n and 1 != 0)
            }
        }
    }

    UiCard {
        CardTitle(c.str("title") ?: "1-to-4 demultiplexer", "Flip D, S1 and S0 and watch which output carries the data.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (auto) Button(onClick = { store.setBool("$p.auto", false) }) { Text("Pause demo", style = MaterialTheme.typography.labelLarge) }
            else OutlinedButton(onClick = { store.setInt("$p.step", rowIndex); store.setBool("$p.auto", true) }) { Text("Auto demo", style = MaterialTheme.typography.labelLarge) }
            OutlinedButton(onClick = { store.setBool("$p.auto", false); store.setBool("$p.D", false); store.setBool("$p.S1", false); store.setBool("$p.S0", false) }) { Text("Reset", style = MaterialTheme.typography.labelLarge) }
        }
        SignalRow("D", "data input", d) { store.setBool("$p.auto", false); store.setBool("$p.D", it) }
        SignalRow("S1", "select line, most significant bit", s1) { store.setBool("$p.auto", false); store.setBool("$p.S1", it) }
        SignalRow("S0", "select line, least significant bit", s0) { store.setBool("$p.auto", false); store.setBool("$p.S0", it) }
        Text("S1 S0 = ${LogicSim.bin(s1)}${LogicSim.bin(s0)}  →  channel ${LogicSim.selected(s1, s0)}", fontFamily = MonoFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            outs.forEachIndexed { i, on ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Led(on)
                    Text("Y$i", fontFamily = MonoFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(LogicSim.bin(on), fontFamily = MonoFamily, fontSize = 12.sp, color = if (on) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(LogicSim.explainDemux(d, s1, s0), style = MaterialTheme.typography.bodyMedium)

        Text("Boolean equations", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LogicSim.demuxEquations.forEachIndexed { i, eq ->
            Text(
                eq + if (outs[i]) "   = 1" else "   = 0", fontFamily = MonoFamily, fontSize = 12.sp,
                fontWeight = if (outs[i]) FontWeight.Bold else FontWeight.Normal, color = if (outs[i]) SuccessGreen else MaterialTheme.colorScheme.onSurface
            )
        }

        Text("Truth table (all 8 combinations)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TableRowCells(listOf("D", "S1", "S0", "Y0", "Y1", "Y2", "Y3"), bold = true, highlight = false)
        table.forEachIndexed { i, r ->
            TableRowCells(listOf(r.d, r.s1, r.s0).map { LogicSim.bin(it) } + r.y.map { LogicSim.bin(it) }, bold = false, highlight = i == rowIndex)
        }
    }
}

@Composable
private fun MuxSim(c: Component) {
    val store = currentStore()
    val p = LocalIdPrefix.current + c.id
    val inputs = (0 until 4).map { store.getBool("$p.I$it") }
    val s1 = store.getBool("$p.S1")
    val s0 = store.getBool("$p.S0")
    val y = LogicSim.mux(inputs, s1, s0)
    val sel = LogicSim.selected(s1, s0)
    UiCard {
        CardTitle(c.str("title") ?: "4-to-1 multiplexer", "The select lines S1 and S0 choose which input reaches Y.")
        for (k in 0 until 4) SignalRow("I$k", if (k == sel) "selected input" else "data input", inputs[k]) { store.setBool("$p.I$k", it) }
        SignalRow("S1", "select line, most significant bit", s1) { store.setBool("$p.S1", it) }
        SignalRow("S0", "select line, least significant bit", s0) { store.setBool("$p.S0", it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Led(y)
            Text("Y = ${LogicSim.bin(y)}", fontFamily = MonoFamily, fontWeight = FontWeight.Bold)
        }
        Text(LogicSim.explainMux(inputs, s1, s0), style = MaterialTheme.typography.bodyMedium)
        Text(LogicSim.muxEquation, fontFamily = MonoFamily, fontSize = 12.sp)
        TableRowCells(listOf("S1", "S0", "Y"), bold = true, highlight = false)
        for (k in 0 until 4) TableRowCells(listOf(LogicSim.bin(k >= 2), LogicSim.bin(k % 2 == 1), "I$k"), bold = false, highlight = k == sel)
    }
}
