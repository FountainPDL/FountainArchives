package com.fountainpdl.archives.platform.libs

import com.fountainpdl.archives.core.archive.Secret
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import java.io.File
import java.nio.file.Files
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod

/** Edits zip files in place with zip4j, which writes a new file and swaps it in. */
internal object ZipEditor {
    private fun <T> withZip(ref: FileRef, password: Secret?, block: (ZipFile, Boolean) -> T): T {
        val path = (ref as? FileRef.Path)?.path ?: throw IllegalStateException("Archives in this location cannot be changed here")
        val chars = password?.copy()
        try {
            val zip = if (chars != null) ZipFile(File(path), chars) else ZipFile(File(path))
            return block(zip, chars != null)
        } finally {
            chars?.fill('\u0000')
        }
    }

    private fun header(zip: ZipFile, path: String) =
        zip.getFileHeader(path) ?: zip.getFileHeader("$path/") ?: throw IllegalStateException("\"$path\" is not in the archive")

    fun delete(ref: FileRef, password: Secret?, paths: Set<String>): String? = run {
        withZip(ref, password) { zip, _ ->
            // Remove folders' contents too; zip4j deletes everything below a folder entry.
            for (path in paths.sortedBy { it.length }) {
                val h = zip.getFileHeader(path) ?: zip.getFileHeader("$path/")
                if (h != null) zip.removeFile(h) else {
                    // A folder that exists only through its files has no entry of its own.
                    zip.fileHeaders.filter { it.fileName.startsWith("$path/") }.map { it.fileName }.takeIf { it.isNotEmpty() }?.let(zip::removeFiles)
                }
            }
        }
        null
    }

    fun rename(ref: FileRef, password: Secret?, path: String, newName: String): String? {
        NameRules.problem(newName)?.let { return it }
        withZip(ref, password) { zip, _ ->
            val parent = path.substringBeforeLast('/', "")
            val target = if (parent.isEmpty()) newName else "$parent/$newName"
            if (zip.getFileHeader(target) != null || zip.getFileHeader("$target/") != null) {
                throw IllegalStateException("\"$newName\" already exists in this folder")
            }
            val h = header(zip, path)
            if (h.isDirectory) {
                zip.renameFile(h.fileName, "$target/")
            } else {
                zip.renameFile(h.fileName, target)
            }
        }
        return null
    }

    fun add(ref: FileRef, password: Secret?, folder: String, items: List<FileItem>): String? {
        withZip(ref, password) { zip, encrypted ->
            for (item in items) {
                val local = (item.ref as? FileRef.Path)?.path ?: throw IllegalStateException("Files in this location cannot be added here")
                val file = File(local)
                if (Files.isSymbolicLink(file.toPath())) continue
                val name = if (folder.isEmpty()) item.name else "$folder/${item.name}"
                if (zip.getFileHeader(name) != null || zip.getFileHeader("$name/") != null) {
                    throw IllegalStateException("\"${item.name}\" is already in the archive")
                }
                val params = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    isIncludeRootFolder = true
                    if (encrypted) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                if (item.isDirectory) {
                    params.rootFolderNameInZip = folder
                    zip.addFolder(file, params)
                } else {
                    params.fileNameInZip = name
                    zip.addFile(file, params)
                }
            }
        }
        return null
    }
}
