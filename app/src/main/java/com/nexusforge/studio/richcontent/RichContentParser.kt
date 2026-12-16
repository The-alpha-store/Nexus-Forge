package com.nexusforge.studio.richcontent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

enum class Align { LEFT, CENTER, RIGHT }

class ParsedTable(val header: List<String>, val rows: List<List<String>>, val aligns: List<Align>, val consumed: Int) {
    val columns: Int get() = header.size
}

/**
 * Parsing for assistant replies: splits text into blocks (Markdown, code, component payloads, display math, images),
 * parses component JSON leniently (models add trailing commas and comments), and parses GitHub-style tables.
 */
object RichContentParser {

    // ---- component payloads --------------------------------------------------------------------------

    private const val MAX_PAYLOAD = 40_000

    /** Fence languages that mean "this is a component payload". Plain `json` fences are code, never components. */
    val COMPONENT_LANGUAGES = setOf("ui", "component", "rich")

    private fun toPlain(e: Any?, depth: Int = 0): Any? {
        if (depth > 14) return null
        return when (e) {
            is JsonObject -> LinkedHashMap<String, Any?>().also { m -> for ((k, v) in e) m[k] = toPlain(v, depth + 1) }
            is JsonArray -> e.map { toPlain(it, depth + 1) }
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> e.booleanOrNull
                e.doubleOrNull != null -> e.doubleOrNull
                else -> null
            }
            else -> null
        }
    }

    /** Strict parse first; on failure repair the usual model slips (comments, trailing commas, smart quotes, BOM). */
    @Suppress("UNCHECKED_CAST")
    fun parseJson(raw: String): Map<String, Any?>? {
        if (raw.isBlank() || raw.length > MAX_PAYLOAD) return null
        for (candidate in listOf(raw.trim(), repair(raw), repair(raw.replace('\u201C', '"').replace('\u201D', '"')))) {
            try {
                val el = Json.parseToJsonElement(candidate)
                if (el is JsonObject) return toPlain(el) as? Map<String, Any?>
            } catch (e: Exception) { /* try the repaired text */ }
        }
        return null
    }

    /** Removes // and /* */ comments and trailing commas (outside strings) and the BOM. */
    fun repair(raw: String): String {
        val s = raw.trim().removePrefix("\uFEFF")
        val sb = StringBuilder(s.length)
        var i = 0
        var inStr = false
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                sb.append(c)
                if (c == '\\' && i + 1 < s.length) { sb.append(s[i + 1]); i += 2; continue }
                if (c == '"') inStr = false
                i++; continue
            }
            when {
                c == '"' -> { inStr = true; sb.append(c) }
                c == '/' && i + 1 < s.length && s[i + 1] == '/' -> { while (i < s.length && s[i] != '\n') i++; continue }
                c == '/' && i + 1 < s.length && s[i + 1] == '*' -> { i += 2; while (i + 1 < s.length && !(s[i] == '*' && s[i + 1] == '/')) i++; i += 2; continue }
                c == ',' -> {
                    var j = i + 1
                    while (j < s.length && s[j].isWhitespace()) j++
                    if (j < s.length && (s[j] == '}' || s[j] == ']')) { i++; continue }
                    sb.append(c)
                }
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    /** Parses and validates one component payload. */
    fun parseComponent(raw: String): ParseResult {
        val plain = parseJson(raw) ?: return ParseResult(null, listOf("not a valid JSON object"))
        return ComponentValidator.validate(plain)
    }

    /**
     * For a plain ```json fence INSIDE a component body: is it really a component, or just a JSON example?
     * It must validate AND look like one (a known type plus at least one other property of its own).
     */
    fun asEmbeddedComponent(raw: String): Component? {
        val plain = parseJson(raw) ?: return null
        if (plain.size < 2 || ComponentRegistry.canonical(plain.s("type")) == null) return null
        return ComponentValidator.validate(plain).component
    }

    // ---- block splitting --------------------------------------------------------------------------------

    private val FENCE = Regex("^\\s*`{3,}\\s*([^\\s`]*)[^`]*$")
    private val IMAGE = Regex("!\\[([^\\]]*)]\\(\\s*([^)\\s]+)(?:\\s+\"([^\"]*)\")?\\s*\\)")
    private val IMAGE_ONLY_LINE = Regex("^\\s*(?:!\\[[^\\]]*]\\(\\s*[^)\\s]+(?:\\s+\"[^\"]*\")?\\s*\\)\\s*)+$")

    fun splitBlocks(raw: String): List<RichBlock> {
        if (raw.isEmpty()) return emptyList()
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = ArrayList<RichBlock>()
        val text = StringBuilder()
        fun flush() {
            val t = text.toString().trim('\n')
            if (t.isNotBlank()) out += RichBlock.Markdown(t)
            text.setLength(0)
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = FENCE.matchEntire(line)
            if (fence != null) {
                flush()
                val lang = fence.groupValues[1].trim().ifBlank { null }
                val body = ArrayList<String>()
                var j = i + 1
                var closed = false
                while (j < lines.size) {
                    if (lines[j].trim().startsWith("```") && lines[j].trim().trim('`').isBlank()) { closed = true; break }
                    body += lines[j]; j++
                }
                val code = body.joinToString("\n").trimEnd()
                out += if (lang != null && lang.lowercase() in COMPONENT_LANGUAGES) RichBlock.Ui(code, !closed) else RichBlock.Code(lang, code, !closed)
                i = if (closed) j + 1 else lines.size
                continue
            }
            val trimmed = line.trim()
            // Display math: $$ … $$ (one line or several), or \[ … \]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                val close = if (trimmed.startsWith("$$")) "$$" else "\\]"
                val open = if (trimmed.startsWith("$$")) "$$" else "\\["
                val rest = trimmed.removePrefix(open)
                val endIdx = rest.indexOf(close)
                if (endIdx >= 0 && rest.substring(endIdx + close.length).isBlank()) {
                    flush(); out += RichBlock.DisplayMath(rest.substring(0, endIdx).trim()); i++; continue
                }
                if (endIdx < 0) {
                    val body = StringBuilder(rest)
                    var j = i + 1
                    var closed = false
                    while (j < lines.size && j < i + 40) {
                        val l = lines[j]
                        val e = l.indexOf(close)
                        if (e >= 0) { body.append('\n').append(l.substring(0, e)); closed = l.substring(e + close.length).isBlank(); break }
                        body.append('\n').append(l); j++
                    }
                    if (closed) { flush(); out += RichBlock.DisplayMath(body.toString().trim()); i = j + 1; continue }
                }
            }
            // Images: a line made only of ![alt](url) items, plus consecutive such lines, becomes one gallery.
            if (IMAGE_ONLY_LINE.matches(line)) {
                flush()
                val imgs = ArrayList<ImageRef>()
                var j = i
                while (j < lines.size && (IMAGE_ONLY_LINE.matches(lines[j]) || (lines[j].isBlank() && j + 1 < lines.size && IMAGE_ONLY_LINE.matches(lines[j + 1])))) {
                    for (m in IMAGE.findAll(lines[j])) imgs += ImageRef(m.groupValues[2], m.groupValues[1].trim(), m.groupValues[3].trim())
                    j++
                }
                out += RichBlock.Images(imgs.take(12))
                i = j; continue
            }
            text.append(line)
            if (i < lines.lastIndex) text.append('\n')
            i++
        }
        flush()
        return out
    }

    // ---- tables -------------------------------------------------------------------------------------------

    private val SEPARATOR_CELL = Regex("^:?-+:?$")

    /** Splits one row on unescaped pipes that are outside `code` and $math$. */
    fun splitRow(line: String): List<String> {
        val t = line.trim()
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var inCode = false
        var inMath = false
        var i = 0
        while (i < t.length) {
            val ch = t[i]
            when {
                ch == '\\' && i + 1 < t.length && t[i + 1] == '|' -> { cur.append('|'); i++ }
                ch == '`' -> { inCode = !inCode; cur.append(ch) }
                // "$" only opens/closes math when it hugs a non-space, non-digit ("$5 | $6" is prices, not math).
                ch == '$' && !inCode && i + 1 < t.length && !t[i + 1].isWhitespace() && (inMath || !t[i + 1].isDigit()) -> { inMath = !inMath; cur.append(ch) }
                ch == '|' && !inCode && !inMath -> { cells += cur.toString().trim(); cur.setLength(0) }
                else -> cur.append(ch)
            }
            i++
        }
        cells += cur.toString().trim()
        var out: List<String> = cells
        if (t.startsWith("|") && out.isNotEmpty()) out = out.drop(1)
        if (t.endsWith("|") && !t.endsWith("\\|") && out.isNotEmpty()) out = out.dropLast(1)
        return out
    }

    /** A GitHub-style table starting at [start]: header row, separator row (":-:" with ONE dash is fine), body rows. */
    fun parseTable(lines: List<String>, start: Int): ParsedTable? {
        if (start + 1 >= lines.size || !lines[start].contains('|')) return null
        if (!lines[start + 1].contains('|')) return null // "---" under a paragraph is a rule, not a table
        val sepCells = splitRow(lines[start + 1])
        if (sepCells.isEmpty() || !sepCells.all { SEPARATOR_CELL.matches(it.replace(" ", "")) }) return null
        val header = splitRow(lines[start])
        if (header.isEmpty() || (header.size == 1 && header[0].isBlank())) return null
        val body = ArrayList<List<String>>()
        var i = start + 2
        while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) { body += splitRow(lines[i]); i++ }
        val columns = maxOf(header.size, sepCells.size)
        fun fit(r: List<String>) = (0 until columns).map { r.getOrNull(it) ?: "" }
        val aligns = (0 until columns).map { c ->
            val s = sepCells.getOrNull(c)?.replace(" ", "") ?: "-"
            when { s.startsWith(":") && s.endsWith(":") -> Align.CENTER; s.endsWith(":") -> Align.RIGHT; else -> Align.LEFT }
        }
        return ParsedTable(fit(header), body.map { fit(it) }, aligns, i - start)
    }

    // ---- streaming ----------------------------------------------------------------------------------------

    /**
     * If the text ends INSIDE a fenced block (an odd number of fence lines), returns the text cut back to just
     * before that block. Used when a reply was truncated: the half-written block must not be kept.
     */
    fun withoutOpenFence(text: String): Pair<String, Boolean> {
        val lines = text.split("\n")
        var open = -1
        var inFence = false
        var offset = 0
        var openOffset = 0
        for (l in lines) {
            if (l.trim().startsWith("```")) {
                if (!inFence) { inFence = true; open = offset; openOffset = offset } else inFence = false
            }
            offset += l.length + 1
        }
        return if (inFence && open >= 0) text.substring(0, openOffset).trimEnd() to true else text to false
    }
}
