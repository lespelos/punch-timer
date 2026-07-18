package io.github.lespelos.punchtimer.spike

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TIME_PATTERN = "HH:mm:ss"

fun formatLogEntry(
    message: String,
    epochMillis: Long,
): String {
    val time = SimpleDateFormat(TIME_PATTERN, Locale.US).format(Date(epochMillis))
    return "$time  $message"
}
