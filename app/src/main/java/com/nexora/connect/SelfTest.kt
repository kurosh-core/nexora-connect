package com.nexora.connect

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

// Real connectivity checks through the tunnel. Every line written to the log is a real result.
object SelfTest {

    private fun ms(t0: Long): Long = (System.nanoTime() - t0) / 1000000L

    private fun pass(name: String, t0: Long) {
        LogStore.i("PASS  " + name + " (" + ms(t0) + " ms)")
    }

    private fun fail(name: String, why: String) {
        LogStore.w("FAIL  " + name + (if (why.isNotEmpty()) ": " + why else ""))
    }

    // returns the HTTP status code, or -1 with the reason in [why]
    private fun http(url: String, why: Array<String>): Int {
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
            c.disconnect()
            code
        } catch (e: Exception) {
            why[0] = e.javaClass.simpleName
            -1
        }
    }

    suspend fun run(ctx: Context) = withContext(Dispatchers.IO) {
        LogStore.i("Connection test started")

        // 1. Does Android itself consider the VPN network usable? Google apps check this.
        try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            var found = false
            for (n in cm.allNetworks) {
                val c = cm.getNetworkCapabilities(n) ?: continue
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    found = true
                    val validated = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (validated) {
                        LogStore.i("PASS  Android marks the VPN network as validated")
                    } else {
                        fail("Android marks the VPN network as validated", "not validated, Google apps may refuse this network")
                    }
                    LogStore.i("INFO  VPN metered: " + !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
                }
            }
            if (!found) fail("VPN network present", "no VPN network was found")
        } catch (e: Exception) {
            fail("VPN network state", e.javaClass.simpleName)
        }

        // 2. DNS
        var t0 = System.nanoTime()
        val dnsOk = try {
            InetAddress.getAllByName("play.googleapis.com").isNotEmpty()
        } catch (e: Exception) {
            false
        }
        if (dnsOk) pass("DNS lookup play.googleapis.com", t0) else fail("DNS lookup play.googleapis.com", "name was not resolved")

        // 3. TCP
        t0 = System.nanoTime()
        val tcpOk = try {
            val s = Socket()
            s.connect(InetSocketAddress("play.googleapis.com", 443), 6000)
            s.close()
            true
        } catch (e: Exception) {
            false
        }
        if (tcpOk) pass("TCP connect play.googleapis.com:443", t0) else fail("TCP connect play.googleapis.com:443", "connection failed")

        // 4. HTTPS and HTTP requests (any real HTTP answer means the path works)
        val tests = listOf(
            "HTTPS www.google.com" to "https://www.google.com/generate_204",
            "HTTPS play.googleapis.com" to "https://play.googleapis.com/generate_204",
            "HTTPS www.youtube.com" to "https://www.youtube.com/generate_204",
            "HTTPS www.gstatic.com" to "https://www.gstatic.com/generate_204"
        )
        for ((name, url) in tests) {
            t0 = System.nanoTime()
            val why = arrayOf("")
            val code = http(url, why)
            if (code in 100..599) pass(name + " (HTTP " + code + ")", t0) else fail(name, why[0])
        }

        // 5. The exact plain-HTTP check Android uses to validate a network
        t0 = System.nanoTime()
        val why2 = arrayOf("")
        val code2 = http("http://connectivitycheck.gstatic.com/generate_204", why2)
        if (code2 == 204) {
            pass("Android validation URL (HTTP 204)", t0)
        } else {
            fail("Android validation URL", if (code2 > 0) "HTTP " + code2 else why2[0])
        }

        // 6. IPv6 is blocked on purpose so traffic cannot leak outside the tunnel
        LogStore.i("INFO  IPv6 is blocked by design; apps use IPv4 through the tunnel")
        LogStore.i("Connection test finished")
    }
}
