package com.fountainpdl.archives.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.ui.ThumbnailSource
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SOURCE_PIXELS = 100_000_000L

/** Image previews through the JDK's decoders. Video previews are not available on desktop. */
class DesktopThumbnails : ThumbnailSource {
    private val extensions = setOf("jpg", "jpeg", "png", "gif", "bmp")

    override fun supports(item: FileItem) =
        !item.isDirectory && item.ref is FileRef.Path && item.name.substringAfterLast('.', "").lowercase() in extensions

    override suspend fun load(item: FileItem, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            val ref = item.ref as? FileRef.Path ?: return@withContext null
            decode(File(ref.path), sizePx)?.toComposeImageBitmap()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun decode(file: File, sizePx: Int): BufferedImage? =
        ImageIO.createImageInputStream(file)?.use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            try {
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width.toLong() * height > MAX_SOURCE_PIXELS) return null
                val parameters = reader.defaultReadParam
                val step = (maxOf(width, height) / sizePx).coerceAtLeast(1)
                parameters.setSourceSubsampling(step, step, 0, 0)
                scale(reader.read(0, parameters), sizePx)
            } finally {
                reader.dispose()
            }
        }

    private fun scale(image: BufferedImage, sizePx: Int): BufferedImage {
        val factor = (sizePx.toDouble() / maxOf(image.width, image.height)).coerceAtMost(1.0)
        val width = (image.width * factor).toInt().coerceAtLeast(1)
        val height = (image.height * factor).toInt().coerceAtLeast(1)
        val result = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = result.createGraphics()
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        graphics.drawImage(image, 0, 0, width, height, null)
        graphics.dispose()
        return result
    }
}
