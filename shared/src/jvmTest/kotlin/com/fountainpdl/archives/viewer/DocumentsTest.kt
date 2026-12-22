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

class OfficeReadersTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, content) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(content.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readsXlsxSheets() {
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        val book = zip(
            "xl/workbook.xml" to "<workbook $ns><sheets><sheet name=\"Budget\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/sharedStrings.xml" to "<sst $ns><si><t>Item</t></si><si><t>Rent</t></si></sst>",
            "xl/worksheets/sheet1.xml" to "<worksheet $ns><sheetData>" +
                "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\"><v>42</v></c></row>" +
                "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>1</v></c><c r=\"B2\" t=\"b\"><v>1</v></c></row>" +
                "</sheetData></worksheet>",
        )
        assertEquals("== Budget ==\nItem\t\t42\nRent\tTRUE", JvmDocuments.read(book, DocFormat.XLSX))
    }

    @Test
    fun readsPptxSlidesInNumericOrder() {
        val a = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
        val deck = zip(
            "ppt/slides/slide10.xml" to "<p:sld $a xmlns:p=\"p\"><a:p><a:r><a:t>Ten</a:t></a:r></a:p></p:sld>",
            "ppt/slides/slide2.xml" to "<p:sld $a xmlns:p=\"p\"><a:p><a:r><a:t>Two</a:t></a:r></a:p></p:sld>",
        )
        assertEquals("— Slide 1 —\nTwo\n\n— Slide 2 —\nTen", JvmDocuments.read(deck, DocFormat.PPTX))
    }

    @Test
    fun readsOds() {
        val ns = "xmlns:table=\"urn:oasis:names:tc:opendocument:xmlns:table:1.0\" xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
        val sheet = zip(
            "content.xml" to "<office:document-content $ns><office:body><office:spreadsheet><table:table table:name=\"S1\">" +
                "<table:table-row><table:table-cell><text:p>a</text:p></table:table-cell><table:table-cell table:number-columns-repeated=\"2\"><text:p>b</text:p></table:table-cell></table:table-row>" +
                "</table:table></office:spreadsheet></office:body></office:document-content>",
        )
        assertEquals("== S1 ==\na\tb\tb", JvmDocuments.read(sheet, DocFormat.ODS))
    }
}
