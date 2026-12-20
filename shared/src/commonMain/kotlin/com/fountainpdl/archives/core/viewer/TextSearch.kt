package com.fountainpdl.archives.core.viewer

/** Find and replace over plain text. Matches never overlap. */
object TextSearch {
    fun findAll(text: String, query: String, matchCase: Boolean): List<Int> {
        if (query.isEmpty()) return emptyList()
        val found = ArrayList<Int>()
        var from = 0
        while (true) {
            val at = text.indexOf(query, from, ignoreCase = !matchCase)
            if (at < 0) break
            found.add(at)
            from = at + query.length
        }
        return found
    }

    /** Start of the first match at or after [from] (or the last one before [from] when going back), wrapping around. */
    fun next(text: String, query: String, matchCase: Boolean, from: Int, forward: Boolean = true): Int? {
        val all = findAll(text, query, matchCase)
        if (all.isEmpty()) return null
        return if (forward) all.firstOrNull { it >= from } ?: all.first()
        else all.lastOrNull { it < from } ?: all.last()
    }

    fun replaceAll(text: String, query: String, replacement: String, matchCase: Boolean): Pair<String, Int> {
        val all = findAll(text, query, matchCase)
        if (all.isEmpty()) return text to 0
        val out = StringBuilder(text.length)
        var last = 0
        for (start in all) {
            out.append(text, last, start).append(replacement)
            last = start + query.length
        }
        out.append(text, last, text.length)
        return out.toString() to all.size
    }

    /** Replaces the match that starts at [start]. */
    fun replaceAt(text: String, start: Int, length: Int, replacement: String): String =
        text.substring(0, start) + replacement + text.substring(start + length)
}
