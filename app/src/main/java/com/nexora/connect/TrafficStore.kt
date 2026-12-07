package com.nexora.connect

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Real byte counters from the engine, summed per day on this phone only.
object TrafficStore {
    private const val KEY = "traffic_days"

    private fun key(t: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(t))

    private fun read(ctx: Context): JSONObject = try {
        JSONObject(Prefs.getString(ctx, KEY, "{}"))
    } catch (e: Exception) {
        JSONObject()
    }

    @Synchronized
    fun add(ctx: Context, down: Long, up: Long) {
        if (down <= 0L && up <= 0L) return
        val o = read(ctx)
        val k = key(System.currentTimeMillis())
        val a = o.optJSONArray(k)
        val d0 = if (a != null) a.optLong(0) else 0L
        val u0 = if (a != null) a.optLong(1) else 0L
        o.put(k, JSONArray().put(d0 + down).put(u0 + up))
        val keys = ArrayList<String>()
        val iter = o.keys()
        while (iter.hasNext()) keys.add(iter.next())
        if (keys.size > 62) {
            keys.sort()
            for (i in 0 until keys.size - 62) o.remove(keys[i])
        }
        Prefs.putString(ctx, KEY, o.toString())
    }

    // [down, up] for the last `days` days including today
    @Synchronized
    fun sumDays(ctx: Context, days: Int): LongArray {
        val o = read(ctx)
        var d = 0L
        var u = 0L
        val cal = Calendar.getInstance()
        for (i in 0 until days) {
            val a = o.optJSONArray(key(cal.timeInMillis))
            if (a != null) {
                d += a.optLong(0)
                u += a.optLong(1)
            }
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return longArrayOf(d, u)
    }

    @Synchronized
    fun sumMonth(ctx: Context): LongArray {
        val o = read(ctx)
        val prefix = key(System.currentTimeMillis()).substring(0, 6)
        var d = 0L
        var u = 0L
        val iter = o.keys()
        while (iter.hasNext()) {
            val k = iter.next()
            if (k.startsWith(prefix)) {
                val a = o.optJSONArray(k)
                if (a != null) {
                    d += a.optLong(0)
                    u += a.optLong(1)
                }
            }
        }
        return longArrayOf(d, u)
    }
}
