package com.nexusforge.studio.richcontent

/**
 * Turns a plain-data payload into a validated [Component] tree, or rejects it. Rules:
 *  - only types in [ComponentRegistry] (aliases accepted), schema version 1;
 *  - every string is trimmed and length-limited, every list is capped, numbers must be finite;
 *  - depth <= [MAX_DEPTH], total components <= [MAX_COMPONENTS];
 *  - ids are made safe and unique, and generated deterministically when missing, so state stays stable;
 *  - a bad CHILD is dropped with a problem noted (the rest still renders); a bad ROOT rejects the block;
 *  - nothing is ever executed, and only https image URLs are kept.
 */
object ComponentValidator {
    const val MAX_DEPTH = 4
    const val MAX_COMPONENTS = 80

    private class Ctx {
        var count = 0
        val ids = HashSet<String>()
        val problems = ArrayList<String>()
    }

    fun validate(root: Map<String, Any?>): ParseResult {
        val ctx = Ctx()
        val c = build(root, ctx, 0, "r")
        return ParseResult(c, ctx.problems)
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private fun clip(s: String?, n: Int): String? = s?.trim()?.take(n)?.takeIf { it.isNotEmpty() }
    private fun safeId(raw: String?): String? = raw?.trim()?.filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }?.take(48)?.takeIf { it.isNotEmpty() }

    private fun uniqueId(ctx: Ctx, raw: String?, type: String, path: String): String {
        val base = safeId(raw) ?: "${type}_$path"
        var id = base
        var n = 2
        while (!ctx.ids.add(id)) { id = "${base}_$n"; n++ }
        return id
    }

    private fun httpsUrl(raw: String?): String? {
        val u = raw?.trim() ?: return null
        if (u.length > 2000 || u.any { it.isWhitespace() || it.code < 32 }) return null
        return u.takeIf { it.startsWith("https://", ignoreCase = true) && it.length > 10 && it[8] != '/' }
    }

    /** Options may be strings, numbers or {label,value} objects. Returns the display labels. */
    private fun options(m: Map<String, Any?>, key: String, max: Int): List<String> =
        m.list(key).mapNotNull { o ->
            when (o) {
                is String -> clip(o, 120)
                is Number -> o.toString()
                is Map<*, *> -> clip((o["label"] ?: o["text"] ?: o["name"] ?: o["value"])?.toString(), 120)
                else -> null
            }
        }.distinct().take(max)

    private fun fail(ctx: Ctx, msg: String): Component? { ctx.problems += msg; return null }

    // ---- build -------------------------------------------------------------------------------------

    private fun build(m: Map<String, Any?>, ctx: Ctx, depth: Int, path: String): Component? {
        val rawType = m.s("type") ?: return fail(ctx, "component without a type")
        var type = ComponentRegistry.canonical(rawType) ?: return fail(ctx, "unknown component type \"${rawType.take(30)}\"")
        // Models use "text" both for a text field and for a paragraph: content-only payloads are paragraphs.
        if (type == "text" && m.s("label") == null && m.s("placeholder") == null && (m.s("content") != null || m.s("body") != null || m.s("markdown") != null)) type = "markdown"
        val version = (m.n("v") ?: m.n("version") ?: SCHEMA_VERSION.toDouble()).toInt()
        if (version != SCHEMA_VERSION) return fail(ctx, "unsupported schema version $version")
        if (depth > MAX_DEPTH) return fail(ctx, "components nested too deeply")
        if (++ctx.count > MAX_COMPONENTS) return fail(ctx, "too many components")
        val id = uniqueId(ctx, m.s("id"), type, path)

        return when (type) {
            "panel" -> panel(m, id, ctx, depth, path)
            "form" -> form(m, id, ctx, depth, path)
            "steps" -> steps(m, id, ctx, depth, path)
            "step" -> step(m, id, ctx, depth, path)
            "expandable" -> expandable(m, id, ctx, depth, path)
            "quiz" -> quiz(m, id, ctx)
            "switch" -> switch(m, id, ctx)
            "checkbox" -> checkbox(m, id, ctx)
            "radio", "dropdown" -> pick(m, type, rawType, id, ctx)
            "slider" -> slider(m, id, ctx)
            "text" -> textInput(m, rawType, id, ctx)
            "date" -> date(m, id, ctx)
            "button" -> button(m, id, ctx)
            "choices" -> choices(m, id, ctx)
            "summary" -> Component("summary", id, version, mapOfNotNull("title" to clip(m.s("title"), 100), "fields" to m.strs("fields").take(30).ifEmpty { null }))
            "callout" -> callout(m, rawType, id, ctx)
            "markdown" -> {
                val body = clip(m.s("body") ?: m.s("content") ?: m.s("markdown") ?: m.s("text") ?: m.s("label"), 6000)
                    ?: return fail(ctx, "empty text")
                Component("markdown", id, version, mapOf("body" to body))
            }
            "chart" -> chart(m, rawType, id, ctx)
            "flow" -> flow(m, rawType, id, ctx)
            "image" -> image(m, id, ctx)
            "gallery" -> gallery(m, id, ctx)
            "math" -> {
                val tex = clip(m.s("latex") ?: m.s("expression") ?: m.s("tex") ?: m.s("formula") ?: m.s("body"), 1500)
                    ?: return fail(ctx, "math without an expression")
                Component("math", id, version, mapOf("latex" to tex, "display" to (m.b("display") ?: true)))
            }
            "simulation" -> simulation(m, rawType, id, ctx)
            "progress" -> {
                val max = m.n("max")?.takeIf { it > 0 } ?: 100.0
                Component("progress", id, version, mapOfNotNull("label" to clip(m.s("label"), 100), "value" to (m.n("value") ?: 0.0).coerceIn(0.0, max), "max" to max))
            }
            else -> fail(ctx, "unsupported component \"$type\"")
        }
    }

    private fun mapOfNotNull(vararg pairs: Pair<String, Any?>): Map<String, Any?> = pairs.filter { it.second != null }.toMap()

    private fun childrenOf(m: Map<String, Any?>, keys: List<String>, ctx: Ctx, depth: Int, path: String, max: Int = 30): List<Component> {
        val key = keys.firstOrNull { m.list(it).isNotEmpty() } ?: return emptyList()
        val out = ArrayList<Component>()
        m.maps(key).take(max).forEachIndexed { i, cm ->
            val c = build(cm, ctx, depth + 1, "$path.$i")
            if (c != null) out += c
        }
        return out
    }

    private val CHILD_KEYS = listOf("children", "components", "controls", "fields", "items", "elements")

    // ---- containers --------------------------------------------------------------------------------

    private fun panel(m: Map<String, Any?>, id: String, ctx: Ctx, depth: Int, path: String): Component? {
        val kids = childrenOf(m, CHILD_KEYS, ctx, depth, path)
        if (kids.isEmpty()) return fail(ctx, "panel without valid children")
        return Component("panel", id, SCHEMA_VERSION, mapOfNotNull(
            "title" to clip(m.s("title") ?: m.s("label"), 120), "description" to clip(m.s("description"), 400), "summary" to (m.b("summary") ?: false)
        ), kids)
    }

    private fun expandable(m: Map<String, Any?>, id: String, ctx: Ctx, depth: Int, path: String): Component? {
        val title = clip(m.s("title") ?: m.s("summary") ?: m.s("label") ?: m.s("heading"), 160) ?: return fail(ctx, "expandable without a title")
        val body = clip(m.s("body") ?: m.s("content") ?: m.s("text") ?: m.s("markdown"), 8000)
        val kids = childrenOf(m, CHILD_KEYS, ctx, depth, path)
        if (body == null && kids.isEmpty()) return fail(ctx, "expandable \"$title\" has no content")
        return Component("expandable", id, SCHEMA_VERSION, mapOfNotNull("title" to title, "body" to body, "open" to (m.b("open") ?: m.b("expanded") ?: false)), kids)
    }

    private fun step(m: Map<String, Any?>, id: String, ctx: Ctx, depth: Int, path: String): Component? {
        val title = clip(m.s("title") ?: m.s("label") ?: m.s("name"), 160) ?: return fail(ctx, "step without a title")
        val kids = childrenOf(m, CHILD_KEYS, ctx, depth, path)
        return Component("step", id, SCHEMA_VERSION, mapOfNotNull("title" to title, "body" to clip(m.s("body") ?: m.s("content") ?: m.s("description"), 6000)), kids)
    }

    private fun stepList(m: Map<String, Any?>, ctx: Ctx, depth: Int, path: String): List<Component> =
        m.maps("steps").take(12).mapIndexedNotNull { i, sm -> build(sm + ("type" to "step"), ctx, depth + 1, "$path.s$i") }

    private fun steps(m: Map<String, Any?>, id: String, ctx: Ctx, depth: Int, path: String): Component? {
        val list = stepList(m, ctx, depth, path)
        if (list.isEmpty()) return fail(ctx, "steps without valid steps")
        return Component("steps", id, SCHEMA_VERSION, mapOfNotNull("title" to clip(m.s("title"), 120)), list)
    }

    private fun form(m: Map<String, Any?>, id: String, ctx: Ctx, depth: Int, path: String): Component? {
        var list = stepList(m, ctx, depth, path)
        if (list.isEmpty()) {
            // A flat form: its fields become one step.
            val kids = childrenOf(m, CHILD_KEYS, ctx, depth + 1, path)
            if (kids.isNotEmpty()) list = listOf(Component("step", uniqueId(ctx, null, "step", "$path.s0"), SCHEMA_VERSION, mapOfNotNull("title" to (clip(m.s("title"), 120) ?: "Details")), kids))
        }
        if (list.none { s -> s.children.any { it.type in INPUT_TYPES } }) return fail(ctx, "form without any input fields")
        return Component("form", id, SCHEMA_VERSION, mapOfNotNull(
            "title" to clip(m.s("title"), 120), "submitLabel" to (clip(m.s("submitLabel") ?: m.s("submit"), 40) ?: "Submit"),
            "summaryTitle" to (clip(m.s("summaryTitle"), 100) ?: "Submission summary"), "sendToChat" to (m.b("sendToChat") ?: false)
        ), list)
    }

    private val INPUT_TYPES = setOf("switch", "checkbox", "radio", "dropdown", "slider", "text", "date")

    // ---- quiz --------------------------------------------------------------------------------------

    private fun quiz(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val raw: List<Map<String, Any?>> = if (m.maps("questions").isNotEmpty()) m.maps("questions").take(30) else listOf(m)
        val qs = raw.mapNotNull { q ->
            val text = clip(q.s("question") ?: q.s("prompt") ?: q.s("text"), 500) ?: return@mapNotNull null
            val opts = options(q, "options", 8).ifEmpty { options(q, "choices", 8) }.ifEmpty { options(q, "answers", 8) }
            if (opts.size < 2) return@mapNotNull null
            val correct = correctIndex(q, opts) ?: return@mapNotNull null
            mapOfNotNull("question" to text, "options" to opts, "correct" to correct.toDouble(), "explanation" to (clip(q.s("explanation") ?: q.s("rationale"), 800) ?: ""))
        }
        if (qs.isEmpty()) return fail(ctx, "quiz without a valid question")
        return Component("quiz", id, SCHEMA_VERSION, mapOfNotNull("title" to clip(m.s("title"), 120), "questions" to qs))
    }

    /** Accepts an index, a letter ("B"), or the text of the right option, under several key names. */
    private fun correctIndex(q: Map<String, Any?>, opts: List<String>): Int? {
        for (key in listOf("correct", "correctAnswer", "correct_answer", "correctIndex", "correct_index", "answer", "correctOption")) {
            val v = q[key] ?: continue
            if (v is Number) { val i = v.toInt(); if (i in opts.indices) return i }
            if (v is String) {
                val t = v.trim()
                t.toIntOrNull()?.let { if (it in opts.indices) return it }
                if (t.length == 1 && t[0].uppercaseChar() in 'A'..'H') { val i = t[0].uppercaseChar() - 'A'; if (i in opts.indices) return i }
                val byText = opts.indexOfFirst { it.equals(t, ignoreCase = true) }
                if (byText >= 0) return byText
            }
        }
        return null
    }

    // ---- controls ----------------------------------------------------------------------------------

    private fun submit(m: Map<String, Any?>): String? = clip(m.s("submit") ?: m.s("sendLabel"), 40)

    private fun switch(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val label = clip(m.s("label") ?: m.s("title") ?: m.s("name"), 200) ?: return fail(ctx, "switch without a label")
        return Component("switch", id, SCHEMA_VERSION, mapOfNotNull("label" to label, "default" to (m.b("default") ?: m.b("value") ?: m.b("checked") ?: false), "required" to (m.b("required") ?: false), "submit" to submit(m)))
    }

    private fun checkbox(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val opts = options(m, "options", 12)
        if (opts.isNotEmpty()) {
            val chosen = (m.strs("default") + m.strs("selected")).filter { it in opts }
            return Component("checkbox", id, SCHEMA_VERSION, mapOfNotNull("label" to clip(m.s("label") ?: m.s("title"), 160), "options" to opts, "defaults" to chosen, "required" to (m.b("required") ?: false), "submit" to submit(m)))
        }
        val label = clip(m.s("label") ?: m.s("title") ?: m.s("name"), 200) ?: return fail(ctx, "checkbox without a label")
        return Component("checkbox", id, SCHEMA_VERSION, mapOfNotNull("label" to label, "default" to (m.b("default") ?: m.b("value") ?: m.b("checked") ?: false), "required" to (m.b("required") ?: false), "submit" to submit(m)))
    }

    private fun pick(m: Map<String, Any?>, type: String, rawType: String, id: String, ctx: Ctx): Component? {
        val opts = options(m, "options", 16).ifEmpty { options(m, "choices", 16) }.ifEmpty { options(m, "values", 16) }
        if (opts.size < 2) return fail(ctx, "$type needs at least two options")
        val def = clip(m.s("default") ?: m.s("selected") ?: m.s("value"), 120)?.takeIf { it in opts }
        // A "select" with only a few options reads better as radio buttons, but the payload's own type is respected.
        return Component(type, id, SCHEMA_VERSION, mapOfNotNull("label" to clip(m.s("label") ?: m.s("title"), 160), "options" to opts, "default" to def, "submit" to submit(m), "required" to (m.b("required") ?: false)))
    }

    private fun slider(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val min = m.n("min") ?: 0.0
        val max = m.n("max") ?: return fail(ctx, "slider without a max")
        if (max <= min) return fail(ctx, "slider range is empty")
        val step = (m.n("step") ?: 1.0).takeIf { it > 0 } ?: 1.0
        return Component("slider", id, SCHEMA_VERSION, mapOfNotNull(
            "label" to clip(m.s("label") ?: m.s("title"), 160), "min" to min, "max" to max, "step" to step,
            "default" to (m.n("default") ?: m.n("value") ?: min).coerceIn(min, max), "unit" to clip(m.s("unit"), 12), "submit" to submit(m)
        ))
    }

    private val FORMATS = setOf("text", "email", "number", "integer", "ip", "phone", "url")

    private fun textInput(m: Map<String, Any?>, rawType: String, id: String, ctx: Ctx): Component? {
        val label = clip(m.s("label") ?: m.s("title") ?: m.s("name") ?: m.s("placeholder"), 160) ?: return fail(ctx, "text input without a label")
        val rt = rawType.lowercase()
        val format = (m.s("format") ?: m.s("inputType") ?: m.s("kind"))?.trim()?.lowercase()?.takeIf { it in FORMATS }
            ?: when { rt == "email" -> "email"; rt == "number" -> "number"; else -> "text" }
        return Component("text", id, SCHEMA_VERSION, mapOfNotNull(
            "label" to label, "placeholder" to clip(m.s("placeholder") ?: m.s("hint"), 120), "format" to format,
            "required" to (m.b("required") ?: false), "multiline" to (m.b("multiline") ?: (rt == "textarea")),
            "minLength" to m.n("minLength")?.toInt()?.coerceIn(0, 2000)?.toDouble(), "maxLength" to (m.n("maxLength")?.toInt()?.coerceIn(1, 2000) ?: 500).toDouble(),
            "default" to clip(m.s("default") ?: m.s("value"), 500), "submit" to submit(m)
        ))
    }

    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private fun date(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val label = clip(m.s("label") ?: m.s("title") ?: m.s("name"), 160) ?: return fail(ctx, "date without a label")
        fun iso(k: String) = m.s(k)?.trim()?.takeIf { ISO_DATE.matches(it) }
        return Component("date", id, SCHEMA_VERSION, mapOfNotNull("label" to label, "required" to (m.b("required") ?: false), "min" to iso("min"), "max" to iso("max"), "default" to iso("default"), "submit" to submit(m)))
    }

    private fun button(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val label = clip(m.s("label") ?: m.s("title") ?: m.s("text"), 60) ?: return fail(ctx, "button without a label")
        val value = clip(m.s("value") ?: m.s("message") ?: m.s("url") ?: m.s("href"), 2000)
        val declared = m.s("action")?.trim()?.lowercase()
        val action = when {
            declared in setOf("send", "copy", "open", "toggle", "reset") -> declared!!
            m.s("toggleLabel") != null -> "toggle"
            m.s("url") != null || m.s("href") != null -> "open"
            value != null -> "send"
            else -> "toggle"
        }
        if (action == "open" && (value == null || !(value.startsWith("https://") || value.startsWith("http://") || value.startsWith("mailto:")))) return fail(ctx, "button link isn't a safe URL")
        if ((action == "send" || action == "copy") && value == null) return Component("button", id, SCHEMA_VERSION, mapOf("label" to label, "action" to action, "value" to label))
        return Component("button", id, SCHEMA_VERSION, mapOfNotNull("label" to label, "action" to action, "value" to value, "toggleLabel" to clip(m.s("toggleLabel"), 60)))
    }

    private fun choices(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val opts = options(m, "options", 8)
        if (opts.isEmpty()) return fail(ctx, "choices without options")
        return Component("choices", id, SCHEMA_VERSION, mapOf("options" to opts))
    }

    private fun callout(m: Map<String, Any?>, rawType: String, id: String, ctx: Ctx): Component? {
        val body = clip(m.s("body") ?: m.s("content") ?: m.s("text") ?: m.s("message"), 1500)
        val title = clip(m.s("title"), 120)
        if (body == null && title == null) return fail(ctx, "empty callout")
        val tone = (m.s("tone") ?: m.s("level") ?: m.s("severity") ?: rawType)?.trim()?.lowercase()
            ?.let { if (it == "warn" || it == "caution") "warning" else if (it == "danger") "error" else it }
            ?.takeIf { it in setOf("info", "warning", "success", "error") } ?: "info"
        return Component("callout", id, SCHEMA_VERSION, mapOfNotNull("tone" to tone, "title" to title, "body" to body))
    }

    // ---- data visualisation ---------------------------------------------------------------------------

    private fun numbers(a: Any?): List<Double> = (a as? List<*>).orEmpty().take(24).mapNotNull {
        when (it) { is Number -> it.toDouble(); is String -> it.trim().toDoubleOrNull(); else -> null }
    }.filter { it.isFinite() }

    private fun labelsOf(a: Any?): List<String> = (a as? List<*>).orEmpty().take(24).mapNotNull {
        when (it) { is String -> it.trim().take(40).ifEmpty { null }; is Number -> it.toString(); else -> null }
    }

    /** One dataset's labels + series, from any of the shapes models send (series, chart.js datasets, data pairs, values). */
    private fun datasetOf(m: Map<String, Any?>): Pair<List<String>, List<Map<String, Any?>>>? {
        var labels = labelsOf(m["labels"] ?: m["categories"] ?: m["x"])
        val series = ArrayList<Map<String, Any?>>()
        for (s in m.maps("series").ifEmpty { m.maps("datasets") }.take(4)) {
            val vals = numbers(s["values"] ?: s["data"] ?: s["y"])
            if (vals.isNotEmpty()) series += mapOf("name" to (clip((s["name"] ?: s["label"])?.toString(), 40) ?: ""), "values" to vals)
        }
        if (series.isEmpty()) {
            val pairs = m.maps("data").ifEmpty { m.maps("slices") }.ifEmpty { m.maps("points") }
            if (pairs.isNotEmpty()) {
                val ls = ArrayList<String>(); val vs = ArrayList<Double>()
                for (p in pairs.take(24)) {
                    val v = numbers(listOf(p["value"] ?: p["y"] ?: p["count"] ?: p["amount"])).firstOrNull() ?: continue
                    ls += (clip((p["label"] ?: p["name"] ?: p["x"] ?: p["category"])?.toString(), 40) ?: "${ls.size + 1}"); vs += v
                }
                if (vs.isNotEmpty()) { labels = ls; series += mapOf("name" to (clip(m.s("seriesName") ?: m.s("unit"), 40) ?: ""), "values" to vs) }
            }
        }
        if (series.isEmpty()) {
            val vals = numbers(m["values"] ?: m["data"])
            if (vals.isNotEmpty()) series += mapOf("name" to "", "values" to vals)
        }
        if (series.isEmpty()) return null
        val n = series.maxOf { (it["values"] as List<*>).size }
        val fixed = (0 until n).map { labels.getOrNull(it) ?: "${it + 1}" }
        return fixed to series
    }

    private fun chart(m: Map<String, Any?>, rawType: String, id: String, ctx: Ctx): Component? {
        val kindRaw = (m.s("kind") ?: m.s("chartType") ?: m.s("variant") ?: m.s("style") ?: rawType).lowercase()
        val kind = when {
            "pie" in kindRaw || "donut" in kindRaw || "doughnut" in kindRaw -> "pie"
            "line" in kindRaw || "area" in kindRaw || "scatter" in kindRaw || "trend" in kindRaw -> "line"
            else -> "bar"
        }
        val switcher = m.maps("datasets").filter { it["series"] != null || (it["labels"] != null && (it["values"] != null || it["data"] != null)) }
        val sets = ArrayList<Map<String, Any?>>()
        for (d in switcher.take(6)) {
            val ds = datasetOf(d) ?: continue
            sets += mapOf("name" to (clip((d["name"] ?: d["title"] ?: d["label"])?.toString(), 40) ?: "Dataset ${sets.size + 1}"), "labels" to ds.first, "series" to ds.second)
        }
        @Suppress("UNCHECKED_CAST")
        val primary: Pair<List<String>, List<Map<String, Any?>>>? =
            if (sets.isNotEmpty()) Pair(sets[0]["labels"] as List<String>, sets[0]["series"] as List<Map<String, Any?>>) else datasetOf(m)
        if (primary == null) return fail(ctx, "chart without numeric data")
        return Component("chart", id, SCHEMA_VERSION, mapOfNotNull(
            "kind" to kind, "title" to clip(m.s("title"), 120), "labels" to primary.first, "series" to primary.second,
            "datasets" to sets.takeIf { it.size > 1 }, "note" to clip(m.s("interpretation") ?: m.s("note") ?: m.s("description"), 600), "unit" to clip(m.s("unit"), 12)
        ))
    }

    private fun flow(m: Map<String, Any?>, rawType: String, id: String, ctx: Ctx): Component? {
        val nodes = ArrayList<Map<String, Any?>>()
        for (n in m.list("nodes").take(24)) {
            when (n) {
                is String -> clip(n, 60)?.let { nodes += mapOf("id" to it, "label" to it) }
                is Map<*, *> -> {
                    val label = clip((n["label"] ?: n["name"] ?: n["title"] ?: n["text"])?.toString(), 60)
                    val nid = safeId(n["id"]?.toString()) ?: label?.let { safeId(it.lowercase().replace(' ', '_')) }
                    if (nid != null) nodes += mapOf("id" to nid, "label" to (label ?: nid))
                }
            }
        }
        val uniq = nodes.distinctBy { it["id"] }
        if (uniq.isEmpty()) return fail(ctx, "diagram without nodes")
        val ids = uniq.map { it["id"] as String }.toSet()
        val byLabel = uniq.associate { (it["label"] as String).lowercase() to (it["id"] as String) }
        fun ref(x: Any?): String? { val t = x?.toString()?.trim() ?: return null; return if (t in ids) t else (safeId(t)?.takeIf { it in ids } ?: byLabel[t.lowercase()]) }
        val edges = ArrayList<Map<String, Any?>>()
        for (e in m.list("edges").ifEmpty { m.list("links") }.ifEmpty { m.list("connections") }.take(48)) {
            val (f, t, l) = when (e) {
                is Map<*, *> -> Triple(ref(e["from"] ?: e["source"] ?: e["a"]), ref(e["to"] ?: e["target"] ?: e["b"]), clip((e["label"] ?: e["text"])?.toString(), 40))
                is List<*> -> Triple(ref(e.getOrNull(0)), ref(e.getOrNull(1)), clip(e.getOrNull(2)?.toString(), 40))
                is String -> { val p = e.split("->", "→", "=>"); Triple(ref(p.getOrNull(0)), ref(p.getOrNull(1)), null) }
                else -> Triple(null, null, null)
            }
            if (f != null && t != null && f != t) edges += mapOfNotNull("from" to f, "to" to t, "label" to l)
        }
        // Nodes without any edges read as a sequence.
        val finalEdges = if (edges.isEmpty() && uniq.size > 1) uniq.zipWithNext().map { (a, b) -> mapOf("from" to a["id"], "to" to b["id"]) } else edges
        val kind = if ("network" in rawType.lowercase() || "topology" in rawType.lowercase() || m.s("kind")?.lowercase() == "network") "network" else "flow"
        return Component("flow", id, SCHEMA_VERSION, mapOfNotNull(
            "title" to clip(m.s("title"), 120), "kind" to kind, "nodes" to uniq, "edges" to finalEdges,
            "direction" to (if (m.s("direction")?.uppercase() in setOf("LR", "RL", "HORIZONTAL")) "LR" else "TB")
        ))
    }

    // ---- media / education -----------------------------------------------------------------------------

    private fun imageMap(o: Any?): Map<String, Any?>? {
        val m: Map<String, Any?> = when (o) {
            is String -> mapOf("url" to o)
            is Map<*, *> -> o.entries.associate { it.key.toString() to it.value }
            else -> return null
        }
        val url = httpsUrl(m.s("url") ?: m.s("src") ?: m.s("href")) ?: return null
        return mapOfNotNull("url" to url, "alt" to (clip(m.s("alt") ?: m.s("title"), 200) ?: ""), "caption" to clip(m.s("caption") ?: m.s("description"), 400))
    }

    private fun image(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val img = imageMap(m) ?: return fail(ctx, "image needs an https URL")
        return Component("image", id, SCHEMA_VERSION, img)
    }

    private fun gallery(m: Map<String, Any?>, id: String, ctx: Ctx): Component? {
        val imgs = m.list("images").ifEmpty { m.list("items") }.ifEmpty { m.list("urls") }.take(12).mapNotNull { imageMap(it) }
        if (imgs.isEmpty()) return fail(ctx, "gallery without valid https images")
        return Component("gallery", id, SCHEMA_VERSION, mapOfNotNull("title" to clip(m.s("title"), 120), "images" to imgs))
    }

    private fun simulation(m: Map<String, Any?>, rawType: String, id: String, ctx: Ctx): Component? {
        val k = (m.s("kind") ?: m.s("simulation") ?: m.s("circuit") ?: m.s("variant") ?: rawType).lowercase()
        val kind = when {
            "demux" in k || "demultiplex" in k -> "demux"
            "mux" in k || "multiplex" in k -> "mux"
            else -> return fail(ctx, "unknown simulation \"${k.take(30)}\"")
        }
        return Component("simulation", id, SCHEMA_VERSION, mapOfNotNull("kind" to kind, "title" to clip(m.s("title"), 120), "autoDemo" to (m.b("autoDemo") ?: true)))
    }
}
