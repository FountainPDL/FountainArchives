package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.storage.ArchivePathSafety
import com.fountainpdl.archives.core.storage.EntryPathResult
import com.fountainpdl.archives.core.storage.RejectionReason
import kotlin.test.Test
import kotlin.test.assertEquals

class ArchivePathSafetyTest {
    private fun assertSafe(input: String, expected: String) {
        val result = ArchivePathSafety.check(input)
        assertEquals(expected, (result as? EntryPathResult.Safe)?.relativePath, "input: $input -> $result")
    }

    private fun assertRejected(input: String, reason: RejectionReason) {
        assertEquals(EntryPathResult.Rejected(reason), ArchivePathSafety.check(input), "input: $input")
    }

    @Test
    fun acceptsOrdinaryRelativeNames() {
        assertSafe("a.txt", "a.txt")
        assertSafe("dir/sub/a.txt", "dir/sub/a.txt")
        assertSafe("dir/", "dir")
        assertSafe("./dir//a.txt", "dir/a.txt")
        assertSafe("dir\\a.txt", "dir/a.txt")
        assertSafe("..notes/.hidden/file..txt", "..notes/.hidden/file..txt")
    }

    @Test
    fun rejectsTraversal() {
        listOf("../a", "a/../../b", "a/..", "..\\a", "a\\..\\..\\b").forEach {
            assertRejected(it, RejectionReason.PARENT_TRAVERSAL)
        }
    }

    @Test
    fun rejectsAbsolutePaths() {
        assertRejected("/etc/passwd", RejectionReason.ABSOLUTE_PATH)
        assertRejected("\\\\server\\share\\a", RejectionReason.ABSOLUTE_PATH)
    }

    @Test
    fun rejectsDriveLettersAndStreams() {
        assertRejected("C:\\Windows\\a", RejectionReason.DRIVE_OR_STREAM_SEPARATOR)
        assertRejected("a.txt:stream", RejectionReason.DRIVE_OR_STREAM_SEPARATOR)
    }

    @Test
    fun rejectsDisguisedDotSegments() {
        assertRejected("a/.. /b", RejectionReason.AMBIGUOUS_SEGMENT)
        assertRejected(".../b", RejectionReason.AMBIGUOUS_SEGMENT)
    }

    @Test
    fun rejectsControlCharactersAndEmptyNames() {
        assertRejected("a\u0000.txt", RejectionReason.CONTROL_CHARACTER)
        assertRejected("a\nb", RejectionReason.CONTROL_CHARACTER)
        assertRejected("", RejectionReason.EMPTY)
        assertRejected("./", RejectionReason.EMPTY)
    }
}
