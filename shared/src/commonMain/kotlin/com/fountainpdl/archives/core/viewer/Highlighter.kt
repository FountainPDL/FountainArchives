package com.fountainpdl.archives.core.viewer

enum class Token { PLAIN, KEYWORD, STRING, COMMENT, NUMBER, TAG, ATTRIBUTE, HEADING, EMPHASIS, KEY }

/** A coloured stretch of text: characters from [start] up to but not including [end]. */
class Span(val start: Int, val end: Int, val token: Token) {
    override fun toString() = "$token[$start,$end)"
}

/**
 * Splits text into coloured stretches in a single left-to-right pass, so cost grows in step with
 * the text and a damaged or unfinished file can never cause a hang. Anything not covered by a
 * span is plain.
 */
object Highlighter {
    fun spans(text: CharSequence, language: Language): List<Span> = when (language.family) {
        Family.PLAIN -> emptyList()
        Family.MARKUP -> markup(text)
        Family.MARKDOWN -> markdown(text)
        Family.JSON -> code(text, language, jsonKeys = true)
        Family.CODE -> code(text, language, jsonKeys = false)
    }

    private fun isWordStart(c: Char) = c.isLetter() || c == '_' || c == '$' || c == '@'
    private fun isWordPart(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

    private fun code(text: CharSequence, language: Language, jsonKeys: Boolean): List<Span> {
        val out = ArrayList<Span>()
        val n = text.length
        var i = 0
        fun startsWith(prefix: String, at: Int): Boolean {
            if (at + prefix.length > n) return false
            for (k in prefix.indices) {
                val a = text[at + k]
                val b = prefix[k]
                if (a != b && !(language.caseInsensitive && a.equals(b, ignoreCase = true))) return false
            }
            return true
        }
        val lineComments = language.lineComments
        val block = language.blockComment
        while (i < n) {
            val c = text[i]
            // Comments first: "//" must win over a lone "/".
            val line = lineComments.firstOrNull { startsWith(it, i) && (!it.first().isLetter() || atLineStart(text, i)) }
            if (line != null) {
                var e = i
                while (e < n && text[e] != '\n') e++
                out.add(Span(i, e, Token.COMMENT))
                i = e
                continue
            }
            if (block != null && startsWith(block.first, i)) {
                val close = indexOf(text, block.second, i + block.first.length)
                val e = if (close < 0) n else close + block.second.length
                out.add(Span(i, e, Token.COMMENT))
                i = e
                continue
            }
            if (c in language.quotes) {
                var e: Int
                if (language.tripleQuotes && startsWith("$c$c$c", i)) {
                    val close = indexOf(text, "$c$c$c", i + 3)
                    e = if (close < 0) n else close + 3
                } else {
                    e = i + 1
                    // Single and double quoted strings end at a line break; backticks may span lines.
                    while (e < n && text[e] != c && (c == '`' || text[e] != '\n')) {
                        if (text[e] == '\\' && e + 1 < n) e++
                        e++
                    }
                    if (e < n && text[e] == c) e++
                }
                val isKey = jsonKeys && c == '"' && nextNonSpaceIs(text, e, ':')
                out.add(Span(i, e, if (isKey) Token.KEY else Token.STRING))
                i = e
                continue
            }
            if (c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit() && (i == 0 || !isWordPart(text[i - 1])))) {
                if (i > 0 && isWordPart(text[i - 1])) {
                    i++
                    continue
                }
                var e = i + 1
                while (e < n && (text[e].isLetterOrDigit() || text[e] == '.' || text[e] == '_')) e++
                out.add(Span(i, e, Token.NUMBER))
                i = e
                continue
            }
            if (isWordStart(c)) {
                var e = i + 1
                while (e < n && isWordPart(text[e])) e++
                val word = text.substring(i, e)
                val key = if (language.caseInsensitive) word.lowercase() else word
                if (key in language.matchKeywords) out.add(Span(i, e, Token.KEYWORD))
                i = e
                continue
            }
            i++
        }
        return out
    }

    private fun markup(text: CharSequence): List<Span> {
        val out = ArrayList<Span>()
        val n = text.length
        var i = 0
        while (i < n) {
            if (text[i] != '<') {
                i++
                continue
            }
            if (startsWith(text, "<!--", i)) {
                val close = indexOf(text, "-->", i + 4)
                val e = if (close < 0) n else close + 3
                out.add(Span(i, e, Token.COMMENT))
                i = e
                continue
            }
            // A tag: name, then attributes with quoted values, up to ">".
            var e = i + 1
            if (e < n && (text[e] == '/' || text[e] == '!' || text[e] == '?')) e++
            val nameStart = e
            while (e < n && (text[e].isLetterOrDigit() || text[e] == ':' || text[e] == '-' || text[e] == '_' || text[e] == '.')) e++
            if (e == nameStart && !(nameStart > i + 1)) {
                i++
                continue
            }
            out.add(Span(i, e, Token.TAG))
            while (e < n && text[e] != '>') {
                val c = text[e]
                if (c == '"' || c == '\'') {
                    var s = e + 1
                    while (s < n && text[s] != c) s++
                    val end = minOf(n, s + 1)
                    out.add(Span(e, end, Token.STRING))
                    e = end
                } else if (c.isLetter() || c == '_' || c == ':') {
                    var s = e + 1
                    while (s < n && (text[s].isLetterOrDigit() || text[s] == '-' || text[s] == '_' || text[s] == ':' || text[s] == '.')) s++
                    out.add(Span(e, s, Token.ATTRIBUTE))
                    e = s
                } else {
                    e++
                }
            }
            if (e < n) {
                out.add(Span(e, e + 1, Token.TAG))
                e++
            }
            i = e
        }
        return out
    }

    private fun markdown(text: CharSequence): List<Span> {
        val out = ArrayList<Span>()
        val n = text.length
        var i = 0
        var fenced = false
        while (i < n) {
            var e = i
            while (e < n && text[e] != '\n') e++
            val lineStart = i
            val first = if (lineStart < e) text[lineStart] else ' '
            when {
                startsWith(text, "```", lineStart) || startsWith(text, "~~~", lineStart) -> {
                    fenced = !fenced
                    out.add(Span(lineStart, e, Token.COMMENT))
                }
                fenced -> out.add(Span(lineStart, e, Token.STRING))
                first == '#' -> out.add(Span(lineStart, e, Token.HEADING))
                first == '>' -> out.add(Span(lineStart, e, Token.COMMENT))
                (first == '-' || first == '*' || first == '+') && lineStart + 1 < e && text[lineStart + 1] == ' ' ->
                    out.add(Span(lineStart, lineStart + 1, Token.KEYWORD))
            }
            if (!fenced) inlineMarkdown(text, lineStart, e, out)
            i = e + 1
        }
        return out.sortedBy { it.start }
    }

    private fun inlineMarkdown(text: CharSequence, from: Int, to: Int, out: MutableList<Span>) {
        var i = from
        while (i < to) {
            val c = text[i]
            if (c == '`') {
                var e = i + 1
                while (e < to && text[e] != '`') e++
                if (e < to) {
                    out.add(Span(i, e + 1, Token.STRING))
                    i = e + 1
                    continue
                }
            } else if (c == '*' && i + 1 < to && text[i + 1] == '*') {
                val close = indexOf(text, "**", i + 2)
                if (close in 0 until to) {
                    out.add(Span(i, close + 2, Token.EMPHASIS))
                    i = close + 2
                    continue
                }
            } else if (c == '[') {
                val close = indexOf(text, "](", i + 1)
                if (close in 0 until to) {
                    val end = indexOf(text, ")", close + 2)
                    if (end in 0 until to) {
                        out.add(Span(i, end + 1, Token.ATTRIBUTE))
                        i = end + 1
                        continue
                    }
                }
            }
            i++
        }
    }

    private fun atLineStart(text: CharSequence, at: Int): Boolean {
        var i = at - 1
        while (i >= 0 && (text[i] == ' ' || text[i] == '\t')) i--
        return i < 0 || text[i] == '\n'
    }

    private fun startsWith(text: CharSequence, prefix: String, at: Int): Boolean {
        if (at + prefix.length > text.length) return false
        for (k in prefix.indices) if (text[at + k] != prefix[k]) return false
        return true
    }

    private fun indexOf(text: CharSequence, needle: String, from: Int): Int {
        val last = text.length - needle.length
        var i = from
        while (i <= last) {
            if (text[i] == needle[0] && startsWith(text, needle, i)) return i
            i++
        }
        return -1
    }

    private fun nextNonSpaceIs(text: CharSequence, from: Int, char: Char): Boolean {
        var i = from
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        return i < text.length && text[i] == char
    }
}
