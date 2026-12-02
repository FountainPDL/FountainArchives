package com.fountainpdl.archives.core.library

import com.fountainpdl.archives.core.storage.Crumb
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ScanHit

private const val MAX_RECENT = 40
private const val MAX_SEARCHES = 12

/** A remembered item. Sizes and dates are not stored because they go stale. */
data class SavedEntry(
    val name: String,
    val ref: FileRef,
    val isDirectory: Boolean,
    val locationId: String,
    val parentTrail: List<Crumb>,
    val mimeType: String? = null,
) {
    fun toHit() = ScanHit(
        FileItem(name, ref, isDirectory, null, null, name.startsWith("."), mimeType),
        locationId,
        parentTrail,
    )

    companion object {
        fun of(hit: ScanHit) = SavedEntry(
            hit.item.name, hit.item.ref, hit.item.isDirectory, hit.locationId, hit.parentTrail, hit.item.mimeType,
        )
    }
}

/** Favourites, recently opened files and search history. Stored only on the device. */
data class Library(
    val favorites: List<SavedEntry> = emptyList(),
    val recent: List<SavedEntry> = emptyList(),
    val searches: List<String> = emptyList(),
) {
    fun isFavorite(ref: FileRef) = favorites.any { it.ref == ref }

    fun toggleFavorite(entry: SavedEntry) = copy(
        favorites = if (isFavorite(entry.ref)) {
            favorites.filterNot { it.ref == entry.ref }
        } else {
            favorites + entry
        },
    )

    fun addRecent(entry: SavedEntry) =
        copy(recent = (listOf(entry) + recent.filterNot { it.ref == entry.ref }).take(MAX_RECENT))

    fun addSearch(text: String): Library {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return this
        val others = searches.filterNot { it.equals(trimmed, ignoreCase = true) }
        return copy(searches = (listOf(trimmed) + others).take(MAX_SEARCHES))
    }

    fun encode(): Map<String, String> = mapOf(
        "favorites" to favorites.joinToString("\n", transform = ::encodeEntry),
        "recent" to recent.joinToString("\n", transform = ::encodeEntry),
        "searches" to searches.joinToString("\n", transform = ::escape),
    )

    companion object {
        /** Damaged lines are skipped; the rest still load. */
        fun decode(values: Map<String, String>): Library {
            fun lines(key: String) = values[key].orEmpty().split('\n').filter { it.isNotEmpty() }
            return Library(
                favorites = lines("favorites").mapNotNull(::decodeEntry),
                recent = lines("recent").mapNotNull(::decodeEntry),
                searches = lines("searches").mapNotNull(::unescape),
            )
        }
    }
}

interface LibraryStore {
    fun load(): Library

    fun save(library: Library)
}

// An entry is tab-separated: name, type, folder flag, location, ref (3), then 4 fields per crumb.
private const val FIXED_FIELDS = 7
private const val CRUMB_FIELDS = 4

private fun encodeRef(ref: FileRef): List<String> = when (ref) {
    is FileRef.Path -> listOf("P", ref.path, "")
    is FileRef.Document -> listOf("D", ref.treeUri, ref.documentId)
}

private fun decodeRef(kind: String, first: String, second: String): FileRef? = when (kind) {
    "P" -> FileRef.Path(first)
    "D" -> FileRef.Document(first, second)
    else -> null
}

private fun encodeEntry(entry: SavedEntry): String {
    val fields = listOf(
        entry.name,
        entry.mimeType.orEmpty(),
        if (entry.isDirectory) "1" else "0",
        entry.locationId,
    ) + encodeRef(entry.ref) + entry.parentTrail.flatMap { listOf(it.name) + encodeRef(it.ref) }
    return fields.joinToString("\t", transform = ::escape)
}

private fun decodeEntry(line: String): SavedEntry? {
    val fields = line.split('\t').map { unescape(it) ?: return null }
    if (fields.size < FIXED_FIELDS || (fields.size - FIXED_FIELDS) % CRUMB_FIELDS != 0) return null
    val ref = decodeRef(fields[4], fields[5], fields[6]) ?: return null
    val trail = fields.drop(FIXED_FIELDS).chunked(CRUMB_FIELDS).map {
        Crumb(it[0], decodeRef(it[1], it[2], it[3]) ?: return null)
    }
    return SavedEntry(fields[0], ref, fields[2] == "1", fields[3], trail, fields[1].ifEmpty { null })
}

/** Percent-escapes the separators and other control characters, which file names may contain. */
private fun escape(text: String): String = buildString {
    for (char in text) {
        if (char == '%' || char.code < 0x20) {
            append('%').append(char.code.toString(16).padStart(2, '0'))
        } else {
            append(char)
        }
    }
}

private fun unescape(text: String): String? {
    if ('%' !in text) return text
    val result = StringBuilder()
    var index = 0
    while (index < text.length) {
        if (text[index] == '%') {
            if (index + 2 >= text.length) return null
            val code = text.substring(index + 1, index + 3).toIntOrNull(16) ?: return null
            result.append(code.toChar())
            index += 3
        } else {
            result.append(text[index])
            index++
        }
    }
    return result.toString()
}
