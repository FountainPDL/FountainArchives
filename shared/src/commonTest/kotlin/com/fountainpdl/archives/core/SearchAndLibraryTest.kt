package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.SavedEntry
import com.fountainpdl.archives.core.storage.AgeFilter
import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.SearchQuery
import com.fountainpdl.archives.core.storage.SizeFilter
import com.fountainpdl.archives.core.storage.TypeFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchAndLibraryTest {
    private val day = 86_400_000L
    private val file = FileItem("Holiday.JPG", FileRef.Path("/a"), false, 2L shl 20, 10 * day, false)

    @Test
    fun matchesNameTypeSizeAndAge() {
        val now = 12 * day
        assertTrue(SearchQuery("holi", TypeFilter.IMAGES, SizeFilter.OVER_1_MB, AgeFilter.WEEK).matches(file, now))
        assertFalse(SearchQuery("beach").matches(file, now))
        assertFalse(SearchQuery(type = TypeFilter.VIDEOS).matches(file, now))
        assertFalse(SearchQuery(size = SizeFilter.OVER_10_MB).matches(file, now))
        assertFalse(SearchQuery(age = AgeFilter.DAY).matches(file, now))
    }

    @Test
    fun unknownSizeOrDateNeverPassesThatFilter() {
        val unknown = file.copy(sizeBytes = null, modifiedMillis = null)
        assertTrue(SearchQuery("holiday").matches(unknown, 0))
        assertFalse(SearchQuery(size = SizeFilter.OVER_1_MB).matches(unknown, 0))
        assertFalse(SearchQuery(age = AgeFilter.YEAR).matches(unknown, 0))
    }

    @Test
    fun blankQueryWithoutFiltersIsEmpty() {
        assertTrue(SearchQuery("   ").isEmpty)
        assertFalse(SearchQuery(type = TypeFilter.AUDIO).isEmpty)
    }

    @Test
    fun libraryRoundTripsAwkwardNames() {
        val awkward = "50% off\tnew\nline\u0001|,.txt"
        val entry = SavedEntry(
            awkward,
            FileRef.Document("content://p/tree/a%3Ab", "a:b/$awkward"),
            false,
            "tree:x",
            listOf(Crumb("Root", FileRef.Path("/r")), Crumb(awkward, FileRef.Document("t", "d"))),
            "text/plain",
        )
        val library = Library(listOf(entry), listOf(entry.copy(mimeType = null, parentTrail = emptyList())), listOf(awkward))
        val encoded = library.encode()
        assertFalse(encoded.values.any { text -> text.any { it.code < 0x20 && it != '\t' && it != '\n' } })
        assertEquals(library, Library.decode(encoded))
    }

    @Test
    fun damagedLibraryLinesAreSkipped() {
        val decoded = Library.decode(mapOf("favorites" to "garbage\na\tb\t0\tc\tX\t/\t\n%zz", "searches" to "ok\n%4"))
        assertEquals(Library(searches = listOf("ok")), decoded)
    }

    @Test
    fun searchHistoryIsRecentFirstUniqueAndBounded() {
        var library = Library()
        (1..20).forEach { library = library.addSearch("q$it") }
        library = library.addSearch(" Q15 ").addSearch("  ")
        assertEquals("Q15", library.searches.first())
        assertEquals(12, library.searches.size)
        assertEquals(1, library.searches.count { it.equals("q15", ignoreCase = true) })
    }
}
