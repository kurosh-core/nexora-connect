package com.nexora.connect

import java.util.Locale

fun maskHost(h: String): String {
    val m = Regex("^(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}\\.(\\d{1,3})$").find(h)
    return if (m != null) m.groupValues[1] + ".xxx.xxx." + m.groupValues[2] else h
}

fun fmtB(b: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        b >= gb -> String.format(Locale.US, "%.2f GB", b / gb)
        b >= mb -> String.format(Locale.US, "%.1f MB", b / mb)
        b >= kb -> String.format(Locale.US, "%.0f KB", b / kb)
        else -> b.toString() + " B"
    }
}

fun fmtDur(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}
