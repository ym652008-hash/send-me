package com.lifeme.sendme

import java.util.Locale

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun formatSpeed(bps: Long): String = formatSize(if (bps < 0) 0 else bps)

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return if (m > 0) String.format(Locale.US, "%d:%02d", m, s) else String.format(Locale.US, "0:%02d", s)
}

fun safeName(raw: String?): String {
    var n = (raw ?: "file").trim().ifEmpty { "file" }
    n = n.replace('/', '_').replace('\\', '_').replace('\u0000', '_')
    if (n.length > 120) n = n.takeLast(120)
    return n
}
