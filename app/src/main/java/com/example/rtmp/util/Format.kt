package com.example.rtmp.util

fun formatBitrate(bps: Long): String =
    if (bps >= 1_000_000) "%.1f Mbps".format(bps / 1_000_000f)
    else "%d kbps".format(bps / 1000)

fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}
