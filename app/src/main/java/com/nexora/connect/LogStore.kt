package com.nexora.connect

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel { INFO, WARN, ERROR }

data class LogEntry(val time: Long, val level: LogLevel, val msg: String)

// Real events only. Bounded in memory. Secrets are removed before anything is stored.
object LogStore {
    private const val MAX = 500
    private val lock = Any()
    private val items = ArrayList<LogEntry>()
    private val mutable = MutableStateFlow<List<LogEntry>>(emptyList())
    val flow: StateFlow<List<LogEntry>> = mutable

    private val UUID_RE = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val URL_RE = Regex("[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")
    private val IP_RE = Regex("\\b(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}\\.(\\d{1,3})\\b")
    private val TOKEN_RE = Regex("[A-Za-z0-9+/_=-]{24,}")

    fun sanitize(s: String): String {
        var t = s
        t = URL_RE.replace(t) { m -> m.value.substringBefore("://") + "://[hidden]" }
        t = UUID_RE.replace(t, "[id]")
        t = IP_RE.replace(t) { m -> m.groupValues[1] + ".x.x." + m.groupValues[2] }
        t = TOKEN_RE.replace(t, "[hidden]")
        return t.take(300)
    }

    fun log(level: LogLevel, msg: String) {
        val e = LogEntry(System.currentTimeMillis(), level, sanitize(msg))
        synchronized(lock) {
            items.add(e)
            if (items.size > MAX) items.subList(0, items.size - MAX).clear()
            mutable.value = ArrayList(items)
        }
    }

    fun i(msg: String) = log(LogLevel.INFO, msg)
    fun w(msg: String) = log(LogLevel.WARN, msg)
    fun e(msg: String) = log(LogLevel.ERROR, msg)

    fun clear() {
        synchronized(lock) {
            items.clear()
            mutable.value = emptyList()
        }
    }

    fun format(list: List<LogEntry>): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        for (e in list) {
            val tag = when (e.level) {
                LogLevel.INFO -> "I"
                LogLevel.WARN -> "W"
                LogLevel.ERROR -> "E"
            }
            sb.append(f.format(Date(e.time))).append(" [").append(tag).append("] ").append(e.msg).append("\n")
        }
        return sb.toString()
    }
}
