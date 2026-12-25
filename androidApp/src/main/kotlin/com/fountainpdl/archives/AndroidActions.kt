package com.fountainpdl.archives

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.platform.AndroidThumbnails
import com.fountainpdl.archives.ui.AppStorageShortcut
import com.fountainpdl.archives.ui.PlatformActions
import java.io.File

/** Must be created before the activity starts, so result launchers can register. */
class AndroidActions(
    private val activity: ComponentActivity,
    private val onStorageChanged: () -> Unit,
) : PlatformActions {

    private val folderPicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
            if (tree != null) keepAccess(tree)
        }

    private val readPermission =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // After a permanent refusal Android shows no dialog, so offer the settings page.
            if (!granted && !activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                openSettings(appDetailsIntent())
            }
            onStorageChanged()
        }

    override val canAddFolders = true

    override val thumbnails = AndroidThumbnails(activity)

    override val embedded = com.fountainpdl.archives.platform.AndroidEmbeddedViewers(activity)

    override fun openFile(item: FileItem): String? {
        val isApk = item.name.substringAfterLast('.', "").lowercase() == "apk"
        if (isApk && !activity.packageManager.canRequestPackageInstalls()) {
            // Android asks for this once per app: allow installs from Fountain Archives, then tap the file again.
            return try {
                activity.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
                )
                "Allow installs from this app, go back, then tap the file again."
            } catch (_: ActivityNotFoundException) {
                "Installing apps is blocked on this device."
            }
        }
        if (FileCategory.fromFileName(item.name) == FileCategory.APP_PACKAGE && !isApk) {
            return "Only .apk files can be installed. Other app bundles need a bundle installer."
        }
        return try {
            val uri = when (val ref = item.ref) {
                is FileRef.Path -> FileProvider.getUriForFile(activity, "${activity.packageName}.files", File(ref.path))
                is FileRef.Document ->
                    DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId)
            }
            val extension = item.name.substringAfterLast('.', "").lowercase()
            val type = if (isApk) "application/vnd.android.package-archive" else item.mimeType
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                ?: "*/*"
            // Only this one file is shared, read-only, with the app that opens it.
            activity.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            null
        } catch (_: ActivityNotFoundException) {
            "No installed app can open this type of file."
        } catch (_: IllegalArgumentException) {
            "This file is in a place that cannot be shared with other apps."
        } catch (_: SecurityException) {
            "Android did not allow this file to be shared."
        }
    }

    override val canShare = true

    override fun share(items: List<FileItem>): String? {
        val files = items.filter { !it.isDirectory }
        if (files.isEmpty()) return "Folders cannot be shared. Select files instead."
        return try {
            val uris = ArrayList<Uri>(files.map(::shareUri))
            val mimes = files.map { mimeOf(it) }.distinct()
            val type = if (mimes.size == 1) mimes.first() else "*/*"
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            intent.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(Intent.createChooser(intent, "Share"))
            null
        } catch (_: ActivityNotFoundException) {
            "No app is available to share with."
        } catch (_: IllegalArgumentException) {
            "One of these files is in a place that cannot be shared with other apps."
        } catch (_: SecurityException) {
            "Android did not allow these files to be shared."
        }
    }

    private fun shareUri(item: FileItem): Uri = when (val ref = item.ref) {
        is FileRef.Path -> FileProvider.getUriForFile(activity, "${activity.packageName}.files", File(ref.path))
        is FileRef.Document -> DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId)
    }

    private fun mimeOf(item: FileItem): String {
        val extension = item.name.substringAfterLast('.', "").lowercase()
        return item.mimeType ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"
    }

    override fun addFolder() {
        try {
            folderPicker.launch(null)
        } catch (_: ActivityNotFoundException) {
            showMessage("This device has no folder picker")
        }
    }

    override val appStorageShortcuts: List<AppStorageShortcut> by lazy {
        if (installed("com.termux")) listOf(AppStorageShortcut("termux", "Add Termux files")) else emptyList()
    }

    private fun installed(pkg: String): Boolean = try {
        activity.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    override fun addAppStorage(shortcut: AppStorageShortcut) {
        // Termux exposes its files as a documents provider. Opening the picker there saves hunting for it.
        val start = when (shortcut.id) {
            "termux" -> android.provider.DocumentsContract.buildTreeDocumentUri("com.termux.documents", "/data/data/com.termux/files/home")
            else -> null
        }
        try {
            folderPicker.launch(start)
        } catch (_: ActivityNotFoundException) {
            showMessage("This device has no folder picker")
        }
    }

    override fun forgetFolder(location: StorageLocation) {
        val tree = Uri.parse(location.id.removePrefix("tree:"))
        val permission = activity.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree }
        if (permission != null) {
            var flags = 0
            if (permission.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (permission.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            activity.contentResolver.releasePersistableUriPermission(tree, flags)
        }
        onStorageChanged()
    }

    override fun requestFullAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val forThisApp = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", activity.packageName, null),
            )
            if (!openSettings(forThisApp) &&
                !openSettings(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            ) {
                showMessage("This device does not offer all-files access. Use Add a folder.")
            }
        } else {
            readPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    override fun formatDateTime(millis: Long) = com.fountainpdl.archives.platform.formatDateTime(millis)

    private fun keepAccess(tree: Uri) {
        try {
            // Read and write are both kept so that file operations work in this folder.
            val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                activity.contentResolver.takePersistableUriPermission(tree, both)
            } catch (_: SecurityException) {
                // Some providers offer read access only; browsing still works there.
                activity.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                showMessage("This location allows viewing only; changing files here will not work")
            }
        } catch (_: SecurityException) {
            showMessage("This location does not allow access to be saved")
        }
        onStorageChanged()
    }

    private fun appDetailsIntent() = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", activity.packageName, null),
    )

    private fun openSettings(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun showMessage(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
}
