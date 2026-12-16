package com.nexusforge.studio.richcontent

/** Only these URL schemes are ever opened from a reply. */
object UrlPolicy {
    fun safe(raw: String): String? {
        val u = raw.trim()
        if (u.isEmpty() || u.length > 2000 || u.any { it.isWhitespace() || it.code < 32 }) return null
        val scheme = u.substringBefore(':', "").lowercase()
        if (scheme !in setOf("http", "https", "mailto")) return null
        if (scheme != "mailto" && !u.substringAfter("://", "").let { it.isNotEmpty() && it[0] != '/' }) return null
        return u
    }
}

/** Longest-path layering for diagrams. Edges that would close a cycle are ignored for layering only. */
object FlowLayout {
    fun layers(ids: List<String>, edges: List<Pair<String, String>>): List<List<String>> {
        val level = HashMap<String, Int>().apply { ids.forEach { put(it, 0) } }
        for (pass in 0 until ids.size) {
            var changed = false
            for ((from, to) in edges) {
                val want = (level[from] ?: 0) + 1
                if (want > (level[to] ?: 0) && want < ids.size) { level[to] = want; changed = true }
            }
            if (!changed) break
        }
        return ids.groupBy { level[it] ?: 0 }.toSortedMap().values.toList()
    }
}
