package com.fountainpdl.archives

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.fountainpdl.archives.core.storage.StorageLocation
import com.fountainpdl.archives.ui.PlatformActions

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

    override fun addFolder() {
        try {
            folderPicker.launch(null)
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
            // Only read access is kept; write access will be requested when file operations exist.
            activity.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
