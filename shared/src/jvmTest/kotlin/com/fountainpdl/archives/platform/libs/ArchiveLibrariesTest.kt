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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream

/** The real readers, against archives built in the test. RAR cannot be created here and is not covered. */
class ArchiveLibrariesTest {
    private val root: File = Files.createTempDirectory("fountain-archives").toFile()
    private val work = File(root, "work").also { it.mkdirs() }
    private val dest = File(root, "dest").also { it.mkdirs() }
    private val service = JvmArchiveService(File(root, "cache"))
    private val gateway = DesktopStorageGateway(root)
    private val engine = ExtractEngine(gateway, PathFileBackend(), service)

    @AfterTest
    fun cleanUp() = root.deleteRecursively().let { }

    private fun item(f: File) = FileItem(f.name, FileRef.Path(f.path), false, f.length(), f.lastModified(), false)
    private fun spec(f: File, password: String? = null, limits: ExtractionLimits = ExtractionLimits()) =
        ExtractionSpec(item(f), password?.let { Secret(it) }, limits = limits)
    private fun extract(f: File, password: String? = null, into: File = dest, spec: ExtractionSpec = spec(f, password)): OperationOutcome =
        runBlocking {
            engine.extract(OperationRequest(OperationKind.EXTRACT, listOf(item(f)), FileRef.Path(into.path), extraction = spec), { error("no conflict") }, {})
        }
    private fun test(f: File): OperationOutcome =
        runBlocking { engine.test(OperationRequest(OperationKind.TEST, listOf(item(f)), extraction = spec(f)), {}) }
    private fun open(f: File, password: String? = null) =
        runBlocking { service.open(FileRef.Path(f.path), f.name, password?.let { Secret(it) }) }
    private fun text(path: String) = File(dest, path).readText()

    private fun makeZip(name: String, vararg entries: Pair<String, String>): File {
        val file = File(work, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((path, content) in entries) {
                zip.putNextEntry(ZipEntry(path))
                if (!path.endsWith("/")) zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun zipListsAndExtracts() {
        val zip = makeZip("a.zip", "docs/" to "", "docs/readme.txt" to "hello", "top.txt" to "top", "docs/deep/x.txt" to "x")
        val opened = assertIs<ArchiveOpen.Opened>(open(zip))
        assertEquals(setOf("docs", "docs/readme.txt", "top.txt", "docs/deep/x.txt"), opened.handle.entries.map { it.path }.toSet())
        opened.handle.close()
        val out = extract(zip)
        assertTrue(out.clean, out.problems.toString())
        assertEquals("hello", text("docs/readme.txt")); assertEquals("x", text("docs/deep/x.txt")); assertEquals("top", text("top.txt"))
    }

    @Test
    fun zipSlipEntriesAreNotExtracted() {
        val zip = makeZip("evil.zip", "../evil.txt" to "bad", "ok/fine.txt" to "fine", "a/../../evil2.txt" to "bad")
        val out = extract(zip)
        assertEquals("fine", text("ok/fine.txt"))
        assertFalse(File(root, "evil.txt").exists()); assertFalse(File(root, "evil2.txt").exists()); assertFalse(File(dest, "evil.txt").exists())
        assertTrue(out.skipped >= 2)
    }

    @Test
    fun encryptedZipNeedsTheRightPassword() {
        val plain = File(work, "secret.txt").also { it.writeText("top secret") }
        val zip = File(work, "enc.zip")
        val params = ZipParameters().apply {
            isEncryptFiles = true; encryptionMethod = EncryptionMethod.AES; aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        }
        ZipFile(zip, "correct horse".toCharArray()).use { it.addFile(plain, params) }
        assertIs<ArchiveOpen.NeedsPassword>(open(zip))
        assertIs<ArchiveOpen.WrongPassword>(open(zip, "nope"))
        val out = extract(zip, "correct horse")
        assertTrue(out.clean, out.problems.toString())
        assertEquals("top secret", text("secret.txt"))
    }

    @Test
    fun damagedZipDataIsDetected() {
        val zip = File(work, "stored.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            val data = "A".repeat(2000).toByteArray()
            val entry = ZipEntry("data.txt").apply {
                method = ZipEntry.STORED; size = data.size.toLong(); compressedSize = data.size.toLong()
                crc = java.util.zip.CRC32().also { it.update(data) }.value
            }
            z.putNextEntry(entry); z.write(data); z.closeEntry()
        }
        val bytes = zip.readBytes()
        bytes[100] = (bytes[100] + 1).toByte() // inside the stored data
        zip.writeBytes(bytes)
        val result = test(zip)
        assertEquals(1, result.problems.size, result.problems.toString())
    }

    @Test
    fun sevenZReads() {
        val file = File(work, "a.7z")
        SevenZOutputFile(file).use { out ->
            for ((name, content) in listOf("one.txt" to "1", "dir/two.txt" to "22")) {
                out.putArchiveEntry(SevenZArchiveEntry().apply { this.name = name; size = content.length.toLong() })
                out.write(content.toByteArray()); out.closeArchiveEntry()
            }
        }
        val out = extract(file)
        assertTrue(out.clean, out.problems.toString())
        assertEquals("1", text("one.txt")); assertEquals("22", text("dir/two.txt"))
    }

    @Test
    fun tarGzSkipsLinksAndExtractsFiles() {
        val file = File(work, "a.tar.gz")
        TarArchiveOutputStream(GzipCompressorOutputStream(file.outputStream())).use { tar ->
            val data = "tar data".toByteArray()
            tar.putArchiveEntry(TarArchiveEntry("dir/f.txt").apply { size = data.size.toLong() })
            tar.write(data); tar.closeArchiveEntry()
            tar.putArchiveEntry(TarArchiveEntry("link", TarArchiveEntry.LF_SYMLINK).apply { linkName = "/etc/passwd" })
            tar.closeArchiveEntry()
        }
        val out = extract(file)
        assertEquals("tar data", text("dir/f.txt")); assertFalse(File(dest, "link").exists()); assertEquals(1, out.skipped)
    }

    @Test
    fun gzipSingleFile() {
        val file = File(work, "notes.txt.gz")
        GzipCompressorOutputStream(file.outputStream()).use { it.write("gz content".toByteArray()) }
        val out = extract(file)
        assertTrue(out.clean, out.problems.toString()); assertEquals("gz content", text("notes.txt"))
    }

    @Test
    fun aMislabelledArchiveOpensByItsContents() {
        val zip = makeZip("real.zip", "a.txt" to "A")
        val wrong = File(work, "actually-zip.7z").also { zip.copyTo(it) }
        assertIs<ArchiveOpen.Opened>(open(wrong))
    }

    @Test
    fun garbageIsReportedNotCrashed() {
        val bad = File(work, "junk.zip").also { it.writeBytes(ByteArray(300) { 7 }) }
        val r = open(bad)
        assertTrue(r is ArchiveOpen.Corrupt || r is ArchiveOpen.Failed || r is ArchiveOpen.Unsupported, r.toString())
    }

    @Test
    fun extractToCacheGivesAPrivateCopyAndCanBeCleared() {
        val zip = makeZip("c.zip", "inner/note.txt" to "cached")
        val result = runBlocking { service.extractToCache(FileRef.Path(zip.path), zip.name, null, "inner/note.txt", 1_000_000) }
        val ready = assertIs<CacheResult.Ready>(result)
        assertEquals("cached", File((ready.item.ref as FileRef.Path).path).readText())
        service.clearCache()
        assertFalse(File((ready.item.ref as FileRef.Path).path).exists())
    }
}
