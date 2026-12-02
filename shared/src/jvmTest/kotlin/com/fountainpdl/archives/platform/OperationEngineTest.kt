package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.operations.*
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class OperationEngineTest {
    private val root: File = Files.createTempDirectory("fountain-ops").toFile()
    private val gateway = DesktopStorageGateway(root)
    private val backend = PathFileBackend()
    private val engine = OperationEngine(gateway, backend)

    @AfterTest
    fun cleanUp() {
        root.walkBottomUp().forEach { if (Files.isSymbolicLink(it.toPath())) it.delete() }
        root.deleteRecursively()
    }

    private fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)
    private fun text(path: String) = File(root, path).readText()
    private fun item(path: String): FileItem {
        val f = File(root, path)
        return FileItem(
            f.name, FileRef.Path(f.path), f.isDirectory, if (f.isFile) f.length() else null, f.lastModified(), false,
            isLink = Files.isSymbolicLink(f.toPath()),
        )
    }
    private fun dest(path: String) = FileRef.Path(File(root, path).path).also { File(root, path).mkdirs() }
    private val never = ConflictResolver { error("No conflict expected") }
    private fun answer(choice: ConflictChoice, all: Boolean = false) = ConflictResolver { ConflictDecision(choice, all) }

    private fun run(request: OperationRequest, resolver: ConflictResolver = never): OperationOutcome =
        runBlocking { engine.run(request, resolver) {} }

    @Test
    fun copiesFilesAndFolders() {
        write("src/a.txt", "A"); write("src/dir/b.txt", "BB"); write("src/dir/deep/c.txt", "CCC")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt"), item("src/dir")), dest("dst")))
        assertTrue(out.clean, out.problems.toString())
        assertEquals("A", text("dst/a.txt")); assertEquals("BB", text("dst/dir/b.txt")); assertEquals("CCC", text("dst/dir/deep/c.txt"))
        assertEquals("A", text("src/a.txt")) // original untouched
        assertEquals(3, out.completed)
    }

    @Test
    fun movesAndRemovesSource() {
        write("src/dir/b.txt", "BB"); write("src/a.txt", "A")
        val out = run(OperationRequest(OperationKind.MOVE, listOf(item("src/a.txt"), item("src/dir")), dest("dst"), dest("src")))
        assertTrue(out.clean, out.problems.toString())
        assertEquals("BB", text("dst/dir/b.txt")); assertFalse(File(root, "src/a.txt").exists()); assertFalse(File(root, "src/dir").exists())
    }

    @Test
    fun skipLeavesExistingFile() {
        write("src/a.txt", "new"); write("dst/a.txt", "old")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt")), dest("dst")), answer(ConflictChoice.SKIP))
        assertEquals("old", text("dst/a.txt")); assertEquals(1, out.skipped)
    }

    @Test
    fun replaceOverwritesOnlyWhenChosen() {
        write("src/a.txt", "new"); write("dst/a.txt", "old")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt")), dest("dst")), answer(ConflictChoice.REPLACE))
        assertTrue(out.clean, out.problems.toString())
        assertEquals("new", text("dst/a.txt"))
        assertEquals(listOf("a.txt"), File(root, "dst").list()!!.toList()) // no leftover temporary file
    }

    @Test
    fun keepBothNamesCopy() {
        write("src/a.txt", "new"); write("dst/a.txt", "old")
        run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt")), dest("dst")), answer(ConflictChoice.KEEP_BOTH))
        assertEquals("old", text("dst/a.txt")); assertEquals("new", text("dst/a (1).txt"))
    }

    @Test
    fun applyToAllAsksOnce() {
        write("src/a.txt", "1"); write("src/b.txt", "2"); write("dst/a.txt", "x"); write("dst/b.txt", "y")
        var asked = 0
        run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt"), item("src/b.txt")), dest("dst"))) {
            asked++; ConflictDecision(ConflictChoice.SKIP, applyToAll = true)
        }
        assertEquals(1, asked); assertEquals("x", text("dst/a.txt"))
    }

    @Test
    fun foldersMerge() {
        write("src/dir/new.txt", "n"); write("dst/dir/old.txt", "o")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/dir")), dest("dst")))
        assertTrue(out.clean); assertEquals("n", text("dst/dir/new.txt")); assertEquals("o", text("dst/dir/old.txt"))
    }

    @Test
    fun copyOntoItselfKeepsBoth() {
        write("src/a.txt", "A")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt")), dest("src")))
        assertTrue(out.clean); assertEquals("A", text("src/a (1).txt")); assertEquals("A", text("src/a.txt"))
    }

    @Test
    fun moveOntoItselfIsNoOp() {
        write("src/a.txt", "A")
        val out = run(OperationRequest(OperationKind.MOVE, listOf(item("src/a.txt")), dest("src"), dest("src")))
        assertEquals("A", text("src/a.txt")); assertEquals(1, out.skipped)
    }

    @Test
    fun refusesFolderIntoItself() {
        write("src/dir/a.txt", "A")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/dir")), dest("src/dir/inner")))
        assertEquals(1, out.problems.size); assertFalse(File(root, "src/dir/inner/dir").exists())
    }

    @Test
    fun linksAreNotFollowedWhenCopying() {
        write("src/real/secret.txt", "S")
        Files.createSymbolicLink(File(root, "src/link").toPath(), File(root, "src/real").toPath())
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/link")), dest("dst")))
        assertFalse(File(root, "dst/link").exists()); assertEquals(1, out.skipped)
    }

    @Test
    fun deletingALinkKeepsTarget() {
        write("src/real/secret.txt", "S")
        Files.createSymbolicLink(File(root, "src/link").toPath(), File(root, "src/real").toPath())
        val out = run(OperationRequest(OperationKind.DELETE, listOf(item("src/link"))))
        assertTrue(out.clean); assertFalse(File(root, "src/link").exists()); assertEquals("S", text("src/real/secret.txt"))
    }

    @Test
    fun deletesFolderTree() {
        write("src/dir/a.txt", "A"); write("src/dir/x/b.txt", "B"); write("src/keep.txt", "K")
        val out = run(OperationRequest(OperationKind.DELETE, listOf(item("src/dir"))))
        assertTrue(out.clean); assertFalse(File(root, "src/dir").exists()); assertEquals("K", text("src/keep.txt"))
        assertEquals(4, out.completed) // two files, the sub-folder and the folder
    }

    @Test
    fun cancelChoiceStopsEverything() {
        write("src/a.txt", "1"); write("src/b.txt", "2"); write("dst/a.txt", "x")
        val out = run(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt"), item("src/b.txt")), dest("dst")), answer(ConflictChoice.CANCEL))
        assertTrue(out.cancelled); assertFalse(File(root, "dst/b.txt").exists()); assertEquals("x", text("dst/a.txt"))
    }

    @Test
    fun renameAndCreateRefuseExistingNames() {
        write("src/a.txt", "A"); write("src/b.txt", "B")
        runBlocking {
            val e = runCatching { backend.rename(item("src/a.txt"), "b.txt") }.exceptionOrNull() as FileOpException
            assertEquals(OpErrorKind.EXISTS, e.kind)
            backend.rename(item("src/a.txt"), "c.txt")
            assertEquals("A", text("src/c.txt"))
            val f = runCatching { backend.createFolder(FileRef.Path(File(root, "src").path), "../evil") }.exceptionOrNull() as FileOpException
            assertEquals(OpErrorKind.INVALID_NAME, f.kind)
            backend.createFolder(FileRef.Path(File(root, "src").path), "New")
            assertTrue(File(root, "src/New").isDirectory)
        }
    }

    @Test
    fun queueRunsJobsAndAsksAboutConflicts() = runBlocking {
        write("src/a.txt", "new"); write("dst/a.txt", "old")
        val queue = OperationQueue(CoroutineScope(Dispatchers.Default), engine)
        val id = queue.enqueue(OperationRequest(OperationKind.COPY, listOf(item("src/a.txt")), dest("dst")))
        val waiting = withTimeout(10_000) { queue.jobs.first { l -> l.any { it.id == id && it.status == JobStatus.WAITING_FOR_CHOICE } } }
        assertEquals("a.txt", waiting.first().conflict!!.existing.name)
        queue.resolve(id, ConflictDecision(ConflictChoice.REPLACE))
        val done = withTimeout(10_000) { queue.jobs.first { l -> l.any { it.id == id && !it.active } } }
        assertEquals(JobStatus.DONE, done.first().status); assertEquals("new", text("dst/a.txt"))
    }

    @Test
    fun nameRules() {
        assertTrue(NameRules.problem("") != null); assertTrue(NameRules.problem("a/b") != null)
        assertTrue(NameRules.problem("..") != null); assertTrue(NameRules.problem(" x") != null)
        assertEquals(null, NameRules.problem("Report 2026.pdf"))
        assertTrue(isSameOrInside(FileRef.Path("/a/b/c"), FileRef.Path("/a/b")))
        assertFalse(isSameOrInside(FileRef.Path("/a/bc"), FileRef.Path("/a/b")))
    }
}
