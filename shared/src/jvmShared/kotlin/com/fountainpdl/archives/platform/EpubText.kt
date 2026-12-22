package com.fountainpdl.archives.platform

import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.util.zip.ZipInputStream

/** Plain-text reading of an EPUB: the chapters in reading order, with tags removed. */
internal object EpubText {
    private const val MAX_TEXT = 8 * 1024 * 1024

    fun read(bytes: ByteArray): String {
        val files = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
            while (true) {
                val e = input.nextEntry ?: break
                val lower = e.name.lowercase()
                if (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm") ||
                    lower.endsWith(".xml") || lower.endsWith(".opf")
                ) {
                    val data = JvmDocuments.readLimited(input)
                    total += data.size
                    if (total > 128L * 1024 * 1024) throw IllegalArgumentException("This book is too large to open here.")
                    files[e.name] = data
                }
            }
        }
        val container = files["META-INF/container.xml"]?.decodeToString()
            ?: throw IllegalArgumentException("This is not a valid book: META-INF/container.xml is missing.")
        val opfPath = Regex("""full-path\s*=\s*["']([^"']+)["']""").find(container)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("This book has no package file.")
        val opf = files[opfPath]?.decodeToString() ?: throw IllegalArgumentException("This book's package file is missing.")
        val base = opfPath.substringBeforeLast('/', "")

        val manifest = HashMap<String, String>()
        for (match in Regex("""<(?:\w+:)?item\b[^>]*>""").findAll(opf)) {
            val tag = match.value
            val id = attribute(tag, "id") ?: continue
            val href = attribute(tag, "href") ?: continue
            manifest[id] = href
        }
        val spine = Regex("""<(?:\w+:)?itemref\b[^>]*>""").findAll(opf).mapNotNull { attribute(it.value, "idref") }.toList()
        val out = StringBuilder()
        var chapter = 0
        for (id in spine) {
            val href = manifest[id] ?: continue
            val path = resolve(base, URLDecoder.decode(href.substringBefore('#'), "UTF-8"))
            val html = files[path]?.decodeToString() ?: continue
            val text = htmlToText(html)
            if (text.isBlank()) continue
            chapter++
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("— ").append(chapter).append(" —\n\n").append(text)
            if (out.length > MAX_TEXT) {
                out.append("\n\n(The rest of this book is not shown.)")
                break
            }
        }
        if (out.isEmpty()) throw IllegalArgumentException("No readable chapters were found in this book.")
        return out.toString()
    }

    private fun attribute(tag: String, name: String): String? =
        Regex("""\b$name\s*=\s*["']([^"']*)["']""").find(tag)?.groupValues?.get(1)

    private fun resolve(base: String, relative: String): String {
        val parts = ArrayList<String>()
        if (base.isNotEmpty()) parts.addAll(base.split('/'))
        for (piece in relative.split('/')) {
            when (piece) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(piece)
            }
        }
        return parts.joinToString("/")
    }

    fun htmlToText(html: String): String {
        var s = html
        s = Regex("""(?is)<(script|style|head)\b.*?</\1>""").replace(s, " ")
        s = Regex("""(?i)<br\s*/?>|</(p|div|h[1-6]|li|tr|blockquote|section)>""").replace(s, "\n")
        s = Regex("""<[^>]*>""").replace(s, "")
        s = decodeEntities(s)
        val lines = s.split('\n').map { it.replace(Regex("""\s+"""), " ").trim() }
        val out = StringBuilder()
        var blank = 0
        for (line in lines) {
            if (line.isEmpty()) {
                blank++
                continue
            }
            if (out.isNotEmpty()) out.append(if (blank > 0) "\n\n" else "\n")
            blank = 0
            out.append(line)
        }
        return out.toString()
    }

    private fun decodeEntities(s: String): String {
        if ('&' !in s) return s
        val named = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "mdash" to "—", "ndash" to "–", "hellip" to "…", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“")
        return Regex("""&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);""").replace(s) { m ->
            val body = m.groupValues[1]
            when {
                body.startsWith("#x") -> body.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
                body.startsWith("#") -> body.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
                else -> named[body] ?: m.value
            }
        }
    }
}
