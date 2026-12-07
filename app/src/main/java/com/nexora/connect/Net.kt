package com.nexora.connect

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL

object Net {
    const val GEO_SOURCE = "ipwho.is"
    private const val MAX_SUB = 2000000

    suspend fun fetchSubscription(url: String): Pair<String?, String> = withContext(Dispatchers.IO) {
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10000
                c.readTimeout = 15000
                c.setRequestProperty("User-Agent", "NEXORA-Connect")
                val code = c.responseCode
                if (code !in 200..299) return@withContext Pair(null, "cf_err_sub_status")
                val sb = StringBuilder()
                c.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(8192)
                    var n = r.read(buf)
                    while (n >= 0) {
                        sb.append(buf, 0, n)
                        if (sb.length > MAX_SUB) break
                        n = r.read(buf)
                    }
                }
                if (sb.length > MAX_SUB) Pair(null, "cf_err_sub_big") else Pair(sb.toString(), "")
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            Pair(null, "cf_err_sub_network")
        }
    }

    // Direct TCP connect time to the server. This is NOT a tunnel latency and NOT an ICMP ping.
    suspend fun measure(host: String, port: Int, samples: Int = 5): Latency = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        val addr = try {
            InetAddress.getByName(host)
        } catch (e: Exception) {
            return@withContext Latency(0, 0, 0, 100, 0, System.currentTimeMillis(), "unreachable")
        }
        val dnsMs = ((System.nanoTime() - t0) / 1000000L).toInt()
        val times = ArrayList<Int>()
        var timeouts = 0
        for (i in 0 until samples) {
            val s = Socket()
            try {
                val st = System.nanoTime()
                s.connect(InetSocketAddress(addr, port), 3000)
                val ms = ((System.nanoTime() - st + 500000L) / 1000000L).toInt()
                times.add(if (ms < 1) 1 else ms)
            } catch (e: SocketTimeoutException) {
                timeouts++
            } catch (e: Exception) {
                // refused / unreachable
            } finally {
                try { s.close() } catch (e: Exception) { }
            }
            if (!isActive) break
            delay(100)
        }
        val now = System.currentTimeMillis()
        if (times.isEmpty()) {
            val st = if (timeouts == samples) "timeout" else "unreachable"
            Latency(0, 0, 0, 100, dnsMs, now, st)
        } else {
            val loss = (samples - times.size) * 100 / samples
            Latency(times.min(), times.sum() / times.size, times.max(), loss, dnsMs, now, "ok")
        }
    }

    private fun getJson(url: String): JSONObject? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 6000
                c.readTimeout = 8000
                c.setRequestProperty("User-Agent", "NEXORA-Connect")
                if (c.responseCode != 200) return null
                JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    // ip = "" asks about the caller (the VPN exit when connected).
    private fun ipwho(ip: String): Geo? {
        val j = getJson("https://ipwho.is/" + ip) ?: return null
        if (!j.optBoolean("success", false)) return null
        fun s(k: String): String = if (j.isNull(k)) "" else j.getString(k)
        val country = s("country")
        if (country.isBlank()) return null
        val flag = j.optJSONObject("flag")?.optString("emoji", "") ?: ""
        return Geo(country, s("country_code"), flag, s("region"), s("city"), s("ip").ifEmpty { ip }, "ipwho.is", System.currentTimeMillis())
    }

    // Backup service: country only.
    private fun countryIs(ip: String): Geo? {
        val j = getJson("https://api.country.is/" + ip) ?: return null
        val code = if (j.isNull("country")) "" else j.getString("country")
        if (code.length != 2) return null
        val name = java.util.Locale("", code).getDisplayCountry(java.util.Locale.getDefault())
        val rip = if (j.isNull("ip")) ip else j.getString("ip")
        return Geo(if (name.isBlank()) code else name, code, flagEmoji(code), "", "", rip, "country.is", System.currentTimeMillis())
    }

    // The public IP the internet sees for this phone (the VPN exit while connected).
    suspend fun exitInfo(): Geo? = withContext(Dispatchers.IO) {
        ipwho("") ?: countryIs("")
    }

    // Country of the SERVER endpoint (not the user). Only the server IP is sent, over HTTPS.
    suspend fun geolocate(host: String): Geo? = withContext(Dispatchers.IO) {
        val ip = try {
            InetAddress.getByName(host).hostAddress
        } catch (e: Exception) {
            null
        }
        if (ip == null) null else (ipwho(ip) ?: countryIs(ip))
    }

    // Real download test through whatever network is active (the tunnel when connected). Result in Mbit/s.
    suspend fun downloadSpeedMbps(): Double? = withContext(Dispatchers.IO) {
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
