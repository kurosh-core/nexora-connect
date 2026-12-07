package com.nexora.connect

import libXray.LibXray
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class EngineResult(val ok: Boolean, val data: Any?, val error: String)

data class ProbeResult(val avgMs: Int, val minMs: Int, val maxMs: Int, val lossPct: Int)

object XrayEngine {
    private const val API_VERSION = 3

    val DOH_SERVERS = listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/dns-query")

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

    fun convertToOutbound(raw: String): Pair<JSONObject?, String> {
        val r = call("convertShareLinksToXrayJson", JSONObject().put("text", raw))
        if (!r.ok) return Pair(null, r.error)
        val d = r.data as? JSONObject ?: return Pair(null, "bad_response")
        val outs = d.optJSONArray("outbounds") ?: return Pair(null, "no_outbounds")
        if (outs.length() == 0) return Pair(null, "no_outbounds")
        return Pair(outs.getJSONObject(0), "")
    }

    fun serverAddress(outbound: JSONObject): String? {
        val s = outbound.optJSONObject("settings") ?: return null
        val node = s.optJSONArray("vnext")?.optJSONObject(0)
            ?: s.optJSONArray("servers")?.optJSONObject(0)
            ?: s
        val a = node.optString("address", "")
        return if (a.isEmpty()) null else a
    }

    fun buildConfig(
        outboundJson: String,
        tunFd: Int,
        metricsPort: Int,
        dnsServers: List<String>,
        hosts: JSONObject?,
        mtu: Int
    ): String {
        val outbound = JSONObject(outboundJson)
        outbound.put("tag", "proxy")

        val lan = JSONArray()
        for (c in LAN) lan.put(c)

        val rules = JSONArray()
            // DNS from apps is answered by the engine itself (through the tunnel).
            .put(
                JSONObject().put("type", "field")
                    .put("inboundTag", JSONArray().put("tun-in"))
                    .put("port", "53").put("network", "tcp,udp").put("outboundTag", "dns-out")
            )
            // QUIC is blocked so apps fall back to TCP quickly.
            .put(JSONObject().put("type", "field").put("network", "udp").put("port", "443").put("outboundTag", "block"))
            .put(JSONObject().put("type", "field").put("ip", lan).put("outboundTag", "direct"))
            // IPv6 is not tunneled: block it so nothing leaks and apps use IPv4.
            .put(JSONObject().put("type", "field").put("ip", JSONArray().put("::/0")).put("outboundTag", "block"))

        val dnsArr = JSONArray()
        for (d in dnsServers) dnsArr.put(d)
        val dns = JSONObject().put("servers", dnsArr).put("queryStrategy", "UseIPv4")
        if (hosts != null && hosts.length() > 0) dns.put("hosts", hosts)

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
        cfg.put("dns", dns)
        cfg.put(
            "inbounds",
            JSONArray().put(
                JSONObject()
                    .put("tag", "tun-in")
                    .put("port", 0)
                    .put("protocol", "tun")
                    .put("settings", JSONObject().put("name", "xray0").put("mtu", mtu))
            )
        )
        cfg.put(
            "outbounds",
            JSONArray()
                .put(outbound)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
                .put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))
        )
        cfg.put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
        return cfg.toString()
    }

    // Loads the native engine in the background so the first connection does not pay for it.
    fun warmUp() {
        try {
            call("xrayVersion", JSONObject())
        } catch (e: Throwable) {
        }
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
        "https://www.google.com/generate_204",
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

    // Races all check URLs at once; true as soon as ONE of them answers through the tunnel.
    fun quick(timeoutSec: Long): Boolean {
        val ex = Executors.newFixedThreadPool(URLS.size)
        return try {
            val tasks = URLS.map { u ->
                Callable<Boolean> {
                    if (request(u) >= 0) true else throw IllegalStateException("no answer")
                }
            }
            ex.invokeAny(tasks, timeoutSec, TimeUnit.SECONDS)
            true
        } catch (e: Exception) {
            false
        } finally {
            ex.shutdownNow()
        }
    }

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
