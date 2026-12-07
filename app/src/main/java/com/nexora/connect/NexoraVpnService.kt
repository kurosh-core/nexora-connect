package com.nexora.connect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import libXray.DialerController
import libXray.LibXray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress

class NexoraVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.nexora.connect.START"
        const val ACTION_STOP = "com.nexora.connect.STOP"
        const val EXTRA_PROFILE = "profile_id"
        private const val CHANNEL = "nexora_vpn"
        private const val NOTIF_ID = 1001
        private const val MTU = 1400
    }

    private class Protector(private val svc: VpnService) : DialerController {
        override fun protectFd(fd: Long): Boolean {
            return try {
                svc.protect(fd.toInt())
            } catch (e: Exception) {
                false
            }
        }
    }

    private class StartErr(val key: String, val detail: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var session: Job? = null
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var protector: Protector? = null
    private var tunPfd: ParcelFileDescriptor? = null
    private var hosts: JSONObject? = null
    private var pendDown = 0L
    private var pendUp = 0L

    @Volatile
    private var kick = false

    @Volatile
    private var stopping = false

    @Volatile
    private var tornDown = false

    @Volatile
    private var metricsPort = 0

    @Volatile
    private var currentName = ""

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSession()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                stopping = false
                tornDown = false
                val id = intent?.getStringExtra(EXTRA_PROFILE) ?: ""
                startForegroundSafe(getString(R.string.nt_connecting))
                session?.cancel()
                session = scope.launch {
                    try {
                        runSession(id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        fail("other", e.javaClass.simpleName)
                    }
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        LogStore.w("VPN permission was revoked")
        stopping = true
        VpnState.update { VpnUiState(status = VpnStatus.ERROR, errorKey = "revoked") }
        session?.cancel()
        scope.launch {
            teardown()
            try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        stopping = true
        session?.cancel()
        Thread {
            teardown()
            VpnState.update { if (it.status == VpnStatus.ERROR) it else VpnUiState() }
            LogStore.i("Service stopped")
        }.start()
        super.onDestroy()
    }

    // ---------- session ----------

    private suspend fun runSession(profileId: String) {
        VpnState.update { VpnUiState(status = VpnStatus.CONNECTING, profileId = profileId) }
        LogStore.i("Connecting")
        val profile = ProfileStore.load(applicationContext).firstOrNull { it.id == profileId }
        if (profile == null) {
            fail("no_profile", "")
            return
        }
        currentName = profile.name
        VpnState.update { it.copy(profileName = profile.name) }
        LogStore.i("Configuration selected: " + profile.protocol.uppercase())
        if (profile.format == "singbox-json") {
            fail("unsupported_singbox", "")
            return
        }

        val conv = XrayEngine.convertToOutbound(profile.raw)
        val outbound = conv.first
        if (outbound == null) {
            fail(if (profile.protocol == "vmess") "vmess_legacy" else "convert_failed", conv.second)
            return
        }
        LogStore.i("Configuration validated")
        val outboundJson = outbound.toString()
        hosts = resolveHosts(outbound)

        LogStore.i("Engine starting")
        val err = startEngine(outboundJson)
        if (err != null) {
            fail(err.key, err.detail)
            return
        }
        if (!verifyAndMarkConnected()) {
            if (!stopping) fail("no_traffic", "")
            return
        }
        LogStore.i("Tunnel established and traffic verified")
        registerNetCb()

        var baseDown = 0L
        var baseUp = 0L
        var lastDown = 0L
        var lastUp = 0L
        var lastT = System.nanoTime()
        var lastProbeAt = SystemClock.elapsedRealtime()
        var lastFlush = lastProbeAt
        var downAtProbe = 0L
        var fails = 0

        while (true) {
            delay(if (AppVisibility.visible) 1000L else 5000L)
            if (stopping) return
            val s = XrayEngine.readStats(metricsPort)
            val nowT = System.nanoTime()
            if (s != null) {
                val dt = ((nowT - lastT) / 1000000000.0).coerceAtLeast(0.001)
                val dd = (s[0] - lastDown).coerceAtLeast(0L)
                val du = (s[1] - lastUp).coerceAtLeast(0L)
                lastDown = s[0]
                lastUp = s[1]
                addPending(dd, du)
                val totalDown = baseDown + s[0]
                val totalUp = baseUp + s[1]
                VpnState.update {
                    it.copy(
                        downBytes = totalDown,
                        upBytes = totalUp,
                        downBps = (dd / dt).toLong(),
                        upBps = (du / dt).toLong()
                    )
                }
            }
            lastT = nowT

            val nowMs = SystemClock.elapsedRealtime()
            if (nowMs - lastFlush >= 15000L) {
                flushTraffic()
                lastFlush = nowMs
            }

            val wasKick = kick
            if (wasKick || nowMs - lastProbeAt >= 30000L) {
                kick = false
                lastProbeAt = nowMs
                val flowing = lastDown > downAtProbe
                downAtProbe = lastDown
                if (flowing && !wasKick) {
                    fails = 0
                } else {
                    val p = TunnelProbe.measure(2)
                    if (p != null) {
                        fails = 0
                        VpnState.update {
                            it.copy(pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs, pingLossPct = p.lossPct)
                        }
                    } else {
                        fails++
                        LogStore.w("Connectivity check failed (" + fails + ")")
                        if (wasKick || fails >= 3) {
                            if (!Prefs.getBool(applicationContext, "auto_reconnect", true)) {
                                fail("no_traffic", "")
                                return
                            }
                            baseDown += lastDown
                            baseUp += lastUp
                            lastDown = 0L
                            lastUp = 0L
                            downAtProbe = 0L
                            if (!reconnect(outboundJson)) return
                            fails = 0
                            lastT = System.nanoTime()
                            lastProbeAt = SystemClock.elapsedRealtime()
                        }
                    }
                }
            }
        }
    }

    private suspend fun reconnect(outboundJson: String): Boolean {
        LogStore.w("Reconnection started")
        VpnState.update { it.copy(status = VpnStatus.RECONNECTING, downBps = 0L, upBps = 0L) }
        updateNotification(getString(R.string.nt_reconnecting))
        var attempt = 0
        while (attempt < 3) {
            if (stopping) return false
            attempt++
            stopEngineOnly()
            delay(1000L * attempt)
            if (stopping) return false
            val err = startEngine(outboundJson)
            if (err == null && verifyAndMarkConnected()) {
                LogStore.i("Reconnected")
                return true
            }
            LogStore.w("Reconnect attempt " + attempt + " failed")
        }
        if (!stopping) fail("no_traffic", "")
        return false
    }

    private fun verifyAndMarkConnected(): Boolean {
        val m = TunnelProbe.measure(4) ?: return false
        if (stopping) return false
        VpnState.update {
            it.copy(
                status = VpnStatus.CONNECTED,
                connectedAt = if (it.connectedAt == 0L) System.currentTimeMillis() else it.connectedAt,
                pingMs = m.avgMs,
                pingMinMs = m.minMs,
                pingMaxMs = m.maxMs,
                pingLossPct = m.lossPct,
                errorKey = "",
                errorDetail = ""
            )
        }
        updateNotification(getString(R.string.nt_connected, currentName))
        return true
    }

    // ---------- engine ----------

    private fun resolveHosts(outbound: JSONObject): JSONObject? {
        val addr = XrayEngine.serverAddress(outbound) ?: return null
        if (addr.contains(":") || Regex("^[0-9.]+$").matches(addr)) return null
        return try {
            val ip = InetAddress.getAllByName(addr).firstOrNull { it is Inet4Address }?.hostAddress
            if (ip == null) null else JSONObject().put(addr, ip)
        } catch (e: Exception) {
            LogStore.w("Server name could not be resolved before connecting")
            null
        }
    }

    private suspend fun startEngine(outboundJson: String): StartErr? {
        val dns = dnsList()

        val b = Builder()
        b.setSession(getString(R.string.app_name))
        b.setMtu(MTU)
        b.addAddress("172.19.0.1", 30)
        b.addRoute("0.0.0.0", 0)
        try {
            b.addAddress("fdfe:dcba:9876::1", 126)
            b.addRoute("::", 0)
        } catch (e: Exception) {
        }
        for (d in dns) {
            try { b.addDnsServer(d) } catch (e: Exception) { }
        }
        val pfd: ParcelFileDescriptor? = try {
            b.establish()
        } catch (e: Exception) {
            null
        }
        if (pfd == null) return StartErr("tun_failed", "")
        // We keep our own reference so we can always close the interface; Xray gets a duplicate.
        val old = tunPfd
        tunPfd = pfd
        try { old?.close() } catch (e: Exception) { }
        val dup: ParcelFileDescriptor? = try {
            ParcelFileDescriptor.dup(pfd.fileDescriptor)
        } catch (e: Exception) {
            null
        }
        if (dup == null) {
            closeTun()
            return StartErr("tun_failed", "dup")
        }
        val fd = dup.detachFd()
        LogStore.i("TUN interface created")

        val pr = protector ?: Protector(this).also { protector = it }
        try {
            LibXray.registerDialerController(pr)
            LibXray.registerListenerController(pr)
        } catch (e: Throwable) {
            closeFd(fd)
            return StartErr("engine_failed", e.javaClass.simpleName)
        }
        try {
            LibXray.setDNS(pr, dnsEndpoint(dns.first()))
        } catch (e: Throwable) {
        }
        LogStore.i("DNS initialized (" + Prefs.getString(applicationContext, "dns_mode", "auto") + ")")

        metricsPort = XrayEngine.freePort()
        val cfg = try {
            XrayEngine.buildConfig(outboundJson, fd, metricsPort, xrayDnsList(), hosts, MTU)
        } catch (e: Exception) {
            closeFd(fd)
            return StartErr("convert_failed", "config")
        }

        val job = scope.async { XrayEngine.run(cfg) }
        var up = false
        for (i in 0 until 40) {
            if (job.isCompleted) break
            if (XrayEngine.isRunning()) {
                up = true
                break
            }
            delay(200)
        }
        if (job.isCompleted) {
            val r = job.await()
            if (!r.ok) {
                closeFd(fd)
                LogStore.e("Engine error: " + r.error)
                return StartErr("engine_failed", r.error)
            }
            up = XrayEngine.isRunning()
        }
        if (!up) {
            XrayEngine.stop()
            LogStore.e("Engine did not start")
            return StartErr("engine_failed", "not_running")
        }
        return null
    }

    private fun closeFd(fd: Int) {
        try { ParcelFileDescriptor.adoptFd(fd).close() } catch (e: Exception) { }
        closeTun()
    }

    private fun closeTun() {
        try { tunPfd?.close() } catch (e: Exception) { }
        tunPfd = null
    }

    private fun stopEngineOnly() {
        val t = Thread {
            try {
                val r = XrayEngine.stop()
                if (!r.ok) LogStore.w("Engine stop reported: " + r.error)
            } catch (e: Throwable) {
            }
        }
        t.start()
        t.join(6000)
        if (t.isAlive) LogStore.e("Engine shutdown timed out")
        try { LibXray.resetDNS() } catch (e: Throwable) { }
    }

    private fun teardown() {
        if (tornDown) return
        tornDown = true
        flushTraffic()
        try {
            val cb = netCb
            if (cb != null) {
                getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb)
            }
        } catch (e: Exception) {
        }
        netCb = null
        stopEngineOnly()
        closeTun()
        LogStore.i("Engine stopped and TUN closed")
    }

    @Synchronized
    private fun addPending(d: Long, u: Long) {
        pendDown += d
        pendUp += u
    }

    @Synchronized
    private fun flushTraffic() {
        if (pendDown > 0L || pendUp > 0L) {
            TrafficStore.add(applicationContext, pendDown, pendUp)
            pendDown = 0L
            pendUp = 0L
        }
    }

    // Addresses advertised to apps by the VPN interface (all DNS from apps is answered by the engine).
    private fun dnsList(): List<String> {
        val ctx = applicationContext
        val mode = Prefs.getString(ctx, "dns_mode", "auto")
        if (mode == "custom") {
            val l = listOf(Prefs.getString(ctx, "dns_p", ""), Prefs.getString(ctx, "dns_s", ""))
                .filter { it.isNotEmpty() && isValidIp(it) }
            if (l.isNotEmpty()) return l
        }
        if (mode == "system") {
            val l = systemDns()
            if (l.isNotEmpty()) return l
        }
        return listOf("1.1.1.1", "8.8.8.8")
    }

    // Upstream DNS used by the engine itself. Automatic mode uses DNS-over-HTTPS through the tunnel.
    private fun xrayDnsList(): List<String> {
        val ctx = applicationContext
        val mode = Prefs.getString(ctx, "dns_mode", "auto")
        if (mode == "custom") {
            val l = listOf(Prefs.getString(ctx, "dns_p", ""), Prefs.getString(ctx, "dns_s", ""))
                .filter { it.isNotEmpty() && isValidIp(it) }
            if (l.isNotEmpty()) return l
        }
        if (mode == "system") {
            val l = systemDns()
            if (l.isNotEmpty()) return l
        }
        return XrayEngine.DOH_SERVERS
    }

    private fun systemDns(): List<String> {
        return try {
            val cm = getSystemService(ConnectivityManager::class.java)
            val lp = cm.getLinkProperties(cm.activeNetwork)
            lp?.dnsServers?.mapNotNull { it.hostAddress }?.filter { !it.contains(":") }?.take(2) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun dnsEndpoint(ip: String): String =
        if (ip.contains(":")) "[" + ip + "]:53" else ip + ":53"

    private fun registerNetCb() {
        try {
            val cm = getSystemService(ConnectivityManager::class.java)
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    kick = true
                }

                override fun onLost(network: Network) {
                    LogStore.w("Network connection lost")
                    kick = true
                }
            }
            cm.registerNetworkCallback(req, cb)
            netCb = cb
        } catch (e: Exception) {
        }
    }

    // ---------- stop / fail ----------

    private fun stopSession() {
        if (stopping) return
        stopping = true
        LogStore.i("Disconnect requested")
        VpnState.update { it.copy(status = VpnStatus.DISCONNECTING, downBps = 0L, upBps = 0L) }
        session?.cancel()
        session = null
        scope.launch {
            try {
                teardown()
            } finally {
                try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
                stopSelf()
            }
        }
    }

    private fun fail(key: String, detail: String) {
        if (stopping) return
        stopping = true
        LogStore.e("Failure: " + key + (if (detail.isNotEmpty()) " (" + detail + ")" else ""))
        VpnState.update {
            it.copy(
                status = VpnStatus.ERROR,
                errorKey = key,
                errorDetail = detail.take(200),
                downBps = 0L,
                upBps = 0L
            )
        }
        teardown()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
        stopSelf()
    }

    // ---------- notification ----------

    private fun startForegroundSafe(text: String) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW)
                getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            }
            startForeground(NOTIF_ID, buildNotification(text))
        } catch (e: Exception) {
            // The VPN still works without the notification.
        }
    }

    private fun updateNotification(text: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
        } catch (e: Exception) {
        }
    }

    private fun buildNotification(text: String): Notification {
        val stop = PendingIntent.getService(
            this, 0,
            Intent(this, NexoraVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_n)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, getString(R.string.v_disconnect), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
