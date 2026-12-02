package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderStats
import com.fountainpdl.archives.core.storage.ScanProgress
import com.fountainpdl.archives.core.storage.ScanRoot
import com.fountainpdl.archives.core.storage.TreeWalker
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Walks a real temporary directory tree. */
class TreeWalkerTest {
    private val root: File = Files.createTempDirectory("fountain-walk").toFile()
    private val gateway = DesktopStorageGateway(root)
    private val scanRoot = ScanRoot("home", listOf(Crumb("Home", FileRef.Path(root.path))))

    @AfterTest
    fun cleanUp() {
        // deleteRecursively removes a link itself rather than following it here.
        File(root, "a/loop").delete()
        root.deleteRecursively()
    }

    private fun write(path: String, text: String) =
        File(root, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun find(includeHidden: Boolean = false, walker: TreeWalker = TreeWalker(gateway)): ScanProgress {
        var last = ScanProgress()
        runBlocking { walker.find(listOf(scanRoot), includeHidden, { !it.isDirectory }) { last = it } }
        return last
    }

    @Test
    fun skipsHiddenFoldersUnlessAsked() {
        write("a/b/one.txt", "1")
        write(".secret/two.txt", "22")
        assertEquals(listOf("one.txt"), find().hits.map { it.item.name })
        assertEquals(setOf("one.txt", "two.txt"), find(includeHidden = true).hits.map { it.item.name }.toSet())
        assertEquals(listOf("Home", "a", "b"), find().hits.single().parentTrail.map { it.name })
    }

    @Test
    fun doesNotFollowLinkLoops() {
        write("a/one.txt", "12345")
        val supported = runCatching {
            Files.createSymbolicLink(File(root, "a/loop").toPath(), root.toPath())
        }.isSuccess
        if (!supported) return
        val result = find()
        assertEquals(1, result.hits.size)
        assertFalse(result.truncated)

        var stats = FolderStats()
        runBlocking { TreeWalker(gateway).measure(scanRoot) { stats = it } }
        assertEquals(5L, stats.bytes)
    }

    @Test
    fun stopsAtItsLimits() {
        write("x/y/z/1.txt", "")
        write("2.txt", "")
        write("3.txt", "")
        assertTrue(find(walker = TreeWalker(gateway, maxHits = 2)).truncated)
        assertTrue(find(walker = TreeWalker(gateway, maxFolders = 1)).truncated)
        assertTrue(find(walker = TreeWalker(gateway, maxDepth = 2)).truncated)
        assertFalse(find().truncated)
    }
}
