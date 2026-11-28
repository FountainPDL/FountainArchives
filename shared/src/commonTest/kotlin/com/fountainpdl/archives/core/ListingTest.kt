package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.SortField
import com.fountainpdl.archives.core.storage.SpaceInfo
import com.fountainpdl.archives.core.storage.arrange
import com.fountainpdl.archives.core.storage.compareNatural
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListingTest {
    private fun item(name: String, folder: Boolean = false, size: Long? = null, modified: Long? = null) =
        FileItem(name, FileRef.Path("/$name"), folder, size, modified, name.startsWith("."))

    private val sample = listOf(
        item("file10.txt", size = 1, modified = 30),
        item("File2.zip", size = 300, modified = 10),
        item("zeta", folder = true, modified = 20),
        item(".secret", size = 5),
    )

    private fun names(options: ListingOptions) = arrange(sample, options).map { it.name }

    @Test
    fun naturalOrderIgnoresCaseAndComparesNumbers() {
        assertTrue(compareNatural("file2", "file10") < 0)
        assertTrue(compareNatural("File2", "file10") < 0)
        assertTrue(compareNatural("a", "ab") < 0)
        assertTrue(compareNatural("v99999999999999999999", "v100000000000000000000") < 0)
        assertEquals(0, compareNatural("same", "same"))
    }

    @Test
    fun hidesHiddenItemsAndPutsFoldersFirst() =
        assertEquals(listOf("zeta", "File2.zip", "file10.txt"), names(ListingOptions()))

    @Test
    fun showsHiddenItemsWhenAsked() =
        assertTrue(".secret" in names(ListingOptions(showHidden = true)))

    @Test
    fun foldersStayFirstWhenDescending() =
        assertEquals(listOf("zeta", "file10.txt", "File2.zip"), names(ListingOptions(ascending = false)))

    @Test
    fun canMixFoldersWithFiles() =
        assertEquals(listOf("File2.zip", "file10.txt", "zeta"), names(ListingOptions(foldersFirst = false)))

    @Test
    fun sortsBySizeTypeAndDate() {
        val mixed = ListingOptions(foldersFirst = false)
        assertEquals(listOf("zeta", "file10.txt", "File2.zip"), names(mixed.copy(sortField = SortField.SIZE)))
        assertEquals(listOf("zeta", "file10.txt", "File2.zip"), names(mixed.copy(sortField = SortField.TYPE)))
        assertEquals(listOf("File2.zip", "zeta", "file10.txt"), names(mixed.copy(sortField = SortField.MODIFIED)))
    }

    @Test
    fun spaceFractionStaysInRange() {
        assertEquals(0.75f, SpaceInfo(100, 25).usedFraction)
        assertEquals(0f, SpaceInfo(0, 0).usedFraction)
        assertEquals(0, SpaceInfo(10, 20).usedBytes)
    }
}
