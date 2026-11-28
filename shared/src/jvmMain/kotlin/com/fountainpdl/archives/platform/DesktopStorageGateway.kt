package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderShortcut
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopStorageGateway(
    private val home: File = File(System.getProperty("user.home")),
) : StorageGateway {

    override suspend fun snapshot(): StorageSnapshot = withContext(Dispatchers.IO) {
        val homeRef = FileRef.Path(home.absolutePath)
        val homeLocation = StorageLocation(
            id = "home",
            name = "Home",
            kind = LocationKind.HOME,
            root = homeRef,
            space = FileSystemLister.spaceOf(home),
            description = home.absolutePath,
        )
        val roots = File.listRoots().orEmpty().map { root ->
            StorageLocation(
                id = "root:${root.absolutePath}",
                name = if (root.absolutePath == "/") "File system" else root.absolutePath,
                kind = LocationKind.FILE_SYSTEM,
                root = FileRef.Path(root.absolutePath),
                space = FileSystemLister.spaceOf(root),
            )
        }
        val shortcuts = listOf("Desktop", "Documents", "Downloads", "Pictures", "Music", "Videos", "Movies")
            .map { File(home, it) }
            .filter { it.isDirectory }
            .map { folder ->
                FolderShortcut(
                    name = folder.name,
                    locationId = "home",
                    trail = listOf(Crumb("Home", homeRef), Crumb(folder.name, FileRef.Path(folder.absolutePath))),
                )
            }
        StorageSnapshot(listOf(homeLocation) + roots, shortcuts)
    }

    override suspend fun list(folder: FileRef): ListResult = when (folder) {
        is FileRef.Path -> FileSystemLister.list(folder.path)
        is FileRef.Document -> ListResult.Failed("Document locations exist only on Android")
    }
}
