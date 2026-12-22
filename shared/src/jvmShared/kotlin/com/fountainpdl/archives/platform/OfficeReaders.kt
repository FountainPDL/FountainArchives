package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.viewer.DocFormat
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Plain-text reading of spreadsheets and slide decks (Microsoft and OpenDocument). */
internal object OfficeReaders {
    private const val MAX_ROWS = 20_000
    private const val MAX_COLUMNS = 200
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
    private const val DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"

    fun read(bytes: ByteArray, format: DocFormat): String = when (format) {
        DocFormat.XLSX -> xlsx(bytes)
        DocFormat.ODS -> ods(bytes)
        DocFormat.PPTX -> pptx(bytes)
        DocFormat.ODP -> odp(bytes)
        else -> throw IllegalArgumentException("Unsupported format")
    }

    private fun parse(xml: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
    }

    /** Every XML part of the package, loaded once. */
    private fun parts(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
            while (true) {
                val e = input.nextEntry ?: break
                val lower = e.name.lowercase()
                if (lower.endsWith(".xml") || lower.endsWith(".rels")) {
                    val data = JvmDocuments.readLimited(input)
                    total += data.size
                    if (total > 160L * 1024 * 1024) throw IllegalArgumentException("This file is too large to open here.")
                    out[e.name] = data
                }
            }
        }
        return out
    }

    private fun children(n: Node, local: String): List<Element> {
        val out = ArrayList<Element>()
        var c = n.firstChild
        while (c != null) {
            if (c is Element && c.localName == local) out.add(c)
            c = c.nextSibling
        }
        return out
    }

    private fun descendants(n: Element, local: String): List<Element> {
        val all = n.getElementsByTagNameNS("*", local)
        return (0 until all.length).map { all.item(it) as Element }
    }

    private fun columnIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') n = n * 26 + (ch - 'A' + 1) else break
        }
        return (n - 1).coerceAtLeast(0)
    }

    private fun xlsx(bytes: ByteArray): String {
        val files = parts(bytes)
        val workbook = files["xl/workbook.xml"] ?: throw IllegalArgumentException("This is not a valid spreadsheet: xl/workbook.xml is missing.")
        val rels = files["xl/_rels/workbook.xml.rels"]?.let(::parse)
        val targets = HashMap<String, String>()
        if (rels != null) for (r in descendants(rels.documentElement, "Relationship")) {
            targets[r.getAttribute("Id")] = r.getAttribute("Target")
        }
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { xml ->
            for (si in children(parse(xml).documentElement, "si")) {
                shared.add(descendants(si, "t").joinToString("") { it.textContent })
            }
        }
        val out = StringBuilder()
        val sheets = descendants(parse(workbook).documentElement, "sheet")
        for ((index, sheet) in sheets.withIndex()) {
            val name = sheet.getAttribute("name")
            val target = targets[sheet.getAttributeNS(REL, "id")] ?: "worksheets/sheet${index + 1}.xml"
            val path = if (target.startsWith("/")) target.substring(1) else "xl/" + target
            val xml = files[path] ?: continue
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("== ").append(name).append(" ==\n")
            var rowCount = 0
            for (row in descendants(parse(xml).documentElement, "row")) {
                if (++rowCount > MAX_ROWS) {
                    out.append("(more rows are not shown)\n")
                    break
                }
                val cells = ArrayList<String>()
                for (c in children(row, "c")) {
                    val at = columnIndex(c.getAttribute("r")).coerceAtMost(MAX_COLUMNS)
                    while (cells.size < at) cells.add("")
                    val v = children(c, "v").firstOrNull()?.textContent.orEmpty()
                    val value = when (c.getAttribute("t")) {
                        "s" -> v.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                        "inlineStr" -> descendants(c, "t").joinToString("") { it.textContent }
                        "b" -> if (v == "1") "TRUE" else "FALSE"
                        else -> v
                    }
                    cells.add(value.replace('\t', ' ').replace('\n', ' '))
                }
                out.append(cells.joinToString("\t").trimEnd('\t')).append('\n')
            }
        }
        if (out.isEmpty()) throw IllegalArgumentException("No sheets were found in this spreadsheet.")
        return out.toString().trimEnd()
    }

    private fun odfText(n: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            var c = node.firstChild
            while (c != null) {
                when {
                    c.nodeType == Node.TEXT_NODE -> sb.append(c.nodeValue)
                    c is Element && c.namespaceURI == TEXT && c.localName == "s" ->
                        repeat(c.getAttributeNS(TEXT, "c").toIntOrNull()?.coerceIn(1, 1000) ?: 1) { sb.append(' ') }
                    c is Element && c.namespaceURI == TEXT && c.localName == "tab" -> sb.append('\t')
                    c is Element && c.namespaceURI == TEXT && c.localName == "line-break" -> sb.append(' ')
                    c is Element -> walk(c)
                }
                c = c.nextSibling
            }
        }
        walk(n)
        return sb.toString()
    }

    private fun ods(bytes: ByteArray): String {
        val content = parts(bytes)["content.xml"] ?: throw IllegalArgumentException("This is not a valid spreadsheet: content.xml is missing.")
        val out = StringBuilder()
        val tables = parse(content).getElementsByTagNameNS(TABLE, "table")
        for (t in 0 until tables.length) {
            val table = tables.item(t) as Element
            if (table.parentNode?.localName == "table") continue
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("== ").append(table.getAttributeNS(TABLE, "name")).append(" ==\n")
            var rowCount = 0
            for (row in descendants(table, "table-row")) {
                val rowRepeat = (row.getAttributeNS(TABLE, "number-rows-repeated").toIntOrNull() ?: 1).coerceIn(1, 50)
                val cells = ArrayList<String>()
                for (cell in row.childNodes.let { list -> (0 until list.length).map { list.item(it) }.filterIsInstance<Element>() }) {
                    if (cell.localName != "table-cell" && cell.localName != "covered-table-cell") continue
                    val times = (cell.getAttributeNS(TABLE, "number-columns-repeated").toIntOrNull() ?: 1).coerceIn(1, 20)
                    val text = descendants(cell, "p").joinToString(" ") { odfText(it) }.replace('\t', ' ')
                    repeat(times) { if (cells.size < MAX_COLUMNS) cells.add(text) }
                }
                val line = cells.joinToString("\t").trimEnd('\t')
                if (line.isEmpty() && rowRepeat > 1) continue
                repeat(if (line.isEmpty()) 1 else rowRepeat) {
                    if (rowCount++ < MAX_ROWS) out.append(line).append('\n')
                }
            }
        }
        if (out.isEmpty()) throw IllegalArgumentException("No sheets were found in this spreadsheet.")
        return out.toString().trimEnd()
    }

    private fun pptx(bytes: ByteArray): String {
        val files = parts(bytes)
        val slides = files.keys.filter { Regex("""ppt/slides/slide\d+\.xml""").matches(it) }
            .sortedBy { Regex("""\d+""").find(it.substringAfterLast('/'))!!.value.toInt() }
        if (slides.isEmpty()) throw IllegalArgumentException("No slides were found in this presentation.")
        val out = StringBuilder()
        for ((index, path) in slides.withIndex()) {
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("— Slide ").append(index + 1).append(" —\n")
            for (p in descendants(parse(files.getValue(path)).documentElement, "p")) {
                val text = descendants(p, "t").joinToString("") { it.textContent }
                if (text.isNotBlank()) out.append(text).append('\n')
            }
        }
        return out.toString().trimEnd()
    }

    private fun odp(bytes: ByteArray): String {
        val content = parts(bytes)["content.xml"] ?: throw IllegalArgumentException("This is not a valid presentation: content.xml is missing.")
        val pages = parse(content).getElementsByTagNameNS(DRAW, "page")
        if (pages.length == 0) throw IllegalArgumentException("No slides were found in this presentation.")
        val out = StringBuilder()
        for (i in 0 until pages.length) {
            if (out.isNotEmpty()) out.append("\n\n")
            out.append("— Slide ").append(i + 1).append(" —\n")
            val page = pages.item(i) as Element
            for (p in descendants(page, "p") + descendants(page, "h")) {
                val text = odfText(p)
                if (text.isNotBlank()) out.append(text).append('\n')
            }
        }
        return out.toString().trimEnd()
    }
}
