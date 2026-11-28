package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.operations.keepBothName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConflictNamingTest {
    private fun name(input: String, vararg taken: String, directory: Boolean = false) =
        keepBothName(input, directory, { it in taken })

    @Test
    fun keepsFreeName() = assertEquals("a.txt", name("a.txt"))

    @Test
    fun numbersBeforeExtension() {
        assertEquals("a (1).txt", name("a.txt", "a.txt"))
        assertEquals("a (2).txt", name("a.txt", "a.txt", "a (1).txt"))
    }

    @Test
    fun keepsCompoundArchiveExtensionTogether() =
        assertEquals("backup (1).tar.gz", name("backup.tar.gz", "backup.tar.gz"))

    @Test
    fun treatsHiddenFileAsHavingNoExtension() = assertEquals(".env (1)", name(".env", ".env"))

    @Test
    fun doesNotSplitDirectoryNames() =
        assertEquals("v1.2 (1)", name("v1.2", "v1.2", directory = true))

    @Test
    fun givesUpAfterMaxAttempts() =
        assertNull(keepBothName("a", false, { true }, maxAttempts = 5))
}
