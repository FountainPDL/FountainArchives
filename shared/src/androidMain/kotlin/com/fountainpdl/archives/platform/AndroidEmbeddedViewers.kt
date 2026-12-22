package com.fountainpdl.archives.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.viewer.ViewerRouting
import com.fountainpdl.archives.ui.EmbeddedViewers
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** PDF pages and audio/video, drawn by Android's own PdfRenderer and VideoView (no extra libraries). */
class AndroidEmbeddedViewers(private val context: Context) : EmbeddedViewers {

    override fun supports(item: FileItem): Boolean {
        val extension = item.name.substringAfterLast('.', "").lowercase()
        return !item.isDirectory && extension in ViewerRouting.embeddedExtensions
    }

    @Composable
    override fun Content(item: FileItem, modifier: Modifier) {
        when (item.name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> PdfPages(item, modifier)
            "ttf", "otf" -> FontPreview(item, modifier)
            else -> MediaPlayer(item, modifier)
        }
    }

    private fun uriOf(item: FileItem): Uri = when (val ref = item.ref) {
        is FileRef.Path -> Uri.fromFile(File(ref.path))
        is FileRef.Document -> DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId)
    }

    private fun openDescriptor(item: FileItem): ParcelFileDescriptor? = when (val ref = item.ref) {
        is FileRef.Path -> ParcelFileDescriptor.open(File(ref.path), ParcelFileDescriptor.MODE_READ_ONLY)
        is FileRef.Document -> context.contentResolver.openFileDescriptor(uriOf(item), "r")
    }

    @Composable
    private fun MediaPlayer(item: FileItem, modifier: Modifier) {
        var failed by remember(item.ref) { mutableStateOf(false) }
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val holder = FrameLayout(ctx)
                    val video = VideoView(ctx)
                    holder.addView(
                        video,
                        FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER),
                    )
                    val controls = MediaController(ctx)
                    controls.setAnchorView(holder)
                    video.setMediaController(controls)
                    video.setOnPreparedListener { video.start() }
                    video.setOnErrorListener { _, _, _ ->
                        failed = true
                        true
                    }
                    video.setVideoURI(uriOf(item))
                    holder.tag = video
                    holder
                },
                onRelease = { holder -> (holder.tag as? VideoView)?.stopPlayback() },
            )
            if (failed) {
                Text(
                    "This device cannot play this file. Try Open with another app in the menu.",
                    color = Color.White,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }

    @Composable
    private fun FontPreview(item: FileItem, modifier: Modifier) {
        val typeface by produceState<Result<android.graphics.Typeface>?>(null, item.ref) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = when (val ref = item.ref) {
                        is FileRef.Path -> File(ref.path)
                        is FileRef.Document -> File(context.cacheDir, "font-preview.bin").also { target ->
                            context.contentResolver.openInputStream(uriOf(item))!!.use { input ->
                                target.outputStream().use { input.copyTo(it) }
                            }
                        }
                    }
                    android.graphics.Typeface.createFromFile(file)
                }
            }
        }
        val result = typeface
        Box(modifier.background(Color(0xFF202020)), contentAlignment = Alignment.TopStart) {
            when {
                result == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                result.isFailure -> Text("This font could not be loaded.", color = Color.White, modifier = Modifier.padding(24.dp))
                else -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val scroll = android.widget.ScrollView(ctx)
                        val column = android.widget.LinearLayout(ctx)
                        column.orientation = android.widget.LinearLayout.VERTICAL
                        column.setPadding(48, 32, 48, 32)
                        val samples = listOf(
                            24f to "The quick brown fox jumps over the lazy dog",
                            40f to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                            40f to "abcdefghijklmnopqrstuvwxyz",
                            40f to "0123456789 !?@#%&*()[]{}",
                            18f to "Pack my box with five dozen liquor jugs. Sphinx of black quartz, judge my vow.",
                            12f to "How vexingly quick daft zebras jump! The five boxing wizards jump quickly.",
                        )
                        for ((size, text) in samples) {
                            val view = android.widget.TextView(ctx)
                            view.typeface = result.getOrNull()
                            view.textSize = size
                            view.setTextColor(AndroidColor.WHITE)
                            view.text = text
                            view.setPadding(0, 0, 0, 24)
                            column.addView(view)
                        }
                        scroll.addView(column)
                        scroll
                    },
                )
            }
        }
    }

    @Composable
    private fun PdfPages(item: FileItem, modifier: Modifier) {
        val opened by produceState<Result<PdfRenderer>?>(null, item.ref) {
            value = withContext(Dispatchers.IO) {
                runCatching { PdfRenderer(openDescriptor(item) ?: error("The file could not be opened")) }
            }
        }
        val renderer = opened?.getOrNull()
        DisposableEffect(renderer) {
            onDispose { runCatching { renderer?.close() } }
        }
        Box(modifier.background(Color(0xFF303030)), contentAlignment = Alignment.Center) {
            val result = opened
            when {
                result == null -> CircularProgressIndicator()
                renderer == null -> Text(
                    "This PDF cannot be shown: ${result.exceptionOrNull()?.message ?: "it may be damaged or password protected"}.",
                    color = Color.White,
                    modifier = Modifier.padding(24.dp),
                )
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceAtLeast(1)
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(renderer.pageCount) { index ->
                            val page by produceState<Bitmap?>(null, renderer, index, widthPx) {
                                value = withContext(Dispatchers.IO) { renderPage(renderer, index, widthPx) }
                            }
                            val bitmap = page
                            if (bitmap == null) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Color.White).padding(vertical = 120.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** PdfRenderer allows one open page at a time, so pages are drawn one after another. */
    private fun renderPage(renderer: PdfRenderer, index: Int, widthPx: Int): Bitmap? = synchronized(renderer) {
        try {
            renderer.openPage(index).use { page ->
                val scale = widthPx.toFloat() / page.width
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }
}
