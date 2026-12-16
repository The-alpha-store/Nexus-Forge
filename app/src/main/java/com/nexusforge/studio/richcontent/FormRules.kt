package com.nexusforge.studio.richcontent

/** Reading a control's current value (stored value, else its default) in both raw and human-readable form. */
object ControlValues {
    private fun fmt(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.2f".format(d)

    fun raw(c: Component, store: ComponentStateStore, prefix: String = ""): String? {
        val key = prefix + c.id
        return when (c.type) {
            "switch" -> store.get(key) ?: (c.bool("default") ?: false).toString()
            "checkbox" ->
                if (c.strs("options").isNotEmpty()) (if (store.has(key)) store.getList(key) else c.strs("defaults")).joinToString(ComponentStateStore.SEP)
                else store.get(key) ?: (c.bool("default") ?: false).toString()
            "radio", "dropdown" -> store.get(key) ?: c.str("default")
            "slider" -> store.getNum(key, c.num("default") ?: c.num("min") ?: 0.0).toString()
            "text", "date" -> store.get(key) ?: c.str("default")
            "button" -> if (c.str("action") == "toggle") store.getBool(key).toString() else null
            else -> null
        }
    }

    fun display(c: Component, store: ComponentStateStore, prefix: String = ""): String {
        val v = raw(c, store, prefix)
        return when (c.type) {
            "switch" -> if (v == "true") "On" else "Off"
            "checkbox" ->
                if (c.strs("options").isNotEmpty()) (v?.split(ComponentStateStore.SEP)?.filter { it.isNotEmpty() }.orEmpty()).joinToString(", ").ifEmpty { "None" }
                else if (v == "true") "Yes" else "No"
            "radio", "dropdown", "text", "date" -> v?.takeIf { it.isNotBlank() } ?: "—"
            "slider" -> fmt(v?.toDoubleOrNull() ?: 0.0) + (c.str("unit")?.let { " $it" } ?: "")
            "button" -> if (v == "true") "On" else "Off"
            else -> "—"
        }
    }

    fun label(c: Component): String = c.str("label") ?: c.str("title") ?: c.id
}

/** Validation for form fields. Only named formats are supported: there are no model-supplied regular expressions. */
object FormRules {
    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")
    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun isIPv4(s: String): Boolean {
        val p = s.split('.')
        return p.size == 4 && p.all { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) && it.toInt() in 0..255 }
    }

    /** An error message, or null when the value is acceptable. [raw] is what [ControlValues.raw] returned. */
    fun validate(c: Component, raw: String?): String? {
        val required = c.bool("required") == true
        val v = raw?.trim().orEmpty()
        return when (c.type) {
            "text" -> {
                if (v.isEmpty()) return if (required) "Required" else null
                val min = c.num("minLength")?.toInt()
                if (min != null && v.length < min) return "At least $min characters"
                val max = c.num("maxLength")?.toInt()
                if (max != null && v.length > max) return "At most $max characters"
                when (c.str("format")) {
                    "email" -> if (EMAIL.matches(v)) null else "Enter a valid email address"
                    "number" -> if (v.toDoubleOrNull() != null) null else "Enter a number"
                    "integer" -> if (v.toLongOrNull() != null) null else "Enter a whole number"
                    "ip" -> if (isIPv4(v)) null else "Enter a valid IPv4 address, like 192.168.1.10"
                    "phone" -> if (v.all { it.isDigit() || it in "+-() " } && v.count { it.isDigit() } in 7..15) null else "Enter a valid phone number"
                    "url" -> if ((v.startsWith("http://") || v.startsWith("https://")) && v.none { it.isWhitespace() } && v.length > 8) null else "Enter a valid URL starting with https://"
                    else -> null
                }
            }
            "date" -> when {
                v.isEmpty() -> if (required) "Choose a date" else null
                !ISO_DATE.matches(v) -> "Choose a date"
                c.str("min") != null && v < c.str("min")!! -> "Must be on or after ${c.str("min")}"
                c.str("max") != null && v > c.str("max")!! -> "Must be on or before ${c.str("max")}"
                else -> null
            }
            "radio", "dropdown" -> if (required && v.isEmpty()) "Choose an option" else null
            "checkbox" ->
                if (c.strs("options").isNotEmpty()) { if (required && v.isEmpty()) "Select at least one" else null }
                else if (required && v != "true") "This must be checked" else null
            "switch" -> if (required && v != "true") "This must be on" else null
            else -> null
        }
    }

    /** Errors for every control in [controls], keyed by component id (state keys use [prefix] + id). */
    fun validateAll(controls: List<Component>, store: ComponentStateStore, prefix: String = ""): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (c in controls) validate(c, ControlValues.raw(c, store, prefix))?.let { out[c.id] = it }
        return out
    }
}
