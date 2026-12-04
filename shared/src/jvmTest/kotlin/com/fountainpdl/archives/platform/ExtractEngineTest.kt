package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.archive.*
import com.fountainpdl.archives.core.operations.*
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The extraction rules, tested with an in-memory archive on real folders. */
class ExtractEngineTest {
    private val root: File = Files.createTempDirectory("fountain-extract").toFile()
    private val outside = File(root, "outside").also { it.mkdirs() }
    private val dest = File(root, "dest").also { it.mkdirs() }

    private class Fake(
        val files: Map<String, ByteArray>,
        val extra: List<ArchiveEntry> = emptyList(),
        val declared: Map<String, Long?> = emptyMap(),
        val failing: Set<String> = emptySet(),
    ) : ArchiveService {
        override fun supports(format: ArchiveFormat) = true
        override suspend fun open(ref: FileRef, name: String, password: Secret?): ArchiveOpen {
            val entries = files.map { (p, b) ->
                ArchiveEntry(p.trimEnd('/'), p.endsWith("/"), if (declared.containsKey(p)) declared[p] else b.size.toLong())
            } + extra
            return ArchiveOpen.Opened(object : ArchiveHandle {
                override val format = ArchiveFormat.ZIP
                override val entries = entries
                override val hasEncryptedEntries = false
                override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
                    for (entry in entries) {
                        if (entry.isDirectory || entry.isLink) continue
                        if (wanted != null && entry.path !in wanted) continue
                        val sink = visitor.begin(entry) ?: continue
                        val bytes = files[entry.path] ?: files[entry.path + "/"] ?: ByteArray(0)
                        if (entry.path in failing) {
                            sink.write(bytes, 0, bytes.size / 2)
                            visitor.end(entry, "CRC mismatch")
                        } else {
                            sink.write(bytes, 0, bytes.size)
                            visitor.end(entry, null)
                        }
                    }
                }
                override fun close() = Unit
            })
        }
        override suspend fun extractToCache(ref: FileRef, name: String, password: Secret?, entryPath: String, maxBytes: Long) =
            CacheResult.Refused("unused")
        override fun clearCache() = Unit
    }

    @AfterTest
    fun cleanUp() = root.deleteRecursively().let { }

    private val gateway = DesktopStorageGateway(root)
    private val backend = PathFileBackend()
    private val archiveItem = FileItem("pack.zip", FileRef.Path(File(root, "pack.zip").path), false, 1000, 0, false)
    private fun engine(fake: Fake) = ExtractEngine(gateway, backend, fake)
    private fun request(spec: ExtractionSpec = ExtractionSpec(archiveItem), to: File = dest, kind: OperationKind = OperationKind.EXTRACT) =
        OperationRequest(kind, listOf(archiveItem), if (kind == OperationKind.TEST) null else FileRef.Path(to.path), extraction = spec)
    private fun extract(fake: Fake, req: OperationRequest = request(), resolver: ConflictResolver = ConflictResolver { error("no conflict expected") }) =
        runBlocking { engine(fake).extract(req, resolver) {} }
    private fun bytes(s: String) = s.toByteArray()
    private fun text(f: File) = f.readText()

    @Test
    fun extractsFilesAndFolders() {
        val out = extract(Fake(mapOf("a.txt" to bytes("A"), "dir/b.txt" to bytes("BB"), "dir/deep/c.txt" to bytes("CCC"), "empty/" to ByteArray(0))))
        assertTrue(out.clean, out.problems.toString())
        assertEquals("A", text(File(dest, "a.txt"))); assertEquals("CCC", text(File(dest, "dir/deep/c.txt")))
        assertTrue(File(dest, "empty").isDirectory)
        assertEquals(3, out.completed)
    }

    @Test
    fun pathTraversalIsRefusedAndNothingEscapes() {
        val fake = Fake(mapOf(
            "../evil.txt" to bytes("x"), "a/../../evil2.txt" to bytes("x"), "/abs.txt" to bytes("x"),
            "C:\\win.txt" to bytes("x"), "..\\evil3.txt" to bytes("x"), "ok.txt" to bytes("ok"),
        ))
        val out = extract(fake)
        assertEquals("ok", text(File(dest, "ok.txt")))
        assertEquals(5, out.skipped)
        assertFalse(File(root, "evil.txt").exists()); assertFalse(File(root, "evil2.txt").exists()); assertFalse(File(root, "evil3.txt").exists())
        assertEquals(listOf("ok.txt"), dest.list()!!.toList())
        assertEquals(listOf("outside"), root.list()!!.filter { it == "outside" })
    }

    @Test
    fun linksAreNeverExtracted() {
        val link = ArchiveEntry("link", false, 0, isLink = true)
        val out = extract(Fake(mapOf("a.txt" to bytes("A")), extra = listOf(link)))
        assertFalse(File(dest, "link").exists()); assertEquals(1, out.skipped)
    }

    @Test
    fun intoFolderMakesAUniqueFolder() {
        File(dest, "pack").mkdirs(); File(dest, "pack/old.txt").writeText("old")
        val out = extract(Fake(mapOf("a.txt" to bytes("A"))), request(ExtractionSpec(archiveItem, intoFolder = "pack")))
        assertTrue(out.clean)
        assertEquals("A", text(File(dest, "pack (1)/a.txt"))); assertEquals("old", text(File(dest, "pack/old.txt")))
    }

    @Test
    fun conflictsAskAndReplaceSafely() {
        File(dest, "a.txt").writeText("old")
        val fake = Fake(mapOf("a.txt" to bytes("new")))
        val skip = extract(fake, resolver = ConflictResolver { ConflictDecision(ConflictChoice.SKIP) })
        assertEquals("old", text(File(dest, "a.txt"))); assertEquals(1, skip.skipped)
        extract(fake, resolver = ConflictResolver { ConflictDecision(ConflictChoice.KEEP_BOTH) })
        assertEquals("old", text(File(dest, "a.txt"))); assertEquals("new", text(File(dest, "a (1).txt")))
        File(dest, "a (1).txt").delete()
        val replaced = extract(fake, resolver = ConflictResolver { ConflictDecision(ConflictChoice.REPLACE) })
        assertTrue(replaced.clean, replaced.problems.toString())
        assertEquals("new", text(File(dest, "a.txt"))); assertEquals(listOf("a.txt"), dest.list()!!.toList())
    }

    @Test
    fun cancelAtConflictLeavesEverythingAlone() {
        File(dest, "a.txt").writeText("old")
        val out = extract(Fake(mapOf("a.txt" to bytes("new"), "b.txt" to bytes("B"))), resolver = ConflictResolver { ConflictDecision(ConflictChoice.CANCEL) })
        assertTrue(out.cancelled); assertEquals("old", text(File(dest, "a.txt"))); assertFalse(File(dest, "b.txt").exists())
    }

    @Test
    fun entryLargerThanDeclaredStopsExtraction() {
        val out = extract(Fake(mapOf("big.bin" to ByteArray(5000)), declared = mapOf("big.bin" to 10L)))
        assertEquals(1, out.problems.size); assertFalse(File(dest, "big.bin").exists()) // partial file removed
    }

    @Test
    fun highExpansionIsRefusedUnlessAllowed() {
        val limits = ExtractionLimits(maxRatio = 2, ratioFloorBytes = 100)
        val fake = Fake(mapOf("z.bin" to ByteArray(5000)))
        val refused = extract(fake, request(ExtractionSpec(archiveItem, limits = limits)))
        assertEquals(1, refused.problems.size); assertFalse(File(dest, "z.bin").exists())
        val allowed = extract(fake, request(ExtractionSpec(archiveItem, limits = limits, allowHighRatio = true)))
        assertTrue(allowed.clean); assertTrue(File(dest, "z.bin").exists())
    }

    @Test
    fun totalSizeLimitStops() {
        val limits = ExtractionLimits(maxTotalBytes = 100)
        val out = extract(Fake(mapOf("a" to ByteArray(500))), request(ExtractionSpec(archiveItem, limits = limits)))
        assertTrue(out.problems.isNotEmpty()); assertFalse(File(dest, "a").exists())
    }

    @Test
    fun selectionAndBaseDirKeepOnlyChosenFiles() {
        val fake = Fake(mapOf("docs/a.txt" to bytes("A"), "docs/b.txt" to bytes("B"), "other/c.txt" to bytes("C")))
        val out = extract(fake, request(ExtractionSpec(archiveItem, selection = setOf("docs/a.txt"), baseDir = "docs")))
        assertTrue(out.clean); assertEquals(listOf("a.txt"), dest.list()!!.toList())
    }

    @Test
    fun repeatedPathsAreWrittenOnce() {
        val out = extract(Fake(mapOf("a.txt" to bytes("1")), extra = listOf(ArchiveEntry("a.txt", false, 1))))
        assertEquals("1", text(File(dest, "a.txt"))); assertEquals(listOf("a.txt"), dest.list()!!.toList())
        assertEquals(1, out.skipped)
    }

    @Test
    fun failedEntriesAreReportedAndRemoved() {
        val out = extract(Fake(mapOf("good.txt" to bytes("G"), "bad.txt" to bytes("BADBAD")), failing = setOf("bad.txt")))
        assertEquals("G", text(File(dest, "good.txt"))); assertFalse(File(dest, "bad.txt").exists())
        assertEquals("bad.txt", out.problems.single().name)
    }

    @Test
    fun integrityTestReportsDamage() {
        val fake = Fake(mapOf("good.txt" to bytes("G"), "bad.txt" to bytes("BADBAD")), failing = setOf("bad.txt"))
        val out = runBlocking { engine(fake).test(request(kind = OperationKind.TEST), {}) }
        assertEquals(1, out.completed); assertEquals("bad.txt", out.problems.single().name)
        assertEquals(0, dest.list()!!.size) // nothing written
    }

    @Test
    fun secretNeverPrintsItsText() {
        assertFalse(Secret("hunter2").toString().contains("hunter2"))
        assertFalse(ExtractionSpec(archiveItem, Secret("hunter2")).toString().contains("hunter2"))
    }

    @Test
    fun formatDetectionAndTree() {
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect("x.tar.gz")); assertEquals(ArchiveFormat.GZIP, ArchiveFormat.detect("x.gz"))
        assertEquals(ArchiveFormat.ZIP, ArchiveFormat.detect("A.ZIP")); assertEquals(null, ArchiveFormat.detect("zip"))
        assertEquals("photos", ArchiveFormat.TAR_GZ.stem("photos.tar.gz"))
        val tree = ArchiveTree(listOf(ArchiveEntry("a/b/c.txt", false, 5), ArchiveEntry("a/d.txt", false, 7), ArchiveEntry("e.txt", false, 1)))
        assertEquals(listOf("a", "e.txt"), tree.children("").map { it.name })
        assertEquals(2, tree.children("").first().fileCount); assertEquals(12L, tree.children("").first().size)
        assertEquals(listOf("c.txt"), tree.search("C.T").map { it.name })
        assertEquals(setOf("a/b/c.txt", "a/d.txt"), tree.filesUnder(setOf("a")))
        assertNotNull(ExtractionPaths.sanitize("x/y").let { it as? ExtractionPaths.Result.Safe })
    }
}
