package com.fountainpdl.archives.viewer

import com.fountainpdl.archives.core.viewer.TextSearch
import com.fountainpdl.archives.core.viewer.ViewerKind
import com.fountainpdl.archives.core.viewer.ViewerRouting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextSearchTest {
    @Test
    fun findsNonOverlappingMatches() {
        assertEquals(listOf(0, 2), TextSearch.findAll("aaaa", "aa", true))
        assertEquals(listOf(0, 4), TextSearch.findAll("Cat cAt", "cat", false))
        assertEquals(listOf(0), TextSearch.findAll("Cat cAt", "Cat", true))
        assertEquals(emptyList(), TextSearch.findAll("abc", "", true))
    }

    @Test
    fun nextWrapsAround() {
        val text = "one two one two"
        assertEquals(8, TextSearch.next(text, "one", true, 1))
        assertEquals(0, TextSearch.next(text, "one", true, 9))
        assertEquals(0, TextSearch.next(text, "one", true, 8, forward = false))
        assertEquals(8, TextSearch.next(text, "one", true, 0, forward = false))
        assertNull(TextSearch.next(text, "zzz", true, 0))
    }

    @Test
    fun replaces() {
        assertEquals("x-b-x" to 2, TextSearch.replaceAll("a-b-a", "a", "x", true))
        assertEquals("abc" to 0, TextSearch.replaceAll("abc", "z", "x", true))
        assertEquals("a-X-a", TextSearch.replaceAt("a-b-a", 2, 1, "X"))
    }

    @Test
    fun routesPdfAndMediaToEmbeddedOnlyWhenSupported() {
        assertEquals(ViewerKind.EMBEDDED, ViewerRouting.kindFor("a.PDF", true, canEmbed = true))
        assertEquals(ViewerKind.EXTERNAL, ViewerRouting.kindFor("a.pdf", true, canEmbed = false))
        assertEquals(ViewerKind.EMBEDDED, ViewerRouting.kindFor("song.mp3", true, canEmbed = true))
        assertEquals(ViewerKind.EXTERNAL, ViewerRouting.kindFor("a.docx", true, canEmbed = true))
    }
}
