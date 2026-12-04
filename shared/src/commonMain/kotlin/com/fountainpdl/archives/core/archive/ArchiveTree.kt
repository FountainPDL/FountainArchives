package com.fountainpdl.archives.core.archive

/** One row when browsing inside an archive. Folders may exist only implicitly, as a part of file paths. */
data class ArchiveNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val entry: ArchiveEntry?,
    /** For folders: how many files are inside. */
    val fileCount: Int = 0,
    val size: Long? = null,
)

/** A folder hierarchy built from a flat entry list. */
class ArchiveTree(val entries: List<ArchiveEntry>) {
    private val childrenByFolder: Map<String, List<ArchiveNode>>
    val totalFiles: Int
    val totalBytes: Long

    init {
        val folders = HashMap<String, MutableMap<String, ArchiveNode>>()
        val counts = HashMap<String, Int>()
        val sizes = HashMap<String, Long>()
        var files = 0
        var bytes = 0L

        fun folder(path: String) = folders.getOrPut(path) { LinkedHashMap() }

        fun ensureFolders(path: String) {
            var parent = ""
            for (segment in path.split('/').filter { it.isNotEmpty() }) {
                val current = if (parent.isEmpty()) segment else "$parent/$segment"
                folder(parent).getOrPut(segment) { ArchiveNode(current, segment, true, null) }
                parent = current
            }
        }

        for (entry in entries) {
            if (entry.path.isEmpty()) continue
            if (entry.isDirectory) {
                ensureFolders(entry.path)
                val node = folder(entry.parentPath)[entry.name]
                if (node != null && node.entry == null) folder(entry.parentPath)[entry.name] = node.copy(entry = entry)
            } else {
                ensureFolders(entry.parentPath)
                folder(entry.parentPath)[entry.name] = ArchiveNode(entry.path, entry.name, false, entry, 1, entry.size)
                files++
                bytes += entry.size ?: 0
                // Count this file in every folder above it.
                var parent = entry.parentPath
                while (true) {
                    counts[parent] = (counts[parent] ?: 0) + 1
                    sizes[parent] = (sizes[parent] ?: 0) + (entry.size ?: 0)
                    if (parent.isEmpty()) break
                    parent = parent.substringBeforeLast('/', "")
                }
            }
        }
        totalFiles = files
        totalBytes = bytes
        childrenByFolder = folders.mapValues { (_, nodes) ->
            nodes.values.map { node ->
                if (node.isDirectory) node.copy(fileCount = counts[node.path] ?: 0, size = sizes[node.path] ?: 0) else node
            }
        }
    }

    fun children(folder: String): List<ArchiveNode> = childrenByFolder[folder].orEmpty()

    /** Files and folders whose name contains [text], anywhere in the archive. */
    fun search(text: String, limit: Int = 500): List<ArchiveNode> {
        val needle = text.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val found = ArrayList<ArchiveNode>()
        for (nodes in childrenByFolder.values) {
            for (node in nodes) {
                if (node.name.lowercase().contains(needle)) found.add(node)
            }
        }
        return found.sortedWith(compareBy({ !it.isDirectory }, { it.path.lowercase() })).take(limit)
    }

    /** Entries to extract for a selection of node paths: the files themselves, and everything under chosen folders. */
    fun filesUnder(selection: Set<String>): Set<String> {
        if (selection.isEmpty()) return emptySet()
        val result = HashSet<String>()
        for (entry in entries) {
            if (entry.isDirectory) continue
            if (selection.any { entry.path == it || entry.path.startsWith("$it/") }) result.add(entry.path)
        }
        return result
    }
}
