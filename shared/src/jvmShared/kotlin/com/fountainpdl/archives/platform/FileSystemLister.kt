package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.SpaceInfo
import java.io.File
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Directory listing for conventional filesystem paths (Android and desktop). */
object FileSystemLister {
    suspend fun list(path: String): ListResult = withContext(Dispatchers.IO) {
        try {
            val items = mutableListOf<FileItem>()
            var unreadable = 0
            Files.newDirectoryStream(File(path).toPath()).use { stream ->
                for (child in stream) {
                    ensureActive()
                    val item = describe(child)
                    if (item == null) unreadable++ else items.add(item)
                }
            }
            ListResult.Success(items, unreadable)
        } catch (_: AccessDeniedException) {
            ListResult.PermissionDenied
        } catch (_: SecurityException) {
            ListResult.PermissionDenied
        } catch (_: NoSuchFileException) {
            ListResult.NotFound
        } catch (_: NotDirectoryException) {
            ListResult.Failed("This is not a folder")
        } catch (error: DirectoryIteratorException) {
            ListResult.Failed(error.cause?.message ?: "Reading the folder failed part-way")
        } catch (error: IOException) {
            ListResult.Failed(error.message ?: "The folder could not be read")
        }
    }

    private fun describe(path: Path): FileItem? {
        val name = path.fileName?.toString() ?: return null
        // Follow links so a link to a folder can be opened; fall back for broken links.
        val attributes = readAttributes(path) ?: readAttributes(path, LinkOption.NOFOLLOW_LINKS) ?: return null
        val hidden = name.startsWith(".") || runCatching { Files.isHidden(path) }.getOrDefault(false)
        return FileItem(
            name = name,
            ref = FileRef.Path(path.toString()),
            isDirectory = attributes.isDirectory,
            sizeBytes = if (attributes.isRegularFile) attributes.size() else null,
            modifiedMillis = attributes.lastModifiedTime().toMillis().takeIf { it > 0 },
            isHidden = hidden,
            isLink = Files.isSymbolicLink(path),
        )
    }

    private fun readAttributes(path: Path, vararg options: LinkOption): BasicFileAttributes? = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, *options)
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    /** Null when the volume does not report a size, such as an empty optical drive. */
    fun spaceOf(directory: File): SpaceInfo? {
        val total = directory.totalSpace
        return if (total > 0) SpaceInfo(total, directory.usableSpace) else null
    }
}
