package com.fountainpdl.archives.platform

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private var formatter: DateFormat? = null
private var formatterKey: Pair<Locale, TimeZone>? = null

/**
 * Date and time in the device's locale and time zone. The formatter is reused because
 * creating one for every list row makes scrolling stutter.
 */
@Synchronized
fun formatDateTime(millis: Long): String {
    val key = Locale.getDefault() to TimeZone.getDefault()
    val current = formatter?.takeIf { formatterKey == key }
        ?: DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).also {
            formatter = it
            formatterKey = key
        }
    return current.format(Date(millis))
}
