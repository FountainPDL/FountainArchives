package com.fountainpdl.archives.platform

import java.text.DateFormat
import java.util.Date

/** Date and time in the device's locale and time zone. */
fun formatDateTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
