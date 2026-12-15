package com.nexora.connect

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Last ~90 real speed samples (bytes per second), fed once per second while the app is open.
object SpeedHistory {
    var down by mutableStateOf(listOf<Float>())
    var up by mutableStateOf(listOf<Float>())

    fun add(d: Float, u: Float) {
        down = (down + d).takeLast(90)
        up = (up + u).takeLast(90)
    }

    fun clear() {
        down = emptyList()
        up = emptyList()
    }
}

class Session(val name: String, val startedAt: Long, val durationMs: Long, val down: Long, val up: Long)

object HistoryStore {
    private const val KEY = "history_v1"

    @Synchronized
    fun add(ctx: Context, s: VpnUiState) {
        if (s.connectedAt <= 0L) return
        val dur = System.currentTimeMillis() - s.connectedAt
        if (dur < 3000L) return
        val old = try { JSONArray(Prefs.getString(ctx, KEY, "[]")) } catch (e: Exception) { JSONArray() }
        val items = ArrayList<JSONObject>()
        for (i in 0 until old.length()) {
            val o = old.optJSONObject(i)
            if (o != null) items.add(o)
        }
        items.add(
            JSONObject().put("n", s.profileName).put("t", s.connectedAt).put("d", dur)
                .put("dn", s.downBytes).put("up", s.upBytes)
        )
        val out = JSONArray()
        for (o in items.takeLast(50)) out.put(o)
        Prefs.putString(ctx, KEY, out.toString())
    }

    @Synchronized
    fun list(ctx: Context, limit: Int): List<Session> {
        val arr = try { JSONArray(Prefs.getString(ctx, KEY, "[]")) } catch (e: Exception) { JSONArray() }
        val out = ArrayList<Session>()
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Session(o.optString("n"), o.optLong("t"), o.optLong("d"), o.optLong("dn"), o.optLong("up")))
            if (out.size >= limit) break
        }
        return out
    }
}

// Reads the daily counters written by TrafficStore: {"yyyyMMdd":[down,up]}
object TrafficStats {
    class Day(val label: String, val down: Long, val up: Long)

    fun perDay(ctx: Context, days: Int): List<Day> {
        val o = try { JSONObject(Prefs.getString(ctx, "traffic_days", "{}")) } catch (e: Exception) { JSONObject() }
        val keyFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        val lblFmt = SimpleDateFormat("d", Locale.US)
        val cal = Calendar.getInstance()
        val out = ArrayList<Day>()
        for (i in 0 until days) {
            val d = Date(cal.timeInMillis)
            val a = o.optJSONArray(keyFmt.format(d))
            out.add(Day(lblFmt.format(d), a?.optLong(0) ?: 0L, a?.optLong(1) ?: 0L))
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        out.reverse()
        return out
    }
}
