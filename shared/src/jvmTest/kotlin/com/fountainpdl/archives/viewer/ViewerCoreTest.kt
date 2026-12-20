package com.fountainpdl.archives.viewer

import com.fountainpdl.archives.core.viewer.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerCoreTest {
    private fun lang(name: String, text: String? = null) = LanguageDetector.detect(name, text).name
    private fun tokens(text: String, language: String) =
        Highlighter.spans(text, Languages.all.first { it.name == language }).map { it.token to text.substring(it.start, it.end) }

    @Test fun extensionsDecideTheLanguage() {
        assertEquals("Kotlin", lang("Main.kt"))
        assertEquals("Python", lang("tool.PY"))
        assertEquals("C++", lang("a.cpp"))
        assertEquals("TypeScript", lang("app.tsx"))
        assertEquals("Shell", lang("run.sh"))
        assertEquals("JSON", lang("data.json"))
    }

    @Test fun wellKnownFileNamesWin() {
        assertEquals("Dockerfile", lang("Dockerfile"))
        assertEquals("Makefile", lang("Makefile"))
        assertEquals("Shell", lang(".bashrc"))
        assertEquals("Ruby", lang("Gemfile"))
    }

    @Test fun shebangNamesTheLanguageWhenThereIsNoExtension() {
        assertEquals("Python", lang("script", "#!/usr/bin/env python3\nprint(1)"))
        assertEquals("Shell", lang("run", "#!/bin/bash\necho hi"))
        assertEquals("JavaScript", lang("tool", "#!/usr/bin/env node\nconsole.log(1)"))
        assertEquals("Perl", lang("x", "#!/usr/bin/perl -w\nuse strict;"))
    }

    @Test fun contentIsUsedWhenNothingElseTellsUs() {
        assertEquals("JSON", lang("data", "{\"a\": 1}"))
        assertEquals("XML", lang("data", "<?xml version=\"1.0\"?><a/>"))
        assertEquals("HTML", lang("page", "<!DOCTYPE html><html></html>"))
        assertEquals("Python", lang("snippet", "import os\ndef main():\n    self.x = 1\n"))
        assertEquals("Kotlin", lang("snippet", "package a\nfun main() {\n  val x = 1\n}\n"))
        assertEquals("Diff / patch", lang("change", "diff --git a/x b/x\n"))
    }

    @Test fun unknownTextIsPlain() {
        assertEquals("Plain text", lang("notes", "just some words here"))
        assertEquals("Plain text", lang("notes", null))
        assertEquals("Plain text", lang("notes.unknownext", "hello"))
    }

    @Test fun ordinaryBracketedTextIsNotCalledJson() {
        assertEquals("Plain text", lang("list", "[todo] buy milk"))
    }

    @Test fun commentsStringsKeywordsAndNumbersAreFound() {
        val found = tokens("val x = \"hi\" // note\nfun f() = 42", "Kotlin")
        assertTrue(Token.KEYWORD to "val" in found)
        assertTrue(Token.STRING to "\"hi\"" in found)
        assertTrue(Token.COMMENT to "// note" in found)
        assertTrue(Token.KEYWORD to "fun" in found)
        assertTrue(Token.NUMBER to "42" in found)
    }

    @Test fun keywordsInsideStringsAndCommentsAreNotKeywords() {
        val found = tokens("\"val x\" /* fun */", "Kotlin")
        assertFalse(found.any { it.first == Token.KEYWORD })
    }

    @Test fun unfinishedStringsAndCommentsEndAtTheTextEnd() {
        assertEquals(listOf(Token.COMMENT to "/* never closed"), tokens("/* never closed", "Kotlin"))
        assertEquals(listOf(Token.STRING to "\"open"), tokens("\"open", "Kotlin"))
    }

    @Test fun stringsStopAtLineBreaksAndHonourEscapes() {
        val found = tokens("\"a\\\"b\"\nx", "Kotlin")
        assertEquals(Token.STRING to "\"a\\\"b\"", found.first())
    }

    @Test fun pythonTripleQuotesAndHashComments() {
        val found = tokens("\"\"\"doc\nmore\"\"\"\nx = 1  # c", "Python")
        assertTrue(found.any { it.first == Token.STRING && it.second.startsWith("\"\"\"doc") })
        assertTrue(found.any { it.first == Token.COMMENT && it.second == "# c" })
    }

    @Test fun jsonKeysAreSeparatedFromValues() {
        val found = tokens("{\"name\": \"x\", \"n\": 3, \"ok\": true}", "JSON")
        assertTrue(Token.KEY to "\"name\"" in found)
        assertTrue(Token.STRING to "\"x\"" in found)
        assertTrue(Token.NUMBER to "3" in found)
        assertTrue(Token.KEYWORD to "true" in found)
    }

    @Test fun sqlKeywordsIgnoreCase() {
        val found = tokens("select * From t -- c", "SQL")
        assertTrue(Token.KEYWORD to "select" in found)
        assertTrue(Token.KEYWORD to "From" in found)
        assertTrue(Token.COMMENT to "-- c" in found)
    }

    @Test fun markupTagsAttributesAndComments() {
        val found = tokens("<a href=\"x\">hi</a><!-- c -->", "HTML")
        assertTrue(Token.TAG to "<a" in found)
        assertTrue(Token.ATTRIBUTE to "href" in found)
        assertTrue(Token.STRING to "\"x\"" in found)
        assertTrue(Token.COMMENT to "<!-- c -->" in found)
    }

    @Test fun markdownHeadingsCodeAndFences() {
        val found = tokens("# Title\ntext `code` **bold**\n```\nx\n```\n", "Markdown")
        assertTrue(found.any { it.first == Token.HEADING && it.second == "# Title" })
        assertTrue(found.any { it.first == Token.STRING && it.second == "`code`" })
        assertTrue(found.any { it.first == Token.EMPHASIS && it.second == "**bold**" })
        assertTrue(found.any { it.first == Token.STRING && it.second == "x" })
    }

    @Test fun hugeInputFinishesAndSpansStayInRange() {
        val text = "val a = \"x\" // c\n".repeat(60_000)
        val spans = Highlighter.spans(text, Languages.all.first { it.name == "Kotlin" })
        assertTrue(spans.isNotEmpty())
        assertTrue(spans.all { it.start >= 0 && it.end <= text.length && it.start < it.end })
    }

    @Test fun textDetection() {
        assertTrue(TextCodec.looksLikeText("héllo wörld".encodeToByteArray()))
        assertTrue(TextCodec.looksLikeText(ByteArray(0)))
        assertFalse(TextCodec.looksLikeText(byteArrayOf(0x50, 0x4B, 0x00, 0x03)))
        assertFalse(TextCodec.looksLikeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x41, 0x42)))
    }

    @Test fun aSampleCutInsideACharacterStillCountsAsText() {
        val bytes = "ab€".encodeToByteArray() // 3-byte character at the end
        assertTrue(TextCodec.looksLikeText(bytes, bytes.size - 1))
    }

    @Test fun decodeKeepsBomAndLineEndings() {
        val original = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "a\r\nb\r\n".encodeToByteArray()
        val decoded = assertNotNull(TextCodec.decode(original))
        assertEquals("a\nb\n", decoded.text)
        assertTrue(decoded.hasBom)
        assertEquals(LineEnding.CRLF, decoded.lineEnding)
        assertTrue(original.contentEquals(TextCodec.encode(decoded.text, decoded.hasBom, decoded.lineEnding)))
    }

    @Test fun lfAndCrFilesRoundTrip() {
        for (sample in listOf("a\nb\n", "a\rb\r", "no newline")) {
            val decoded = assertNotNull(TextCodec.decode(sample.encodeToByteArray()))
            assertEquals(sample, TextCodec.encode(decoded.text, decoded.hasBom, decoded.lineEnding).decodeToString())
        }
    }

    @Test fun invalidUtf8AndNulBytesAreNotText() {
        assertNull(TextCodec.decode(byteArrayOf(0xC3.toByte(), 0x28)))
        assertNull(TextCodec.decode("a\u0000b".encodeToByteArray()))
    }

    @Test fun hexRowsAreFormatted() {
        val data = "Hello, World!\n\u0001".encodeToByteArray()
        assertEquals(1, HexFormat.rowCount(data.size))
        assertEquals(2, HexFormat.rowCount(17))
        assertEquals(0, HexFormat.rowCount(0))
        assertEquals("00000000", HexFormat.offset(0))
        assertEquals("00000010", HexFormat.offset(1))
        assertEquals("48 65 6C 6C 6F 2C 20 57  6F 72 6C 64 21 0A 01   ".trimEnd(), HexFormat.hex(data, 0).trimEnd())
        assertEquals("Hello, World!..", HexFormat.ascii(data, 0))
    }

    @Test fun routingSendsUnsupportedFormatsToOtherApps() {
        assertEquals(ViewerKind.EXTERNAL, ViewerRouting.kindFor("a.pdf", true))
        assertEquals(ViewerKind.EXTERNAL, ViewerRouting.kindFor("a.mp4", true))
        assertEquals(ViewerKind.IMAGE, ViewerRouting.kindFor("a.JPG", true))
        assertEquals(ViewerKind.EXTERNAL, ViewerRouting.kindFor("a.jpg", false))
        assertEquals(ViewerKind.TEXT_OR_HEX, ViewerRouting.kindFor("a.svg", true))
        assertEquals(ViewerKind.TEXT_OR_HEX, ViewerRouting.kindFor("notes.txt", true))
        assertEquals(ViewerKind.TEXT_OR_HEX, ViewerRouting.kindFor("lib.so", true))
        assertEquals(ViewerKind.TEXT_OR_HEX, ViewerRouting.kindFor("README", true))
    }
}
