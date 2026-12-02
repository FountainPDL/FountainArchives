package com.fountainpdl.archives.core.storage

enum class SortField(val label: String) {
    NAME("Name"),
    TYPE("Type"),
    SIZE("Size"),
    MODIFIED("Date modified"),
}

data class ListingOptions(
    val sortField: SortField = SortField.NAME,
    val ascending: Boolean = true,
    val foldersFirst: Boolean = true,
    val showHidden: Boolean = false,
)

/** Applies the hidden-file filter and sort order. Unknown sizes and dates sort as smallest. */
fun arrange(items: List<FileItem>, options: ListingOptions): List<FileItem> =
    items.filter { options.showHidden || !it.isHidden }.sortedWith(itemComparator(options))

fun itemComparator(options: ListingOptions): Comparator<FileItem> {
    val byName = Comparator<FileItem> { a, b -> compareNatural(a.name, b.name) }
    val primary: Comparator<FileItem> = when (options.sortField) {
        SortField.NAME -> byName
        SortField.TYPE -> compareBy<FileItem> { extensionOf(it) }.then(byName)
        SortField.SIZE -> compareBy<FileItem> { it.sizeBytes ?: -1L }.then(byName)
        SortField.MODIFIED -> compareBy<FileItem> { it.modifiedMillis ?: -1L }.then(byName)
    }
    val directed = if (options.ascending) primary else Comparator { a, b -> primary.compare(b, a) }
    val ordered = if (options.foldersFirst) {
        compareBy<FileItem> { !it.isDirectory }.then(directed)
    } else {
        directed
    }
    return ordered
}

/** Extension without the dot, lower-cased. Folders and dot-files have none. */
fun extensionOf(item: FileItem): String {
    if (item.isDirectory) return ""
    val dot = item.name.lastIndexOf('.')
    return if (dot <= 0) "" else item.name.substring(dot + 1).lowercase()
}

/** Case-insensitive comparison in which "file2" comes before "file10". */
fun compareNatural(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i] in '0'..'9' && b[j] in '0'..'9') {
            var endA = i
            while (endA < a.length && a[endA] in '0'..'9') endA++
            var endB = j
            while (endB < b.length && b[endB] in '0'..'9') endB++
            val numberA = a.substring(i, endA).trimStart('0')
            val numberB = b.substring(j, endB).trimStart('0')
            // Compared as text so that very long digit runs cannot overflow.
            val result = if (numberA.length != numberB.length) {
                numberA.length - numberB.length
            } else {
                numberA.compareTo(numberB)
            }
            if (result != 0) return result
            i = endA
            j = endB
        } else {
            val result = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (result != 0) return result
            i++
            j++
        }
    }
    val remaining = (a.length - i) - (b.length - j)
    return if (remaining != 0) remaining else a.compareTo(b)
}
