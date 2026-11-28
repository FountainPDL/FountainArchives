package com.fountainpdl.archives.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.FolderShortcut
import com.fountainpdl.archives.core.storage.FullAccess
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.LocationKind
import com.fountainpdl.archives.core.storage.StorageGateway
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.core.storage.StorageSnapshot
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Shared storage and removable volumes by path, plus folders granted through SAF. */
class AndroidStorageGateway(context: Context) : StorageGateway {
    private val context = context.applicationContext

    override suspend fun snapshot(): StorageSnapshot = withContext(Dispatchers.IO) {
        val granted = hasFullAccess()
        val volumes = volumeLocations(granted)
        val primary = volumes.firstOrNull { it.kind == LocationKind.INTERNAL }
        StorageSnapshot(
            locations = volumes + grantedFolders() + appFiles(),
            shortcuts = primary?.let(::shortcutsIn).orEmpty(),
            fullAccess = if (granted) FullAccess.GRANTED else FullAccess.NOT_GRANTED,
        )
    }

    override suspend fun list(folder: FileRef): ListResult = when (folder) {
        is FileRef.Path ->
            if (!hasFullAccess() && !isAppPrivate(folder.path)) {
                // Without access Android may return a misleading, partial listing.
                ListResult.PermissionDenied
            } else {
                FileSystemLister.list(folder.path)
            }
        is FileRef.Document -> listDocuments(folder)
    }

    private fun hasFullAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    private fun appPrivateRoots(): List<File> =
        listOf(context.filesDir) + context.getExternalFilesDirs(null).filterNotNull()

    private fun isAppPrivate(path: String): Boolean {
        val target = File(path).canonicalPath
        return appPrivateRoots().any {
            val root = it.canonicalPath
            target == root || target.startsWith(root + File.separator)
        }
    }

    /**
     * Each mounted volume holds an app folder under "<volume>/Android/data/...", which
     * reveals the volume root without needing any permission.
     */
    private fun volumeLocations(granted: Boolean): List<StorageLocation> {
        val storageManager = context.getSystemService(StorageManager::class.java)
        return context.getExternalFilesDirs(null).filterNotNull().mapNotNull { appDirectory ->
            val rootPath = appDirectory.absolutePath.substringBefore("/Android/", missingDelimiterValue = "")
            if (rootPath.isEmpty()) return@mapNotNull null
            val removable = Environment.isExternalStorageRemovable(appDirectory)
            val label = storageManager?.getStorageVolume(appDirectory)?.getDescription(context)
            StorageLocation(
                id = "volume:$rootPath",
                name = if (removable) label ?: "Removable storage" else "Internal storage",
                kind = if (removable) LocationKind.REMOVABLE else LocationKind.INTERNAL,
                root = if (granted) FileRef.Path(rootPath) else null,
                space = FileSystemLister.spaceOf(appDirectory),
            )
        }
    }

    private fun shortcutsIn(primary: StorageLocation): List<FolderShortcut> {
        val root = primary.root as? FileRef.Path ?: return emptyList()
        return listOf(
            "Downloads" to Environment.DIRECTORY_DOWNLOADS,
            "Documents" to Environment.DIRECTORY_DOCUMENTS,
            "Camera" to Environment.DIRECTORY_DCIM,
            "Pictures" to Environment.DIRECTORY_PICTURES,
            "Movies" to Environment.DIRECTORY_MOVIES,
            "Music" to Environment.DIRECTORY_MUSIC,
        ).mapNotNull { (label, directory) ->
            val folder = File(root.path, directory)
            if (!folder.isDirectory) return@mapNotNull null
            FolderShortcut(
                name = label,
                locationId = primary.id,
                trail = listOf(Crumb(primary.name, root), Crumb(label, FileRef.Path(folder.absolutePath))),
            )
        }
    }

    private fun grantedFolders(): List<StorageLocation> =
        context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { permission ->
                val tree = permission.uri
                val documentId = DocumentsContract.getTreeDocumentId(tree)
                val name = displayName(tree, documentId)
                StorageLocation(
                    id = "tree:$tree",
                    name = name ?: documentId.substringAfterLast(':').ifEmpty { "Added folder" },
                    kind = LocationKind.USER_FOLDER,
                    root = FileRef.Document(tree.toString(), documentId),
                    description = if (name == null) "Currently unavailable" else tree.authority,
                )
            }

    private fun displayName(tree: Uri, documentId: String): String? = try {
        context.contentResolver.query(
            DocumentsContract.buildDocumentUriUsingTree(tree, documentId),
            arrayOf(Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    } catch (_: Exception) {
        // Third-party providers can throw almost anything; the folder is shown as unavailable.
        null
    }

    private fun appFiles(): StorageLocation {
        val directory = context.getExternalFilesDir(null) ?: context.filesDir
        return StorageLocation(
            id = "app",
            name = "App files",
            kind = LocationKind.APP_PRIVATE,
            root = FileRef.Path(directory.absolutePath),
            description = "This app's own folder. Removed when the app is uninstalled.",
        )
    }

    private suspend fun listDocuments(folder: FileRef.Document): ListResult = withContext(Dispatchers.IO) {
        try {
            val tree = Uri.parse(folder.treeUri)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder.documentId)
            val cursor = context.contentResolver.query(
                children,
                arrayOf(
                    Document.COLUMN_DOCUMENT_ID,
                    Document.COLUMN_DISPLAY_NAME,
                    Document.COLUMN_MIME_TYPE,
                    Document.COLUMN_SIZE,
                    Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            ) ?: return@withContext ListResult.Failed("The storage provider did not respond")

            cursor.use {
                val providerError = it.extras?.getString(DocumentsContract.EXTRA_ERROR)
                if (providerError != null) return@use ListResult.Failed(providerError)
                val items = mutableListOf<FileItem>()
                var unreadable = 0
                while (it.moveToNext()) {
                    ensureActive()
                    val item = readDocument(it, folder.treeUri)
                    if (item == null) unreadable++ else items.add(item)
                }
                ListResult.Success(
                    items = items,
                    unreadableCount = unreadable,
                    mayBeIncomplete = it.extras?.getBoolean(DocumentsContract.EXTRA_LOADING) == true,
                )
            }
        } catch (_: SecurityException) {
            ListResult.PermissionDenied
        } catch (_: FileNotFoundException) {
            ListResult.NotFound
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ListResult.Failed(error.message ?: "The storage provider reported an error")
        }
    }

    private fun readDocument(cursor: Cursor, treeUri: String): FileItem? {
        val id = cursor.getString(0) ?: return null
        val name = cursor.getString(1) ?: return null
        val mimeType = cursor.getString(2)
        val isDirectory = mimeType == Document.MIME_TYPE_DIR
        return FileItem(
            name = name,
            ref = FileRef.Document(treeUri, id),
            isDirectory = isDirectory,
            sizeBytes = if (isDirectory || cursor.isNull(3)) null else cursor.getLong(3),
            modifiedMillis = if (cursor.isNull(4)) null else cursor.getLong(4).takeIf { it > 0 },
            isHidden = name.startsWith("."),
            mimeType = mimeType.takeUnless { isDirectory },
        )
    }
}
