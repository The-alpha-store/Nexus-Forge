package com.nexusforge.studio.ui.rich

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.ComponentRegistry
import com.nexusforge.studio.richcontent.ComponentStateStore
import com.nexusforge.studio.richcontent.ControlValues
import com.nexusforge.studio.richcontent.FormRules
import com.nexusforge.studio.richcontent.UrlPolicy
import kotlin.math.roundToInt

private fun fmtNum(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.2f".format(d)

@Composable
private fun FieldLabel(text: String?, required: Boolean = false) {
    if (!text.isNullOrBlank()) Text(text + if (required) " *" else "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun FieldError(id: String, live: String? = null) {
    val msg = LocalFieldErrors.current[id] ?: live
    if (msg != null) Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
}

/**
 * Optional "send to chat" button on a control. It sends the control's value as the user's next message, which
 * starts a new reply, so it is visibly marked as such (arrow icon) rather than looking like a status label.
 */
@Composable
private fun SendBar(c: Component, text: () -> String) {
    val label = c.str("submit") ?: return
    val actions = LocalChatActions.current
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id + ".sent"
    val sent = store.getBool(key)
    OutlinedButton(onClick = { store.setBool(key, true); actions.send(text()) }, enabled = !sent && actions.canSend) {
        Icon(Icons.Default.ArrowUpward, null, modifier = Modifier.size(14.dp))
        Text("  $label", style = MaterialTheme.typography.labelLarge)
    }
}

// ---- switch / checkbox --------------------------------------------------------------------------------------

@Composable
fun SwitchUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val on = store.getBool(key, c.bool("default") ?: false)
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("label").orEmpty() + if (c.bool("required") == true) " *" else "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { store.setBool(key, it) })
        }
        FieldError(c.id)
        SendBar(c) { c.str("label").orEmpty() + ": " + if (store.getBool(key, c.bool("default") ?: false)) "on" else "off" }
    }
}

@Composable
fun CheckboxUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val options = c.strs("options")
    UiCard {
        if (options.isEmpty()) {
            val on = store.getBool(key, c.bool("default") ?: false)
            Row(Modifier.fillMaxWidth().clickable { store.setBool(key, !on) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = on, onCheckedChange = { store.setBool(key, it) })
                Text(c.str("label").orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
            FieldError(c.id)
            SendBar(c) { c.str("label").orEmpty() + ": " + if (store.getBool(key, c.bool("default") ?: false)) "yes" else "no" }
        } else {
            val chosen = if (store.has(key)) store.getList(key) else c.strs("defaults")
            FieldLabel(c.str("label"), c.bool("required") == true)
            for (o in options) {
                val on = o in chosen
                Row(Modifier.fillMaxWidth().clickable { store.setList(key, if (on) chosen - o else chosen + o) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = on, onCheckedChange = { store.setList(key, if (it) chosen + o else chosen - o) })
                    Text(o, style = MaterialTheme.typography.bodyMedium)
                }
            }
            FieldError(c.id)
            SendBar(c) { (c.str("label") ?: "Selected") + ": " + (if (store.has(key)) store.getList(key) else c.strs("defaults")).joinToString(", ").ifEmpty { "none" } }
        }
    }
}

// ---- radio / dropdown -----------------------------------------------------------------------------------------

@Composable
fun RadioUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val sel = store.get(key) ?: c.str("default")
    UiCard {
        FieldLabel(c.str("label"), c.bool("required") == true)
        for (o in c.strs("options")) {
            Row(Modifier.fillMaxWidth().clickable { store.set(key, o) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = sel == o, onClick = { store.set(key, o) })
                Text(o, style = MaterialTheme.typography.bodyMedium)
            }
        }
        FieldError(c.id)
        SendBar(c) { (c.str("label") ?: "Selection") + ": " + (store.get(key) ?: c.str("default") ?: "none") }
    }
}

@Composable
fun DropdownUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val sel = store.get(key) ?: c.str("default")
    var menu by remember { mutableStateOf(false) }
    UiCard {
        FieldLabel(c.str("label"), c.bool("required") == true)
        Box {
            OutlinedButton(onClick = { menu = true }) {
                Text(sel ?: "Choose…", style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (o in c.strs("options")) DropdownMenuItem(text = { Text(o) }, onClick = { store.set(key, o); menu = false })
            }
        }
        FieldError(c.id)
        SendBar(c) { (c.str("label") ?: "Selection") + ": " + (store.get(key) ?: c.str("default") ?: "none") }
    }
}

// ---- slider -------------------------------------------------------------------------------------------------

@Composable
fun SliderUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val min = c.num("min") ?: 0.0
    val max = c.num("max") ?: 100.0
    val step = c.num("step") ?: 1.0
    val unit = c.str("unit")?.let { " $it" }.orEmpty()
    val value = store.getNum(key, c.num("default") ?: min).coerceIn(min, max)
    val intervals = ((max - min) / step).roundToInt().coerceIn(1, 200)
    fun snap(v: Float): Double = (min + ((v - min) / step).roundToInt() * step).coerceIn(min, max)
    UiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.str("label") ?: "Value", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(fmtNum(value) + unit, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.toFloat(), onValueChange = { store.setNum(key, snap(it)) }, valueRange = min.toFloat()..max.toFloat(), steps = intervals - 1)
        Row(Modifier.fillMaxWidth()) {
            Text(fmtNum(min), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(fmtNum(max), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SendBar(c) { (c.str("label") ?: "Value") + ": " + fmtNum(store.getNum(key, c.num("default") ?: min)) + unit }
    }
}

// ---- text input / date --------------------------------------------------------------------------------------

@Composable
fun TextFieldUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val value = store.get(key) ?: c.str("default").orEmpty()
    val max = c.num("maxLength")?.toInt() ?: 500
    val live = if (value.isNotEmpty()) FormRules.validate(c, value) else null
    val error = LocalFieldErrors.current[c.id] ?: live
    val kb = when (c.str("format")) {
        "email" -> KeyboardType.Email
        "number", "integer" -> KeyboardType.Number
        "phone" -> KeyboardType.Phone
        "url" -> KeyboardType.Uri
        "ip" -> KeyboardType.Decimal
        else -> KeyboardType.Text
    }
    UiCard {
        OutlinedTextField(
            value = value,
            onValueChange = { store.set(key, it.take(max)) },
            label = { Text(c.str("label").orEmpty() + if (c.bool("required") == true) " *" else "") },
            placeholder = { c.str("placeholder")?.let { Text(it) } },
            singleLine = c.bool("multiline") != true,
            minLines = if (c.bool("multiline") == true) 3 else 1,
            isError = error != null,
            supportingText = { if (error != null) Text(error) },
            keyboardOptions = KeyboardOptions(keyboardType = kb),
            modifier = Modifier.fillMaxWidth()
        )
        SendBar(c) { (c.str("label") ?: "Input") + ": " + (store.get(key) ?: c.str("default").orEmpty()) }
    }
}

@Composable
fun DateUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val value = store.get(key) ?: c.str("default")
    var open by remember { mutableStateOf(false) }
    UiCard {
        FieldLabel(c.str("label"), c.bool("required") == true)
        OutlinedButton(onClick = { open = true }) { Text(value ?: "Pick a date", style = MaterialTheme.typography.labelLarge) }
        val live = LocalFieldErrors.current[c.id] ?: (if (value != null) FormRules.validate(c, value) else null)
        if (live != null) Text(live, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        SendBar(c) { (c.str("label") ?: "Date") + ": " + (store.get(key) ?: c.str("default") ?: "none") }
    }
    if (open) {
        val initial = value?.let { runCatching { java.time.LocalDate.parse(it).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> store.set(key, java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }
}

// ---- button / choices ---------------------------------------------------------------------------------------

@Composable
fun ButtonUi(c: Component) {
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id
    val actions = LocalChatActions.current
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val action = c.str("action") ?: "toggle"
    val label = c.str("label").orEmpty()
    val on = store.getBool(key)
    val prefix = LocalIdPrefix.current
    Row {
        when (action) {
            "toggle" -> {
                val text = if (on) (c.str("toggleLabel") ?: label) else label
                if (on) Button(onClick = { store.setBool(key, false) }) { Text(text, style = MaterialTheme.typography.labelLarge) }
                else OutlinedButton(onClick = { store.setBool(key, true) }) { Text(text, style = MaterialTheme.typography.labelLarge) }
                if (c.str("toggleLabel") == null) Text(if (on) "  On" else "  Off", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
            }
            "send" -> {
                val done = store.getBool(key + ".sent")
                Button(onClick = { store.setBool(key + ".sent", true); actions.send(c.str("value") ?: label) }, enabled = !done && actions.canSend) {
                    Icon(Icons.Default.ArrowUpward, null, modifier = Modifier.size(14.dp))
                    Text("  $label", style = MaterialTheme.typography.labelLarge)
                }
            }
            "copy" -> OutlinedButton(onClick = { clipboard.setText(AnnotatedString(c.str("value") ?: label)); store.setBool(key, true) }) {
                Text(if (on) "Copied" else label, style = MaterialTheme.typography.labelLarge)
            }
            "open" -> OutlinedButton(onClick = { c.str("value")?.let { u -> UrlPolicy.safe(u)?.let { runCatching { uri.openUri(it) } } } }) { Text(label, style = MaterialTheme.typography.labelLarge) }
            "reset" -> OutlinedButton(onClick = { store.clearPrefix(prefix) }) { Text(label, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun ChoicesUi(c: Component) {
    val actions = LocalChatActions.current
    val store = currentStore()
    val key = LocalIdPrefix.current + c.id + ".pick"
    val picked = store.getInt(key, -1)
    val primary = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        c.strs("options").forEachIndexed { i, text ->
            val chosen = picked == i
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (chosen) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (chosen) primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().alpha(if (!chosen && picked >= 0) 0.5f else 1f)
                    .clickable(enabled = picked < 0 && actions.canSend) { store.setInt(key, i); actions.send(text) }
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(if (chosen) Icons.Default.Check else Icons.Default.ChevronRight, null, tint = if (chosen) primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

// ---- multi-step form ------------------------------------------------------------------------------------------

private fun controlsOf(step: Component): List<Component> = step.flatten().filter { ComponentRegistry.isControl(it.type) }

@Composable
fun FormUi(c: Component) {
    val store = currentStore()
    val prefix = LocalIdPrefix.current
    val actions = LocalChatActions.current
    val stepKey = prefix + c.id + ".step"
    val doneKey = prefix + c.id + ".done"
    val showKey = prefix + c.id + ".show"
    val steps = c.children
    val all = steps.flatMap { controlsOf(it) }

    if (store.getBool(doneKey)) {
        UiCard {
            CardTitle(c.str("summaryTitle") ?: "Submission summary")
            for (k in all) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(ControlValues.label(k), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(ControlValues.display(k, store, prefix), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                }
            }
            Text("Saved on this device only; nothing was sent anywhere.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { store.setBool(doneKey, false) }) { Text("Edit", style = MaterialTheme.typography.labelLarge) }
                if (c.bool("sendToChat") == true) {
                    OutlinedButton(onClick = {
                        actions.send((c.str("title") ?: "Form") + ":\n" + all.joinToString("\n") { "- " + ControlValues.label(it) + ": " + ControlValues.display(it, store, prefix) })
                    }, enabled = actions.canSend) {
                        Icon(Icons.Default.ArrowUpward, null, modifier = Modifier.size(14.dp))
                        Text("  Send to chat", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        return
    }

    val cur = store.getInt(stepKey, 0).coerceIn(0, steps.lastIndex)
    val step = steps[cur]
    val last = cur == steps.lastIndex
    val errors = if (store.getBool(showKey)) FormRules.validateAll(controlsOf(step), store, prefix) else emptyMap()
    UiCard {
        CardTitle(c.str("title"))
        if (steps.size > 1) {
            Text("Step ${cur + 1} of ${steps.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { (cur + 1f) / steps.size }, modifier = Modifier.fillMaxWidth())
        }
        CompositionLocalProvider(LocalFieldErrors provides errors) { StepContent(step) }
        if (errors.isNotEmpty()) Text("Please fix the highlighted fields.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { store.setInt(stepKey, (cur - 1).coerceAtLeast(0)); store.setBool(showKey, false) }, enabled = cur > 0) { Text("Back", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                if (!last) {
                    if (FormRules.validateAll(controlsOf(step), store, prefix).isEmpty()) { store.setInt(stepKey, cur + 1); store.setBool(showKey, false) } else store.setBool(showKey, true)
                } else {
                    val bad = steps.indexOfFirst { FormRules.validateAll(controlsOf(it), store, prefix).isNotEmpty() }
                    if (bad >= 0) { store.setInt(stepKey, bad); store.setBool(showKey, true) } else { store.setBool(doneKey, true); store.setBool(showKey, false) }
                }
            }) { Text(if (last) (c.str("submitLabel") ?: "Submit") else "Next", style = MaterialTheme.typography.labelLarge) }
        }
    }
}
