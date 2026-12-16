package com.nexusforge.studio.richcontent

/**
 * Where the interactive state of ONE rich block lives: a flat id -> text map (booleans as "true"/"false", numbers
 * as text, lists joined with a separator). State is keyed by stable component ids, never by position, so
 * re-parsing the same block while a reply is still streaming finds exactly the same values again.
 *
 * Backed by any [MutableMap]; the UI passes Compose's snapshot-aware map so reads recompose when a value changes.
 */
class ComponentStateStore(private val map: MutableMap<String, String> = HashMap()) {

    fun get(key: String): String? = map[key]
    fun set(key: String, value: String) { map[key] = value }
    fun remove(key: String) { map.remove(key) }
    fun has(key: String): Boolean = map.containsKey(key)

    fun getBool(key: String, default: Boolean = false): Boolean = map[key]?.let { it == "true" } ?: default
    fun setBool(key: String, v: Boolean) { map[key] = v.toString() }

    fun getNum(key: String, default: Double): Double = map[key]?.toDoubleOrNull() ?: default
    fun setNum(key: String, v: Double) { map[key] = v.toString() }

    fun getInt(key: String, default: Int): Int = map[key]?.toIntOrNull() ?: default
    fun setInt(key: String, v: Int) { map[key] = v.toString() }

    /** Multi-select values (checkbox groups). */
    fun getList(key: String): List<String> = map[key]?.split(SEP)?.filter { it.isNotEmpty() }.orEmpty()
    fun setList(key: String, v: List<String>) { map[key] = v.joinToString(SEP) }

    /** Forget everything whose key starts with [prefix] (a quiz restart, a form reset). */
    fun clearPrefix(prefix: String) {
        for (k in map.keys.toList()) if (k.startsWith(prefix)) map.remove(k)
    }

    fun clearAll() = map.clear()

    /** For saving across configuration changes. */
    fun flat(): List<String> = map.entries.flatMap { listOf(it.key, it.value) }

    companion object {
        const val SEP = "\u001F"
        fun restore(flat: List<String>, into: MutableMap<String, String>): ComponentStateStore {
            var i = 0
            while (i + 1 < flat.size) { into[flat[i]] = flat[i + 1]; i += 2 }
            return ComponentStateStore(into)
        }
    }
}
