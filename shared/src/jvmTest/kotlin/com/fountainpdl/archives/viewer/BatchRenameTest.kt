package com.fountainpdl.archives.viewer

import com.fountainpdl.archives.core.operations.BatchRename
import com.fountainpdl.archives.core.operations.CaseMode
import com.fountainpdl.archives.core.operations.RenameRules
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BatchRenameTest {
    private fun file(name: String, folder: Boolean = false) = FileItem(name, FileRef.Path("/d/$name"), folder, if (folder) null else 1, null, false)
    private fun names(items: List<String>, rules: RenameRules, siblings: Set<String> = emptySet()) =
        BatchRename.plan(items.map(::file), rules, siblings).map { it.newName }

    @Test fun templateWithNumbersAndPadding() {
        assertEquals(
            listOf("Trip 001.jpg", "Trip 002.png", "Trip 003"),
            names(listOf("a.jpg", "b.png", "c"), RenameRules(template = "Trip {n}", padding = 3)),
        )
    }

    @Test fun startAndStep() {
        assertEquals(listOf("x10", "x15"), names(listOf("a", "b"), RenameRules(template = "x{n}", start = 10, step = 5)))
    }

    @Test fun nameTokenKeepsTheOldName() {
        assertEquals(listOf("old_a.txt"), names(listOf("a.txt"), RenameRules(template = "old_{name}")))
    }

    @Test fun findAndReplaceOnlyTouchesTheNameNotTheExtension() {
        assertEquals(listOf("my_file.txt"), names(listOf("my file.txt"), RenameRules(find = " ", replace = "_")))
        assertEquals(listOf("a.txt"), names(listOf("a.txt"), RenameRules(find = "txt", replace = "md")))
    }

    @Test fun extensionCanBeIncludedInTheRules() {
        assertEquals(listOf("a.md"), names(listOf("a.txt"), RenameRules(find = "txt", replace = "md", keepExtension = false)))
    }

    @Test fun caseModes() {
        assertEquals(listOf("hello world.TXT"), names(listOf("HELLO WORLD.TXT"), RenameRules(caseMode = CaseMode.LOWER)).map { it.replace(".txt", ".TXT") })
        assertEquals(listOf("HELLO.txt"), names(listOf("hello.txt"), RenameRules(caseMode = CaseMode.UPPER)))
        assertEquals(listOf("My Holiday Photo.jpg"), names(listOf("my holiday PHOTO.jpg"), RenameRules(caseMode = CaseMode.TITLE)))
    }

    @Test fun prefixAndSuffixGoAroundTheName() {
        assertEquals(listOf("2024_a_final.txt"), names(listOf("a.txt"), RenameRules(prefix = "2024_", suffix = "_final")))
    }

    @Test fun foldersKeepTheirWholeName() {
        val plan = BatchRename.plan(listOf(file("v1.0", folder = true)), RenameRules(suffix = "_x"))
        assertEquals("v1.0_x", plan.single().newName)
    }

    @Test fun unchangedNamesAreNotProblems() {
        val plan = BatchRename.plan(listOf(file("a.txt")), RenameRules()).single()
        assertTrue(plan.ok)
        assertTrue(!plan.changes)
    }

    @Test fun badNamesAreReported() {
        val plan = BatchRename.plan(listOf(file("a.txt")), RenameRules(template = "x/y")).single()
        assertNotNull(plan.problem)
        assertNotNull(BatchRename.plan(listOf(file("a.txt")), RenameRules(template = "{n}", prefix = " ")).single().problem)
    }

    @Test fun twoItemsGettingTheSameNameAreBothReported() {
        val plans = BatchRename.plan(listOf(file("a.txt"), file("b.txt")), RenameRules(template = "same"))
        assertTrue(plans.all { it.problem != null })
    }

    @Test fun clashWithAnUntouchedFileIsReportedButNotWithARenamedOne() {
        val clash = BatchRename.plan(listOf(file("a.txt")), RenameRules(template = "b"), setOf("a.txt", "b.txt")).single()
        assertNotNull(clash.problem)
        // b.txt is itself being renamed away, so its old name is free.
        val free = BatchRename.plan(listOf(file("a.txt"), file("b.txt")), RenameRules(template = "{name}x"), setOf("a.txt", "b.txt"))
        assertTrue(free.all { it.ok })
    }

    @Test fun clashesIgnoreLetterCase() {
        val plan = BatchRename.plan(listOf(file("a.txt")), RenameRules(template = "B"), setOf("b.txt", "a.txt")).single()
        assertNotNull(plan.problem)
    }

    @Test fun swapsAreOrderedThroughATemporaryName() {
        val plans = BatchRename.plan(listOf(file("a"), file("b")), RenameRules(template = "{n}", start = 1)) // a->1, b->2 : no clash
        assertTrue(BatchRename.order(plans).viaTemporary.isEmpty())
        val shift = listOf(
            com.fountainpdl.archives.core.operations.RenamePlan(file("1"), "2", null),
            com.fountainpdl.archives.core.operations.RenamePlan(file("2"), "3", null),
        )
        val order = BatchRename.order(shift)
        assertEquals(listOf("1"), order.viaTemporary.map { it.item.name })
        assertEquals(listOf("2"), order.direct.map { it.item.name })
        val swap = listOf(
            com.fountainpdl.archives.core.operations.RenamePlan(file("a"), "b", null),
            com.fountainpdl.archives.core.operations.RenamePlan(file("b"), "a", null),
        )
        assertEquals(2, BatchRename.order(swap).viaTemporary.size)
        assertNull(BatchRename.order(swap).direct.firstOrNull())
    }
}
