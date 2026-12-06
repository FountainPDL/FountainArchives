package com.fountainpdl.archives.platform

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.storage.FileRef
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Copies a document from a folder added with the picker into the app's cache, so archive readers can open it as a file. */
class AndroidLocalCopy(context: Context) : LocalCopy {
    private val resolver = context.applicationContext.contentResolver
    private val counter = AtomicLong()

    override suspend fun copyTo(ref: FileRef, name: String, folder: File): File {
        require(ref is FileRef.Document) { "Only documents need copying" }
        val uri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId)
        val safe = name.takeIf { NameRules.problem(it) == null } ?: "archive"
        val target = File(folder, "${counter.incrementAndGet()}-$safe")
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException("The archive could not be opened")
        try {
            input.use { source ->
                target.outputStream().buffered().use { out ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = source.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                }
            }
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return target
    }
}
