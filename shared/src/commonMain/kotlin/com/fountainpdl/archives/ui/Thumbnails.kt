package com.fountainpdl.archives.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

interface ThumbnailSource {
    /** A cheap check based on the name and kind of reference. */
    fun supports(item: FileItem): Boolean

    /** Decodes away from the calling thread. Returns null if no preview can be made. */
    suspend fun load(item: FileItem, sizePx: Int): ImageBitmap?
}

/** A unique, saveable string, as required for lazy list keys on Android. */
internal val FileRef.key: String
    get() = when (this) {
        is FileRef.Path -> "p:$path"
        is FileRef.Document -> "d:$treeUri\n$documentId"
    }

/** Bounded in-memory preview cache. Use from the interface thread only. */
internal class ThumbnailCache(
    private val source: ThumbnailSource,
    private val maxBytes: Long = 24L shl 20,
) {
    // Oldest first.
    private val images = LinkedHashMap<String, ImageBitmap>()
    private var bytes = 0L
    private val failed = LinkedHashSet<String>()

    // Limits decoding so that it cannot starve scrolling.
    private val permits = Semaphore(2)

    fun supports(item: FileItem) = source.supports(item)

    fun keyFor(item: FileItem, sizePx: Int) = "${item.ref.key}|${item.modifiedMillis}|${item.sizeBytes}|$sizePx"

    fun peek(key: String): ImageBitmap? {
        val image = images.remove(key) ?: return null
        images[key] = image
        return image
    }

    suspend fun load(item: FileItem, sizePx: Int): ImageBitmap? {
        val key = keyFor(item, sizePx)
        peek(key)?.let { return it }
        if (key in failed) return null
        return permits.withPermit {
            peek(key) ?: source.load(item, sizePx).also { image ->
                if (image == null) {
                    failed.add(key)
                    if (failed.size > 500) failed.remove(failed.first())
                } else {
                    store(key, image)
                }
            }
        }
    }

    private fun store(key: String, image: ImageBitmap) {
        images.remove(key)?.let { bytes -= sizeOf(it) }
        images[key] = image
        bytes += sizeOf(image)
        while (bytes > maxBytes && images.size > 1) {
            val oldest = images.keys.first()
            images.remove(oldest)?.let { bytes -= sizeOf(it) }
        }
    }

    private fun sizeOf(image: ImageBitmap) = image.width.toLong() * image.height * 4
}

@Composable
internal fun rememberThumbnail(cache: ThumbnailCache, item: FileItem, sizePx: Int): ImageBitmap? {
    val key = cache.keyFor(item, sizePx)
    var image by remember(key) { mutableStateOf(cache.peek(key)) }
    LaunchedEffect(key) {
        if (image == null) {
            // Rows flung past leave the screen before this ends, so nothing is decoded for them.
            delay(80)
            image = cache.load(item, sizePx)
        }
    }
    return image
}
