package com.fountainpdl.archives.viewer

import com.fountainpdl.archives.core.viewer.DocFormat
import com.fountainpdl.archives.platform.JvmDocuments
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DocumentsTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, content) in entries) {
                val bytes = content.toByteArray()
                val e = ZipEntry(name)
                if (name == "mimetype") {
                    e.method = ZipEntry.STORED
                    e.size = bytes.size.toLong()
                    e.compressedSize = bytes.size.toLong()
                    e.crc = CRC32().also { it.update(bytes) }.value
                }
                z.putNextEntry(e)
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun names(zip: ByteArray): List<String> {
        val out = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { while (true) out.add((it.nextEntry ?: break).name) }
        return out
    }

    private val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""

    private fun docx(vararg paragraphs: String) = zip(
        "[Content_Types].xml" to "<Types/>",
        "word/document.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document $w><w:body>" +
            paragraphs.joinToString("") { "<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>$it</w:t></w:r></w:p>" } +
            "</w:body></w:document>",
        "word/media.bin" to "PICTURE",
    )

    @Test
    fun readsDocxParagraphs() {
        assertEquals("One\nTwo\nThree", JvmDocuments.read(docx("One", "Two", "Three"), DocFormat.DOCX))
    }

    @Test
    fun editsDocxAndKeepsOtherParts() {
        val original = docx("One", "Two", "Three")
        val edited = JvmDocuments.write(original, DocFormat.DOCX, "One\nTwo changed\nThree")
        assertEquals("One\nTwo changed\nThree", JvmDocuments.read(edited, DocFormat.DOCX))
        assertEquals(names(original), names(edited))
        assertEquals("PICTURE", JvmDocuments.entry(edited, "word/media.bin")?.decodeToString())
        // The bold run formatting survives in the edited paragraph.
        assertTrue(JvmDocuments.entry(edited, "word/document.xml")!!.decodeToString().contains("<w:b/>"))
    }

    @Test
    fun addsAndRemovesDocxParagraphs() {
        val original = docx("A", "B", "C")
        assertEquals("A\nNew\nB\nC", JvmDocuments.read(JvmDocuments.write(original, DocFormat.DOCX, "A\nNew\nB\nC"), DocFormat.DOCX))
        assertEquals("A\nC", JvmDocuments.read(JvmDocuments.write(original, DocFormat.DOCX, "A\nC"), DocFormat.DOCX))
        assertEquals("A\nB\nC\nD", JvmDocuments.read(JvmDocuments.write(original, DocFormat.DOCX, "A\nB\nC\nD"), DocFormat.DOCX))
        assertEquals("A\nB\nC", JvmDocuments.read(JvmDocuments.write(original, DocFormat.DOCX, "A\nB\nC"), DocFormat.DOCX))
    }

    private val t = "xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" " +
        "xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""

    private fun odt() = zip(
        "mimetype" to "application/vnd.oasis.opendocument.text",
        "content.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><office:document-content $t><office:body><office:text>" +
            "<text:h>Title</text:h><text:p>Hello <text:span>big</text:span> world</text:p><text:p>Last</text:p>" +
            "</office:text></office:body></office:document-content>",
    )

    @Test
    fun readsAndEditsOdt() {
        assertEquals("Title\nHello big world\nLast", JvmDocuments.read(odt(), DocFormat.ODT))
        val edited = JvmDocuments.write(odt(), DocFormat.ODT, "Title\nHello  there\nLast")
        assertEquals("Title\nHello  there\nLast", JvmDocuments.read(edited, DocFormat.ODT))
        assertEquals("mimetype", names(edited).first())
    }

    @Test
    fun readsEpubChaptersInOrder() {
        val book = zip(
            "META-INF/container.xml" to "<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>",
            "OEBPS/content.opf" to "<package><manifest><item id=\"a\" href=\"one.xhtml\"/><item id=\"b\" href=\"two.xhtml\"/></manifest>" +
                "<spine><itemref idref=\"b\"/><itemref idref=\"a\"/></spine></package>",
            "OEBPS/one.xhtml" to "<html><body><h1>First</h1><p>Tom &amp; Jerry</p></body></html>",
            "OEBPS/two.xhtml" to "<html><head><style>p{}</style></head><body><p>Zero</p></body></html>",
        )
        val text = JvmDocuments.read(book, DocFormat.EPUB)
        assertTrue(text.indexOf("Zero") < text.indexOf("First"))
        assertTrue(text.contains("Tom & Jerry"))
        assertTrue(!text.contains("p{}"))
    }
}
