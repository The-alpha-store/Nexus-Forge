package com.nexusforge.studio.richcontent

/** The single component schema version every AI-generated component uses. Payloads may say "v": 1 (the default). */
const val SCHEMA_VERSION = 1

/**
 * One validated, sanitized interactive component. Everything the renderers read comes from here: they never see
 * raw model output. [props] holds only canonical keys (see ComponentValidator); [children] are nested components.
 */
data class Component(
    val type: String,
    val id: String,
    val version: Int,
    val props: Map<String, Any?>,
    val children: List<Component> = emptyList()
) {
    fun str(key: String): String? = props.s(key)
    fun num(key: String): Double? = props.n(key)
    fun bool(key: String): Boolean? = props.b(key)
    fun strs(key: String): List<String> = props.strs(key)
    fun maps(key: String): List<Map<String, Any?>> = props.maps(key)

    /** This component and every descendant, depth first. */
    fun flatten(): List<Component> = listOf(this) + children.flatMap { it.flatten() }
}

/** Result of validating a payload: the component (null if it can't be used at all) plus non-fatal problems. */
data class ParseResult(val component: Component?, val problems: List<String>) {
    val ok: Boolean get() = component != null
}

/** Top-level pieces of an assistant reply, as split by [RichContentParser.splitBlocks]. */
sealed interface RichBlock {
    data class Markdown(val text: String) : RichBlock
    data class Code(val language: String?, val code: String, val open: Boolean) : RichBlock
    /** A fenced component payload (```ui). [open] means the closing fence hasn't arrived yet (still streaming). */
    data class Ui(val raw: String, val open: Boolean) : RichBlock
    data class DisplayMath(val expr: String) : RichBlock
    data class Images(val images: List<ImageRef>) : RichBlock
}

data class ImageRef(val url: String, val alt: String, val caption: String)

// ---- typed accessors over the plain (String / Double / Boolean / List / Map) values ------------------

fun Map<String, Any?>.s(key: String): String? = (this[key] as? String)
fun Map<String, Any?>.n(key: String): Double? = when (val v = this[key]) {
    is Double -> v.takeIf { it.isFinite() }
    is Number -> v.toDouble().takeIf { it.isFinite() }
    is String -> v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    else -> null
}
fun Map<String, Any?>.b(key: String): Boolean? = when (val v = this[key]) {
    is Boolean -> v
    is String -> when (v.trim().lowercase()) { "true", "yes", "on" -> true; "false", "no", "off" -> false; else -> null }
    else -> null
}
fun Map<String, Any?>.list(key: String): List<Any?> = (this[key] as? List<*>)?.toList().orEmpty()
fun Map<String, Any?>.strs(key: String): List<String> = list(key).mapNotNull {
    when (it) { is String -> it.trim().takeIf { s -> s.isNotEmpty() }; is Number -> it.toString(); else -> null }
}
@Suppress("UNCHECKED_CAST")
fun Map<String, Any?>.maps(key: String): List<Map<String, Any?>> = list(key).mapNotNull { it as? Map<String, Any?> }

// ---- registry --------------------------------------------------------------------------------------

enum class Kind { CONTAINER, CONTROL, DISPLAY }

data class ComponentDef(val type: String, val kind: Kind, val description: String)

/**
 * The closed set of component types. Anything else is rejected, never interpreted. Aliases map the many names
 * models invent ("select", "toggle", "accordion"…) onto the one canonical schema, so there is exactly one shape
 * per component no matter which surrounding feature produced it.
 */
object ComponentRegistry {
    val defs: Map<String, ComponentDef> = listOf(
        ComponentDef("panel", Kind.CONTAINER, "Groups child components, optionally with a live summary"),
        ComponentDef("form", Kind.CONTAINER, "Multi-step form with validation and a submission summary"),
        ComponentDef("steps", Kind.CONTAINER, "Guided walkthrough; each step can hold text and child components"),
        ComponentDef("expandable", Kind.CONTAINER, "Collapsible section with text and/or child components"),
        ComponentDef("step", Kind.CONTAINER, "A single step of a form or walkthrough (internal)"),
        ComponentDef("quiz", Kind.DISPLAY, "Multi-question quiz with navigation, scoring and explanations"),
        ComponentDef("switch", Kind.CONTROL, "On/off switch"),
        ComponentDef("checkbox", Kind.CONTROL, "Checkbox, or a group of checkboxes when options are given"),
        ComponentDef("radio", Kind.CONTROL, "Pick one of several options"),
        ComponentDef("dropdown", Kind.CONTROL, "Pick one from a menu"),
        ComponentDef("slider", Kind.CONTROL, "Pick a number in a range"),
        ComponentDef("text", Kind.CONTROL, "Text input (plain, email, number, IP address…)"),
        ComponentDef("date", Kind.CONTROL, "Date picker"),
        ComponentDef("button", Kind.CONTROL, "Button: toggle, send, copy, open a link or reset"),
        ComponentDef("choices", Kind.CONTROL, "Tap-to-reply options"),
        ComponentDef("summary", Kind.DISPLAY, "Live summary of the control values in the same block"),
        ComponentDef("callout", Kind.DISPLAY, "Info / warning / success / error note"),
        ComponentDef("markdown", Kind.DISPLAY, "Formatted text"),
        ComponentDef("chart", Kind.DISPLAY, "Bar, line or pie chart with one or more series"),
        ComponentDef("flow", Kind.DISPLAY, "Flowchart or network diagram"),
        ComponentDef("image", Kind.DISPLAY, "A single image"),
        ComponentDef("gallery", Kind.DISPLAY, "A set of images"),
        ComponentDef("math", Kind.DISPLAY, "A LaTeX expression"),
        ComponentDef("simulation", Kind.DISPLAY, "Interactive MUX / DEMUX logic simulation"),
        ComponentDef("progress", Kind.DISPLAY, "Progress indicator")
    ).associateBy { it.type }

    private val aliases: Map<String, String> = mapOf(
        "group" to "panel", "card" to "panel", "container" to "panel", "section" to "panel", "column" to "panel", "layout" to "panel",
        "wizard" to "form", "registration_form" to "form",
        "stepper" to "steps", "walkthrough" to "steps", "tutorial" to "steps",
        "details" to "expandable", "accordion" to "expandable", "collapsible" to "expandable", "collapse" to "expandable",
        "toggle" to "switch", "toggle_switch" to "switch",
        "checkboxes" to "checkbox", "checkbox_group" to "checkbox",
        "radio_group" to "radio", "radiogroup" to "radio", "radio_buttons" to "radio", "choice" to "radio",
        "select" to "dropdown", "combobox" to "dropdown", "menu" to "dropdown", "spinner" to "dropdown",
        "range" to "slider", "seekbar" to "slider",
        "text_input" to "text", "textinput" to "text", "input" to "text", "textfield" to "text", "text_field" to "text",
        "textbox" to "text", "textarea" to "text", "email" to "text", "number" to "text", "password" to "text",
        "date_picker" to "date", "datepicker" to "date",
        "quick_replies" to "choices", "chips" to "choices", "suggestions" to "choices",
        "alert" to "callout", "note" to "callout", "info" to "callout", "tip" to "callout", "warning" to "callout",
        "paragraph" to "markdown", "label" to "markdown", "md" to "markdown", "richtext" to "markdown",
        "bar_chart" to "chart", "line_chart" to "chart", "pie_chart" to "chart", "barchart" to "chart", "linechart" to "chart",
        "piechart" to "chart", "pie" to "chart", "bar" to "chart", "line" to "chart", "donut" to "chart", "doughnut" to "chart", "area_chart" to "chart", "graph" to "chart", "plot" to "chart", "histogram" to "chart",
        "diagram" to "flow", "flowchart" to "flow", "network" to "flow", "network_diagram" to "flow", "topology" to "flow",
        "img" to "image", "picture" to "image", "photo" to "image",
        "images" to "gallery", "carousel" to "gallery", "image_gallery" to "gallery",
        "latex" to "math", "equation" to "math", "formula" to "math", "katex" to "math",
        "demux" to "simulation", "mux" to "simulation", "logic" to "simulation", "logic_gate" to "simulation",
        "truth_table" to "simulation", "multiplexer" to "simulation", "demultiplexer" to "simulation",
        "progress_bar" to "progress", "progressbar" to "progress", "meter" to "progress"
    )

    /** The canonical type for whatever name a payload used, or null if it isn't one of ours. */
    fun canonical(raw: String?): String? {
        val t = raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_') ?: return null
        if (t in defs) return t
        return aliases[t]?.takeIf { it in defs }
    }

    fun isControl(type: String): Boolean = defs[type]?.kind == Kind.CONTROL && type != "button" && type != "choices"
}
