package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.model.formatByteSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModelTest {
    @Test
    fun classifiesByExtensionIgnoringCase() {
        assertEquals(FileCategory.IMAGE, FileCategory.fromFileName("Photo.JPG"))
        assertEquals(FileCategory.ARCHIVE, FileCategory.fromFileName("backup.tar.gz"))
        assertEquals(FileCategory.APP_PACKAGE, FileCategory.fromFileName("app.apk"))
    }

    @Test
    fun treatsMissingExtensionAsOther() {
        listOf("README", ".zip", "trailing.", "", "a.unknown").forEach {
            assertEquals(FileCategory.OTHER, FileCategory.fromFileName(it), it)
        }
    }

    @Test
    fun formatsByteSizes() {
        assertEquals("0 B", formatByteSize(0))
        assertEquals("1023 B", formatByteSize(1023))
        assertEquals("1.0 KB", formatByteSize(1024))
        assertEquals("1.5 KB", formatByteSize(1536))
        assertEquals("1.0 MB", formatByteSize(1024L * 1024 - 1))
        assertEquals("8.0 EB", formatByteSize(Long.MAX_VALUE))
    }

    @Test
    fun rejectsNegativeSizes() {
        assertFailsWith<IllegalArgumentException> { formatByteSize(-1) }
    }
}
