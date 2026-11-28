package com.fountainpdl.archives.core.model

private val UNITS = listOf("KB", "MB", "GB", "TB", "PB", "EB")

/** Formats a byte count using 1024-based units with one decimal place. */
fun formatByteSize(bytes: Long): String {
    require(bytes >= 0) { "Byte count must not be negative: $bytes" }
    if (bytes < 1024) return "$bytes B"

    var value = bytes / 1024.0
    var unit = 0
    // 1023.95 and above would round to "1024.0", so move to the next unit instead.
    while (value >= 1023.95 && unit < UNITS.lastIndex) {
        value /= 1024.0
        unit++
    }
    val tenths = (value * 10 + 0.5).toLong()
    return "${tenths / 10}.${tenths % 10} ${UNITS[unit]}"
}
