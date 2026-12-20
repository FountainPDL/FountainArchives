package com.fountainpdl.archives.platform

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Point
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fountainpdl.archives.core.model.FileCategory
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.ui.ThumbnailSource
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Previews for images and videos, and icons for APK files. */
class AndroidThumbnails(context: Context) : ThumbnailSource {
    private val context = context.applicationContext

    override fun supports(item: FileItem): Boolean {
        if (item.isDirectory) return isAppFolder(item)
        return when (FileCategory.fromFileName(item.name)) {
            FileCategory.IMAGE -> !item.name.endsWith(".svg", ignoreCase = true)
            FileCategory.VIDEO -> true
            FileCategory.APP_PACKAGE -> item.ref is FileRef.Path && item.name.endsWith(".apk", ignoreCase = true)
            else -> false
        }
    }

    override suspend fun load(item: FileItem, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            if (item.isDirectory) return@withContext appIcon(item.name, sizePx)?.asImageBitmap()
            val bitmap = when (val ref = item.ref) {
                is FileRef.Document -> DocumentsContract.getDocumentThumbnail(
                    context.contentResolver,
                    DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId),
                    Point(sizePx, sizePx),
                    null,
                )
                is FileRef.Path -> fromPath(File(ref.path), FileCategory.fromFileName(item.name), sizePx)
            }
            bitmap?.asImageBitmap()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Damaged media and third-party providers fail in many ways; the type icon is shown.
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** A folder inside Android/data, Android/obb or Android/media is named after an app's package. */
    private fun isAppFolder(item: FileItem): Boolean {
        val path = (item.ref as? FileRef.Path)?.path ?: return false
        val parent = File(path).parentFile ?: return false
        return (parent.name == "data" || parent.name == "obb" || parent.name == "media") && parent.parentFile?.name == "Android" && '.' in item.name
    }

    /** Null when no installed app has this package name, so the plain folder icon stays. */
    private fun appIcon(packageName: String, sizePx: Int): Bitmap? {
        val drawable = try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            return null
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun fromPath(file: File, category: FileCategory, sizePx: Int): Bitmap? = when (category) {
        FileCategory.IMAGE ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ThumbnailUtils.createImageThumbnail(file, Size(sizePx, sizePx), null)
            } else {
                decodeSampled(file, sizePx)
            }
        FileCategory.VIDEO ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ThumbnailUtils.createVideoThumbnail(file, Size(sizePx, sizePx), null)
            } else {
                videoFrame(file, sizePx)
            }
        FileCategory.APP_PACKAGE -> packageIcon(file, sizePx)
        else -> null
    }

    // The framework class is enough here: only the orientation tag of a local file is read.
    @SuppressLint("ExifInterface")
    private fun decodeSampled(file: File, sizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val degrees = when (
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return decoded
        }
        val rotation = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, rotation, true)
    }

    private fun videoFrame(file: File, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            val frame = retriever.frameAtTime ?: return null
            val scale = sizePx.toFloat() / maxOf(frame.width, frame.height)
            if (scale >= 1f) {
                frame
            } else {
                Bitmap.createScaledBitmap(
                    frame,
                    (frame.width * scale).toInt().coerceAtLeast(1),
                    (frame.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            }
        } finally {
            retriever.release()
        }
    }

    private fun packageIcon(file: File, sizePx: Int): Bitmap? {
        val packages = context.packageManager
        val info = packages.getPackageArchiveInfo(file.path, 0)?.applicationInfo ?: return null
        info.sourceDir = file.path
        info.publicSourceDir = file.path
        val drawable = info.loadIcon(packages)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }
}
