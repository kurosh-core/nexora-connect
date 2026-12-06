package com.nexora.connect

import libXray.LibXray
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

class EngineResult(val ok: Boolean, val data: Any?, val error: String)

data class ProbeResult(val avgMs: Int, val minMs: Int, val maxMs: Int, val lossPct: Int)

object XrayEngine {
    private const val API_VERSION = 3

    private val LAN = listOf(
        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
        "169.254.0.0/16", "fc00::/7", "fe80::/10"
    )

    fun call(method: String, payload: JSONObject): EngineResult {
        return try {
            val req = JSONObject()
                .put("apiVersion", API_VERSION)
                .put("method", method)
                .put("payload", payload)
            val resp = JSONObject(LibXray.invoke(req.toString()))
            val data: Any? = if (resp.isNull("data")) null else resp.get("data")
            val err = if (resp.isNull("error")) "" else resp.getString("error")
            EngineResult(resp.optBoolean("success", false), data, err)
        } catch (e: Throwable) {
            EngineResult(false, null, e.javaClass.simpleName)
        }
    }

    // Converts a share link (or Xray JSON) into the first Xray outbound.
    fun convertToOutbound(raw: String): Pair<JSONObject?, String> {
        val r = call("convertShareLinksToXrayJson", JSONObject().put("text", raw))
        if (!r.ok) return Pair(null, r.error)
        val d = r.data as? JSONObject ?: return Pair(null, "bad_response")
        val outs = d.optJSONArray("outbounds") ?: return Pair(null, "no_outbounds")
        if (outs.length() == 0) return Pair(null, "no_outbounds")
        return Pair(outs.getJSONObject(0), "")
    }

    fun buildConfig(outboundJson: String, tunFd: Int, metricsPort: Int): String {
        val outbound = JSONObject(outboundJson)
        outbound.put("tag", "proxy")

        val lan = JSONArray()
        for (c in LAN) lan.put(c)
        val rules = JSONArray()
            .put(JSONObject().put("type", "field").put("ip", lan).put("outboundTag", "direct"))
            .put(JSONObject().put("type", "field").put("ip", JSONArray().put("::/0")).put("outboundTag", "block"))

        val cfg = JSONObject()
        cfg.put("log", JSONObject().put("loglevel", "warning").put("access", "none"))
        cfg.put("env", JSONObject().put("xray.tun.fd", tunFd.toString()))
        cfg.put("stats", JSONObject())
        cfg.put(
            "policy",
            JSONObject().put(
                "system",
                JSONObject()
                    .put("statsOutboundUplink", true)
                    .put("statsOutboundDownlink", true)
                    .put("statsInboundUplink", true)
                    .put("statsInboundDownlink", true)
            )
        )
        cfg.put("metrics", JSONObject().put("listen", "127.0.0.1:" + metricsPort))
        cfg.put(
            "inbounds",
            JSONArray().put(
                JSONObject()
                    .put("tag", "tun-in")
                    .put("port", 0)
                    .put("protocol", "tun")
                    .put("settings", JSONObject().put("name", "xray0").put("mtu", 1500))
            )
        )
        cfg.put(
            "outbounds",
            JSONArray()
                .put(outbound)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        )
        cfg.put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
        return cfg.toString()
    }

    fun run(configJson: String): EngineResult = call("runXray", JSONObject().put("xrayJson", configJson))

    fun stop(): EngineResult = call("stopXray", JSONObject())

    fun isRunning(): Boolean {
        val r = call("getXrayState", JSONObject())
        val d = r.data as? JSONObject
        return r.ok && d != null && d.optBoolean("running", false)
    }

    fun freePort(): Int = try {
        ServerSocket(0).use { it.localPort }
    } catch (e: Exception) {
        49227
    }

    // Returns [downloadBytes, uploadBytes] of the "proxy" outbound, or null if not available yet.
    fun readStats(port: Int): LongArray? {
        return try {
            val c = URL("http://127.0.0.1:" + port + "/debug/vars").openConnection() as HttpURLConnection
            c.connectTimeout = 1500
            c.readTimeout = 1500
            val text = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            val st = JSONObject(text).optJSONObject("stats") ?: return null
            val o = st.optJSONObject("outbound")?.optJSONObject("proxy") ?: return null
            longArrayOf(o.optLong("downlink", 0L), o.optLong("uplink", 0L))
        } catch (e: Exception) {
            null
        }
    }
}

// Real HTTPS requests made by this app. While the VPN is up they go through the tunnel.
object TunnelProbe {
    private val URLS = listOf(
        "https://www.gstatic.com/generate_204",
        "https://cp.cloudflare.com/generate_204"
    )

    private fun request(url: String): Int {
        val t0 = System.nanoTime()
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "NEXORA-Connect")
            val code = c.responseCode
            try {
                c.inputStream.close()
            } catch (e: Exception) {
                try { c.errorStream?.close() } catch (e2: Exception) { }
            }
            if (code in 200..399) maxOf(1, ((System.nanoTime() - t0) / 1000000L).toInt()) else -1
        } catch (e: Exception) {
            -1
        }
    }

    // First request proves traffic passes (and warms the connection). The next ones are timed.
    fun measure(samples: Int): ProbeResult? {
        var url: String? = null
        for (u in URLS) {
            if (request(u) >= 0) {
                url = u
                break
            }
        }
        if (url == null) return null
        val times = ArrayList<Int>()
        var failed = 0
        for (i in 0 until samples) {
            val t = request(url)
            if (t >= 0) times.add(t) else failed++
        }
        if (times.isEmpty()) return null
        return ProbeResult(times.sum() / times.size, times.min(), times.max(), failed * 100 / samples)
    }
}
