package com.fountainpdl.archives.core.operations

private val COMPOUND_EXTENSIONS = listOf(".tar.gz", ".tar.bz2", ".tar.xz")

/**
 * Picks the name used by a "keep both" conflict choice.
 *
 * [isTaken] decides whether a candidate collides, so the caller controls case
 * sensitivity. Choosing a name does not reserve it: the caller must still create
 * the file without overwriting and retry if that fails.
 */
fun keepBothName(
    name: String,
    isDirectory: Boolean,
    isTaken: (String) -> Boolean,
    maxAttempts: Int = 10_000,
): String? {
    require(name.isNotEmpty()) { "Name must not be empty" }
    if (!isTaken(name)) return name

    val split = if (isDirectory) name.length else extensionStart(name)
    val stem = name.substring(0, split)
    val extension = name.substring(split)

    for (number in 1..maxAttempts) {
        val candidate = "$stem ($number)$extension"
        if (!isTaken(candidate)) return candidate
    }
    return null
}

private fun extensionStart(name: String): Int {
    val compound = COMPOUND_EXTENSIONS.firstOrNull {
        name.length > it.length && name.endsWith(it, ignoreCase = true)
    }
    if (compound != null) return name.length - compound.length
    val dot = name.lastIndexOf('.')
    return if (dot > 0) dot else name.length
}
