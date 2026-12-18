package com.nexora.connect

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.math.abs

data class FullProbe(val latency: Latency, val jitterMs: Int)

// Server quality: latency, jitter, packet loss and recent test history. Everything comes from real tests.
object Health {
    private const val KEY = "health_v1"

    // Direct TCP connect time to the server (not through the tunnel).
    suspend fun measureFull(host: String, port: Int, samples: Int = 5, timeoutMs: Int = 3000): FullProbe =
        withContext(Dispatchers.IO) {
            val t0 = System.nanoTime()
            val addr = try {
                InetAddress.getByName(host)
            } catch (e: Exception) {
                return@withContext FullProbe(Latency(0, 0, 0, 100, 0, System.currentTimeMillis(), "unreachable"), 0)
            }
            val dnsMs = ((System.nanoTime() - t0) / 1000000L).toInt()
            val times = ArrayList<Int>()
            var timeouts = 0
            for (i in 0 until samples) {
                val s = Socket()
                try {
                    val st = System.nanoTime()
                    s.connect(InetSocketAddress(addr, port), timeoutMs)
                    val ms = ((System.nanoTime() - st + 500000L) / 1000000L).toInt()
                    times.add(if (ms < 1) 1 else ms)
                } catch (e: SocketTimeoutException) {
                    timeouts++
                } catch (e: Exception) {
                    // refused or unreachable
                } finally {
                    try { s.close() } catch (e: Exception) { }
                }
                if (!isActive) break
                if (i < samples - 1) delay(60)
            }
            val now = System.currentTimeMillis()
            if (times.isEmpty()) {
                val st = if (timeouts == samples) "timeout" else "unreachable"
                FullProbe(Latency(0, 0, 0, 100, dnsMs, now, st), 0)
            } else {
                val loss = (samples - times.size) * 100 / samples
                var jit = 0
                if (times.size > 1) {
                    var sum = 0
                    for (k in 1 until times.size) sum += abs(times[k] - times[k - 1])
                    jit = sum / (times.size - 1)
                }
                FullProbe(Latency(times.min(), times.sum() / times.size, times.max(), loss, dnsMs, now, "ok"), jit)
            }
        }

    // Tests several servers in parallel (4 at a time). onEach runs on the main thread, one at a time.
    suspend fun testMany(
        list: List<Profile>,
        samples: Int,
        timeoutMs: Int,
        onEach: (Profile, FullProbe) -> Unit
    ) {
        val sem = Semaphore(4)
        coroutineScope {
            list.map { p ->
                async {
                    sem.withPermit {
                        val fp = measureFull(p.host, p.port, samples, timeoutMs)
                        withContext(Dispatchers.Main) { onEach(p, fp) }
                    }
                }
            }.awaitAll()
        }
    }

    // Parsed once and kept in memory (it was re-parsed for every server on every redraw before).
    private var cacheRoot: JSONObject? = null

    private fun read(ctx: Context): JSONObject {
        val c = cacheRoot
        if (c != null) return c
        val r = try {
            JSONObject(Prefs.getString(ctx, KEY, "{}"))
        } catch (e: Exception) {
            JSONObject()
        }
        cacheRoot = r
        return r
    }

    // Keeps the last 10 test results per server: [avgMs or -1, lossPct, jitterMs]
    @Synchronized
    fun record(ctx: Context, id: String, fp: FullProbe) {
        val root = read(ctx)
        val rec = root.optJSONObject(id) ?: JSONObject()
        val old = rec.optJSONArray("r") ?: JSONArray()
        val items = ArrayList<JSONArray>()
        for (i in 0 until old.length()) {
            val a = old.optJSONArray(i)
            if (a != null) items.add(a)
        }
        val ok = fp.latency.state == "ok"
        items.add(JSONArray().put(if (ok) fp.latency.avgMs else -1).put(fp.latency.lossPct).put(fp.jitterMs))
        val out = JSONArray()
        for (a in items.takeLast(10)) out.put(a)
        rec.put("r", out)
        root.put(id, rec)
        Prefs.putString(ctx, KEY, root.toString())
    }

    @Synchronized
    fun forget(ctx: Context, id: String) {
        val root = read(ctx)
        root.remove(id)
        Prefs.putString(ctx, KEY, root.toString())
    }

    @Synchronized
    private fun records(ctx: Context, id: String): List<IntArray> {
        val rec = read(ctx).optJSONObject(id) ?: return emptyList()
        val arr = rec.optJSONArray("r") ?: return emptyList()
        val out = ArrayList<IntArray>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONArray(i) ?: continue
            out.add(intArrayOf(a.optInt(0, -1), a.optInt(1, 0), a.optInt(2, 0)))
        }
        return out
    }

    fun jitterOf(ctx: Context, id: String): Int {
        val r = records(ctx, id)
        return if (r.isEmpty()) 0 else r.last()[2]
    }

    // 0..100, or -1 when the server has never been tested.
    fun stability(ctx: Context, id: String): Int {
        val r = records(ctx, id)
        if (r.isEmpty()) return -1
        val okList = r.filter { it[0] >= 0 }
        val succ = okList.size.toFloat() / r.size
        if (okList.isEmpty()) return 0
        val jit = okList.map { it[2] }.average().toFloat()
        val loss = okList.map { it[1] }.average().toFloat()
        val v = 100f * succ * (1f - minOf(1f, jit / 100f) * 0.4f) * (1f - loss / 100f)
        return Math.round(v).coerceIn(0, 100)
    }

    // Lower is better. Null when the last test did not reach the server.
    fun score(ctx: Context, p: Profile): Float? {
        val l = p.latency ?: return null
        if (l.state != "ok") return null
        val r = records(ctx, p.id)
        val failRate = if (r.isEmpty()) 0f else r.count { it[0] < 0 }.toFloat() / r.size
        val jit = if (r.isEmpty()) 0 else r.last()[2]
        return l.avgMs + 2f * jit + 6f * l.lossPct + failRate * 300f
    }

    // One of: excellent, good, fair, poor, offline, unknown
    fun label(ctx: Context, p: Profile): String {
        val l = p.latency ?: return "unknown"
        if (l.state != "ok") return "offline"
        val s = score(ctx, p) ?: return "offline"
        return when {
            s < 70f -> "excellent"
            s < 130f -> "good"
            s < 230f -> "fair"
            else -> "poor"
        }
    }

    fun best(ctx: Context, list: List<Profile>): Profile? =
        list.mapNotNull { p -> score(ctx, p)?.let { s -> Pair(p, s) } }.minByOrNull { it.second }?.first

    // Real download test through the active network (the tunnel while connected). Mbit/s.
    suspend fun downloadMbps(): Double? = withContext(Dispatchers.IO) {
        val urls = listOf(
            "https://speed.cloudflare.com/__down?bytes=12000000",
            "https://proof.ovh.net/files/10Mb.dat"
        )
        for (u in urls) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 10000
                if (c.responseCode != 200) {
                    c.disconnect()
                    continue
                }
                val buf = ByteArray(65536)
                var total = 0L
                val t0 = System.nanoTime()
                c.inputStream.use { s ->
                    while (true) {
                        val n = s.read(buf)
                        if (n < 0) break
                        total += n
                        if (System.nanoTime() - t0 > 8000000000L) break
                    }
                }
                c.disconnect()
                val sec = (System.nanoTime() - t0) / 1e9
                if (total > 100000L && sec > 0.05) return@withContext total * 8.0 / sec / 1e6
            } catch (e: Exception) {
            }
        }
        null
    }
}

object Favs {
    private const val KEY = "fav_ids"

    fun all(ctx: Context): Set<String> =
        Prefs.getString(ctx, KEY, "").split(",").filter { it.isNotEmpty() }.toSet()

    fun toggle(ctx: Context, id: String): Set<String> {
        val cur = all(ctx).toMutableSet()
        if (!cur.add(id)) cur.remove(id)
        Prefs.putString(ctx, KEY, cur.joinToString(","))
        return cur
    }
}
