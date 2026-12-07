package com.fountainpdl.archives.platform.libs

import com.fountainpdl.archives.core.archive.*
import com.fountainpdl.archives.core.operations.*
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.platform.DesktopStorageGateway
import com.fountainpdl.archives.platform.JvmArchiveService
import com.fountainpdl.archives.platform.PathFileBackend
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Builds archives with the engine, then reads them back with the real readers and extracts them. */
class ArchiveCreationTest {
    private val root: File = Files.createTempDirectory("fountain-create").toFile()
    private val src = File(root, "src").also { it.mkdirs() }
    private val out = File(root, "out").also { it.mkdirs() }
    private val back = File(root, "back")
    private val service = JvmArchiveService(File(root, "cache"))
    private val gateway = DesktopStorageGateway(root)
    private val backend = PathFileBackend()
    private val creator = CreateEngine(gateway, backend, service)
    private val extractor = ExtractEngine(gateway, backend, service)

    init {
        File(src, "a.txt").writeText("alpha")
        File(src, "dir/deep").mkdirs()
        File(src, "dir/b.txt").writeText("bravo")
        File(src, "dir/deep/c.txt").writeText("charlie ".repeat(5000))
        File(src, "empty").mkdirs()
    }

    @AfterTest
    fun cleanUp() = root.deleteRecursively().let { }

    private fun item(f: File) = FileItem(f.name, FileRef.Path(f.path), f.isDirectory, if (f.isDirectory) null else f.length(), f.lastModified(), false, isLink = Files.isSymbolicLink(f.toPath()))

    private fun build(
        format: ArchiveFormat, name: String, items: List<File> = listOf(File(src, "a.txt"), File(src, "dir"), File(src, "empty")),
        password: String? = null, level: CompressionLevel = CompressionLevel.NORMAL,
        resolver: ConflictResolver = ConflictResolver { error("no conflict expected") },
    ): OperationOutcome = runBlocking {
        creator.create(
            OperationRequest(OperationKind.COMPRESS, items.map(::item), FileRef.Path(out.path), compression = CompressionSpec(format, name, level, password?.let { Secret(it) })),
            resolver, {},
        )
    }

    private fun unpack(archive: File, password: String? = null): OperationOutcome {
        back.deleteRecursively(); back.mkdirs()
        return runBlocking {
            extractor.extract(
                OperationRequest(
                    OperationKind.EXTRACT, listOf(item(archive)), FileRef.Path(back.path),
                    extraction = ExtractionSpec(item(archive), password?.let { Secret(it) }),
                ),
                { error("no conflict") }, {},
            )
        }
    }

    private fun assertTreeRestored() {
        assertEquals("alpha", File(back, "a.txt").readText())
        assertEquals("bravo", File(back, "dir/b.txt").readText())
        assertEquals("charlie ".repeat(5000), File(back, "dir/deep/c.txt").readText())
        assertTrue(File(back, "empty").isDirectory)
    }

    private fun roundTrip(format: ArchiveFormat, name: String, level: CompressionLevel = CompressionLevel.NORMAL) {
        val result = build(format, name, level = level)
        assertTrue(result.clean, result.problems.toString())
        val archive = File(out, name)
        assertTrue(archive.isFile && archive.length() > 0)
        val unpacked = unpack(archive)
        assertTrue(unpacked.clean, unpacked.problems.toString())
        assertTreeRestored()
    }

    @Test fun zip() = roundTrip(ArchiveFormat.ZIP, "t.zip")
    @Test fun zipStored() = roundTrip(ArchiveFormat.ZIP, "s.zip", CompressionLevel.STORE)
    @Test fun zipMaximum() = roundTrip(ArchiveFormat.ZIP, "m.zip", CompressionLevel.MAXIMUM)
    @Test fun sevenZ() = roundTrip(ArchiveFormat.SEVEN_Z, "t.7z")
    @Test fun sevenZStored() = roundTrip(ArchiveFormat.SEVEN_Z, "s.7z", CompressionLevel.STORE)
    @Test fun tar() = roundTrip(ArchiveFormat.TAR, "t.tar")
    @Test fun tarGz() = roundTrip(ArchiveFormat.TAR_GZ, "t.tar.gz")
    @Test fun tarBz2() = roundTrip(ArchiveFormat.TAR_BZ2, "t.tar.bz2")
    @Test fun tarXz() = roundTrip(ArchiveFormat.TAR_XZ, "t.tar.xz")

    @Test
    fun compressedArchiveIsSmallerThanStored() {
        build(ArchiveFormat.ZIP, "small.zip", level = CompressionLevel.MAXIMUM)
        build(ArchiveFormat.ZIP, "big.zip", level = CompressionLevel.STORE)
        assertTrue(File(out, "small.zip").length() < File(out, "big.zip").length())
    }

    @Test
    fun encryptedZipNeedsThePassword() {
        val result = build(ArchiveFormat.ZIP, "locked.zip", password = "s3cret")
        assertTrue(result.clean, result.problems.toString())
        val archive = File(out, "locked.zip")
        assertIs<ArchiveOpen.NeedsPassword>(runBlocking { service.open(FileRef.Path(archive.path), archive.name, null) })
        assertIs<ArchiveOpen.WrongPassword>(runBlocking { service.open(FileRef.Path(archive.path), archive.name, Secret("nope")) })
        val unpacked = unpack(archive, "s3cret")
        assertTrue(unpacked.clean, unpacked.problems.toString())
        assertTreeRestored()
        assertFalse(archive.readBytes().decodeToString().contains("alpha"))
    }

    @Test
    fun encryptedSevenZNeedsThePassword() {
        val result = build(ArchiveFormat.SEVEN_Z, "locked.7z", password = "s3cret")
        assertTrue(result.clean, result.problems.toString())
        val archive = File(out, "locked.7z")
        assertIs<ArchiveOpen.NeedsPassword>(runBlocking { service.open(FileRef.Path(archive.path), archive.name, null) })
        val unpacked = unpack(archive, "s3cret")
        assertTrue(unpacked.clean, unpacked.problems.toString())
        assertTreeRestored()
    }

    @Test
    fun singleFileFormats() {
        for ((format, name) in listOf(ArchiveFormat.GZIP to "a.txt.gz", ArchiveFormat.BZIP2 to "a.txt.bz2", ArchiveFormat.XZ to "a.txt.xz")) {
            val result = build(format, name, items = listOf(File(src, "a.txt")))
            assertTrue(result.clean, result.problems.toString())
            val unpacked = unpack(File(out, name))
            assertTrue(unpacked.clean, unpacked.problems.toString())
            assertEquals("alpha", File(back, "a.txt").readText())
        }
    }

    @Test
    fun singleFileFormatsRefuseFoldersAndSeveralFiles() {
        assertFalse(build(ArchiveFormat.GZIP, "x.gz").clean)
        assertFalse(File(out, "x.gz").exists())
    }

    @Test
    fun linksAreLeftOutWithAReason() {
        val link = File(src, "link.txt")
        runCatching { Files.createSymbolicLink(link.toPath(), File(src, "a.txt").toPath()) }
        if (!Files.isSymbolicLink(link.toPath())) return
        val result = build(ArchiveFormat.ZIP, "l.zip", items = listOf(File(src, "a.txt"), link))
        assertTrue(result.problems.any { it.name == "link.txt" }, result.problems.toString())
        val opened = assertIs<ArchiveOpen.Opened>(runBlocking { service.open(FileRef.Path(File(out, "l.zip").path), "l.zip", null) })
        assertEquals(listOf("a.txt"), opened.handle.entries.map { it.path })
        opened.handle.close()
    }

    @Test
    fun existingArchiveAsksAndKeepBothNeverOverwrites() {
        assertTrue(build(ArchiveFormat.ZIP, "dup.zip").clean)
        val first = File(out, "dup.zip").readBytes()
        val again = build(ArchiveFormat.ZIP, "dup.zip", resolver = { ConflictDecision(ConflictChoice.KEEP_BOTH) })
        assertTrue(again.clean, again.problems.toString())
        assertTrue(File(out, "dup (1).zip").isFile)
        assertTrue(first.contentEquals(File(out, "dup.zip").readBytes()))
    }

    @Test
    fun replacingSwapsInTheNewArchiveAndLeavesNoTemporaryFile() {
        File(out, "r.zip").writeText("old")
        val result = build(ArchiveFormat.ZIP, "r.zip", resolver = { ConflictDecision(ConflictChoice.REPLACE) })
        assertTrue(result.clean, result.problems.toString())
        assertIs<ArchiveOpen.Opened>(runBlocking { service.open(FileRef.Path(File(out, "r.zip").path), "r.zip", null) }).handle.close()
        assertEquals(listOf("r.zip"), out.list()!!.toList())
    }

    @Test
    fun skipAndCancelLeaveTheOldArchiveAlone() {
        File(out, "k.zip").writeText("old")
        val skipped = build(ArchiveFormat.ZIP, "k.zip", resolver = { ConflictDecision(ConflictChoice.SKIP) })
        assertEquals(1, skipped.skipped)
        val cancelled = build(ArchiveFormat.ZIP, "k.zip", resolver = { ConflictDecision(ConflictChoice.CANCEL) })
        assertTrue(cancelled.cancelled)
        assertEquals("old", File(out, "k.zip").readText())
    }

    @Test
    fun anArchiveCreatedBesideItsSourceIsNotPackedIntoItself() {
        File(out, "inner.txt").writeText("x")
        val result = runBlocking {
            creator.create(
                OperationRequest(OperationKind.COMPRESS, listOf(item(out)), FileRef.Path(out.path), compression = CompressionSpec(ArchiveFormat.ZIP, "out.zip")),
                { error("none") }, {},
            )
        }
        assertTrue(result.clean, result.problems.toString())
        val opened = assertIs<ArchiveOpen.Opened>(runBlocking { service.open(FileRef.Path(File(out, "out.zip").path), "out.zip", null) })
        assertEquals(setOf("out", "out/inner.txt"), opened.handle.entries.map { it.path }.toSet())
        opened.handle.close()
    }

    @Test
    fun passwordsAreRefusedForFormatsThatCannotUseThem() {
        val result = build(ArchiveFormat.TAR_GZ, "p.tar.gz", password = "x")
        assertFalse(result.clean)
        assertFalse(File(out, "p.tar.gz").exists())
    }
}
