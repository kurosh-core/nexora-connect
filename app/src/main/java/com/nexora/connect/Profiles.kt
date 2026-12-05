package com.nexora.connect

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Latency(
    val minMs: Int,
    val avgMs: Int,
    val maxMs: Int,
    val lossPct: Int,
    val dnsMs: Int,
    val at: Long,
    val state: String
)

data class Geo(
    val country: String,
    val code: String,
    val flag: String,
    val region: String,
    val city: String,
    val ip: String,
    val source: String,
    val at: Long
)

data class Profile(
    val id: String,
    val name: String,
    val format: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val raw: String,
    val preferred: Boolean = false,
    val latency: Latency? = null,
    val geo: Geo? = null
)

object ProfileStore {
    private const val KEY = "profiles"

    private fun toJson(p: Profile): JSONObject {
        val o = JSONObject()
            .put("id", p.id)
            .put("name", p.name)
            .put("format", p.format)
            .put("protocol", p.protocol)
            .put("host", p.host)
            .put("port", p.port)
            .put("raw", p.raw)
            .put("preferred", p.preferred)
        val l = p.latency
        if (l != null) {
            o.put(
                "lat",
                JSONObject().put("min", l.minMs).put("avg", l.avgMs).put("max", l.maxMs)
                    .put("loss", l.lossPct).put("dns", l.dnsMs).put("at", l.at).put("state", l.state)
            )
        }
        val g = p.geo
        if (g != null) {
            o.put(
                "geo",
                JSONObject().put("country", g.country).put("code", g.code).put("flag", g.flag)
                    .put("region", g.region).put("city", g.city).put("ip", g.ip)
                    .put("source", g.source).put("at", g.at)
            )
        }
        return o
    }

    private fun fromJson(o: JSONObject): Profile {
        val lo = o.optJSONObject("lat")
        val l = if (lo == null) null else Latency(
            lo.optInt("min"), lo.optInt("avg"), lo.optInt("max"), lo.optInt("loss"),
            lo.optInt("dns"), lo.optLong("at"), lo.optString("state", "unreachable")
        )
        val go = o.optJSONObject("geo")
        val g = if (go == null) null else Geo(
            go.optString("country"), go.optString("code"), go.optString("flag"),
            go.optString("region"), go.optString("city"), go.optString("ip"),
            go.optString("source"), go.optLong("at")
        )
        return Profile(
            o.getString("id"), o.optString("name"), o.optString("format"),
            o.optString("protocol"), o.optString("host"), o.optInt("port"),
            o.getString("raw"), o.optBoolean("preferred"), l, g
        )
    }

    @Volatile
    private var cache: List<Profile>? = null

    @Synchronized
    fun load(ctx: Context): List<Profile> {
        val c = cache
        if (c != null) return c
        val r = loadDisk(ctx)
        cache = r
        return r
    }

    private fun loadDisk(ctx: Context): List<Profile> {
        val s = SecureStore.load(ctx, KEY) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(ctx: Context, list: List<Profile>) {
        val a = JSONArray()
        list.forEach { a.put(toJson(it)) }
        SecureStore.save(ctx, KEY, a.toString())
        cache = list
    }

    fun addAll(ctx: Context, items: List<Profile>): List<String> {
        val cur = load(ctx).toMutableList()
        val added = ArrayList<String>()
        for (p in items) {
            if (cur.none { it.raw == p.raw }) {
                cur.add(p)
                added.add(p.id)
            }
        }
        if (cur.isNotEmpty() && cur.none { it.preferred }) {
            cur[0] = cur[0].copy(preferred = true)
        }
        save(ctx, cur)
        return added
    }

    fun update(ctx: Context, id: String, f: (Profile) -> Profile) {
        save(ctx, load(ctx).map { if (it.id == id) f(it) else it })
    }

    fun delete(ctx: Context, id: String) {
        val cur = load(ctx).filter { it.id != id }.toMutableList()
        if (cur.isNotEmpty() && cur.none { it.preferred }) {
            cur[0] = cur[0].copy(preferred = true)
        }
        save(ctx, cur)
    }

    fun setPreferred(ctx: Context, id: String) {
        save(ctx, load(ctx).map { it.copy(preferred = it.id == id) })
    }

    fun move(ctx: Context, id: String, delta: Int) {
        val cur = load(ctx).toMutableList()
        val i = cur.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j < 0 || j >= cur.size) return
        val t = cur[i]
        cur[i] = cur[j]
        cur[j] = t
        save(ctx, cur)
    }

    fun preferred(ctx: Context): Profile? = load(ctx).firstOrNull { it.preferred }
}
