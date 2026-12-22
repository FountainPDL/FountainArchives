package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.viewer.DocFormat
import com.fountainpdl.archives.core.viewer.Documents
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** What differs between Word and OpenDocument paragraphs. */
internal interface ParagraphModel {
    val entryName: String
    fun paragraphs(doc: Document): List<Element>
    fun text(p: Element): String
    fun setText(doc: Document, p: Element, text: String)

    /** True when removing the paragraph would lose a picture, section setting or similar. */
    fun precious(p: Element): Boolean

    /** True when the paragraph is the only one in its table cell (a cell cannot be empty of paragraphs). */
    fun onlyInCell(p: Element): Boolean
}

private fun Node.elementChildren(): List<Element> {
    val out = ArrayList<Element>()
    var c = firstChild
    while (c != null) {
        if (c is Element) out.add(c)
        c = c.nextSibling
    }
    return out
}

private fun Element.hasAncestor(ns: String, names: Set<String>): Boolean {
    var n: Node? = parentNode
    while (n != null) {
        if (n is Element && n.namespaceURI == ns && n.localName in names) return true
        n = n.parentNode
    }
    return false
}

private fun Element.anyDescendant(ns: String, names: Set<String>): Boolean {
    val all = getElementsByTagNameNS(ns, "*")
    for (i in 0 until all.length) {
        val e = all.item(i) as Element
        if (e.localName in names) return true
    }
    return false
}

internal object WordModel : ParagraphModel {
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    override val entryName = "word/document.xml"

    override fun paragraphs(doc: Document): List<Element> {
        val all = doc.getElementsByTagNameNS(W, "p")
        val out = ArrayList<Element>()
        for (i in 0 until all.length) {
            val p = all.item(i) as Element
            if (!p.hasAncestor(W, setOf("p"))) out.add(p)
        }
        return out
    }

    override fun text(p: Element): String {
        val sb = StringBuilder()
        fun walk(n: Node) {
            var c = n.firstChild
            while (c != null) {
                if (c is Element && c.namespaceURI == W) {
                    when (c.localName) {
                        "t" -> sb.append(c.textContent)
                        "tab" -> if (c.parentNode?.localName != "tabs") sb.append('\t')
                        "br", "cr" -> sb.append(' ')
                        "txbxContent", "del" -> {}
                        else -> walk(c)
                    }
                } else if (c is Element) walk(c)
                c = c.nextSibling
            }
        }
        walk(p)
        return sb.toString()
    }

    override fun setText(doc: Document, p: Element, text: String) {
        // Tabs and line breaks inside the old text are replaced by the new text.
        for (tag in listOf("tab", "br", "cr")) {
            val found = p.getElementsByTagNameNS(W, tag)
            val toRemove = (0 until found.length).map { found.item(it) as Element }
                .filter { it.parentNode?.localName != "tabs" && it.parentNode?.localName != "pPr" }
            toRemove.forEach { it.parentNode.removeChild(it) }
        }
        val ts = p.getElementsByTagNameNS(W, "t")
        val list = (0 until ts.length).map { ts.item(it) as Element }
        val first = list.firstOrNull()
        if (first == null) {
            val run = doc.createElementNS(W, "w:r")
            val t = doc.createElementNS(W, "w:t")
            t.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve")
            t.textContent = text
            run.appendChild(t)
            p.appendChild(run)
        } else {
            first.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve")
            first.textContent = text
            list.drop(1).forEach { it.textContent = "" }
        }
    }

    override fun precious(p: Element) = p.anyDescendant(W, setOf("drawing", "pict", "object", "sectPr", "fldChar", "bookmarkStart"))

    override fun onlyInCell(p: Element): Boolean {
        val parent = p.parentNode as? Element ?: return false
        return parent.namespaceURI == W && parent.localName == "tc" && parent.elementChildren().count { it.localName == "p" } == 1
    }
}

internal object OdfModel : ParagraphModel {
    private const val TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0"
    private const val DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
    private const val TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
    override val entryName = "content.xml"

    override fun paragraphs(doc: Document): List<Element> {
        val out = ArrayList<Element>()
        for (tag in listOf("p", "h")) {
            val all = doc.getElementsByTagNameNS(TEXT, tag)
            for (i in 0 until all.length) {
                val p = all.item(i) as Element
                if (!p.hasAncestor(TEXT, setOf("p", "h")) && !p.hasAncestor(OFFICE, setOf("annotation"))) out.add(p)
            }
        }
        // Document order: sort by position in the tree.
        val order = HashMap<Node, Int>()
        val everything = doc.getElementsByTagNameNS(TEXT, "*")
        for (i in 0 until everything.length) order[everything.item(i)] = i
        return out.sortedBy { order[it] ?: Int.MAX_VALUE }
    }

    override fun text(p: Element): String {
        val sb = StringBuilder()
        fun walk(n: Node) {
            var c = n.firstChild
            while (c != null) {
                when {
                    c.nodeType == Node.TEXT_NODE -> sb.append(c.nodeValue)
                    c is Element && c.namespaceURI == TEXT && c.localName == "s" ->
                        repeat(c.getAttributeNS(TEXT, "c").toIntOrNull()?.coerceIn(1, 1000) ?: 1) { sb.append(' ') }
                    c is Element && c.namespaceURI == TEXT && c.localName == "tab" -> sb.append('\t')
                    c is Element && c.namespaceURI == TEXT && c.localName == "line-break" -> sb.append(' ')
                    c is Element && (c.localName == "note" || c.localName == "annotation") -> {}
                    c is Element -> walk(c)
                }
                c = c.nextSibling
            }
        }
        walk(p)
        return sb.toString()
    }

    override fun setText(doc: Document, p: Element, text: String) {
        while (p.firstChild != null) p.removeChild(p.firstChild)
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) p.appendChild(doc.createTextNode(buffer.toString()))
            buffer.clear()
        }
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '\t' -> {
                    flush()
                    p.appendChild(doc.createElementNS(TEXT, "text:tab"))
                    i++
                }
                ch == ' ' && (i == 0 || (i + 1 < text.length && text[i + 1] == ' ')) -> {
                    var run = 0
                    while (i + run < text.length && text[i + run] == ' ') run++
                    // One plain space stays in the text; the rest become a counted space element.
                    var extra = run
                    if (i > 0) {
                        buffer.append(' ')
                        extra--
                    }
                    flush()
                    if (extra > 0) {
                        val s = doc.createElementNS(TEXT, "text:s")
                        s.setAttributeNS(TEXT, "text:c", extra.toString())
                        p.appendChild(s)
                    }
                    i += run
                }
                else -> {
                    buffer.append(ch)
                    i++
                }
            }
        }
        flush()
    }

    override fun precious(p: Element) = p.anyDescendant(DRAW, setOf("frame", "image")) || p.anyDescendant(TEXT, setOf("bookmark", "bookmark-start"))

    override fun onlyInCell(p: Element): Boolean {
        val parent = p.parentNode as? Element ?: return false
        return parent.namespaceURI == TABLE && parent.localName == "table-cell" &&
            parent.elementChildren().count { it.namespaceURI == TEXT && (it.localName == "p" || it.localName == "h") } == 1
    }
}

/** Reads DOCX, ODT and EPUB as text; writes DOCX and ODT back with only the edited paragraphs changed. */
object JvmDocuments : Documents {
    private const val MAX_ENTRY = 64 * 1024 * 1024

    private fun model(format: DocFormat): ParagraphModel = when (format) {
        DocFormat.DOCX -> WordModel
        DocFormat.ODT -> OdfModel
        else -> throw IllegalArgumentException("${format.label}s cannot be edited yet.")
    }

    override fun read(bytes: ByteArray, format: DocFormat): String {
        if (format == DocFormat.EPUB) return EpubText.read(bytes)
        if (!format.editable) return OfficeReaders.read(bytes, format)
        val m = model(format)
        val xml = entry(bytes, m.entryName) ?: throw IllegalArgumentException("This is not a valid ${format.label.lowercase()}: ${m.entryName} is missing.")
        val doc = parse(xml)
        return m.paragraphs(doc).joinToString("\n") { m.text(it) }
    }

    override fun write(original: ByteArray, format: DocFormat, text: String): ByteArray {
        val m = model(format)
        val xml = entry(original, m.entryName) ?: throw IllegalArgumentException("The original document could not be read again.")
        val doc = parse(xml)
        val paragraphs = m.paragraphs(doc)
        val old = paragraphs.map { m.text(it) }
        val lines = text.split("\n")
        applyLines(doc, m, paragraphs, old, lines)
        return replaceEntry(original, m.entryName, serialize(doc))
    }

    internal fun applyLines(doc: Document, m: ParagraphModel, paragraphs: List<Element>, old: List<String>, lines: List<String>) {
        var prefix = 0
        while (prefix < old.size && prefix < lines.size && old[prefix] == lines[prefix]) prefix++
        var suffix = 0
        while (suffix < old.size - prefix && suffix < lines.size - prefix &&
            old[old.size - 1 - suffix] == lines[lines.size - 1 - suffix]
        ) suffix++
        val oldMiddle = paragraphs.subList(prefix, paragraphs.size - suffix)
        val newMiddle = lines.subList(prefix, lines.size - suffix)
        val shared = minOf(oldMiddle.size, newMiddle.size)
        for (k in 0 until shared) {
            if (m.text(oldMiddle[k]) != newMiddle[k]) m.setText(doc, oldMiddle[k], newMiddle[k])
        }
        if (newMiddle.size > oldMiddle.size) {
            val template = oldMiddle.lastOrNull() ?: paragraphs.getOrNull(prefix - 1) ?: paragraphs.getOrNull(prefix) ?: return
            var anchor: Element = if (oldMiddle.isNotEmpty()) oldMiddle.last() else template
            for (k in shared until newMiddle.size) {
                val copy = template.cloneNode(true) as Element
                m.setText(doc, copy, newMiddle[k])
                anchor.parentNode.insertBefore(copy, anchor.nextSibling)
                anchor = copy
            }
        } else {
            for (k in shared until oldMiddle.size) {
                val p = oldMiddle[k]
                if (m.precious(p) || m.onlyInCell(p)) m.setText(doc, p, "") else p.parentNode.removeChild(p)
            }
        }
    }

    private fun parse(xml: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        // Refuse external entities; not every XML parser supports every switch, so each is optional.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
    }

    private fun serialize(doc: Document): ByteArray {
        doc.xmlStandalone = true
        val out = ByteArrayOutputStream()
        val transformer = TransformerFactory.newInstance().newTransformer()
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        transformer.setOutputProperty(OutputKeys.INDENT, "no")
        transformer.transform(DOMSource(doc), StreamResult(out))
        return out.toByteArray()
    }

    internal fun entry(zip: ByteArray, name: String): ByteArray? {
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            while (true) {
                val e = input.nextEntry ?: return null
                if (e.name == name) return readLimited(input)
            }
        }
    }

    internal fun readLimited(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_ENTRY) throw IllegalArgumentException("This document is too large to open here.")
        }
        return out.toByteArray()
    }

    /** Copies every entry in order, swapping in [data] for [name]. ODF needs `mimetype` first and stored. */
    private fun replaceEntry(zip: ByteArray, name: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { target ->
            ZipInputStream(ByteArrayInputStream(zip)).use { input ->
                while (true) {
                    val e = input.nextEntry ?: break
                    val content = if (e.name == name) data else readLimited(input)
                    val copy = ZipEntry(e.name)
                    if (e.name == "mimetype") {
                        copy.method = ZipEntry.STORED
                        copy.size = content.size.toLong()
                        copy.compressedSize = content.size.toLong()
                        copy.crc = CRC32().also { it.update(content) }.value
                    }
                    target.putNextEntry(copy)
                    target.write(content)
                    target.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }
}
