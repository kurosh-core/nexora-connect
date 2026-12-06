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
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import libXray.DialerController
import libXray.LibXray

class NexoraVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.nexora.connect.START"
        const val ACTION_STOP = "com.nexora.connect.STOP"
        const val EXTRA_PROFILE = "profile_id"
        private const val CHANNEL = "nexora_vpn"
        private const val NOTIF_ID = 1001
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

    @Volatile
    private var kick = false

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
        session?.cancel()
        Thread { teardown() }.start()
        super.onDestroy()
    }

    // ---------- session ----------

    private suspend fun runSession(profileId: String) {
        VpnState.update { VpnUiState(status = VpnStatus.CONNECTING, profileId = profileId) }
        val profile = ProfileStore.load(applicationContext).firstOrNull { it.id == profileId }
        if (profile == null) {
            fail("no_profile", "")
            return
        }
        currentName = profile.name
        VpnState.update { it.copy(profileName = profile.name) }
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
        val outboundJson = outbound.toString()

        val err = startEngine(outboundJson)
        if (err != null) {
            fail(err.key, err.detail)
            return
        }
        if (!verifyAndMarkConnected()) {
            fail("no_traffic", "")
            return
        }
        registerNetCb()

        var baseDown = 0L
        var baseUp = 0L
        var lastDown = 0L
        var lastUp = 0L
        var lastT = System.nanoTime()
        var tick = 0
        var fails = 0

        while (true) {
            delay(1000)
            val s = XrayEngine.readStats(metricsPort)
            val nowT = System.nanoTime()
            if (s != null) {
                val dt = ((nowT - lastT) / 1000000000.0).coerceAtLeast(0.001)
                val dd = (s[0] - lastDown).coerceAtLeast(0L)
                val du = (s[1] - lastUp).coerceAtLeast(0L)
                lastDown = s[0]
                lastUp = s[1]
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
            tick++

            val wasKick = kick
            if (wasKick || tick % 15 == 0) {
                kick = false
                val p = TunnelProbe.measure(3)
                if (p != null) {
                    fails = 0
                    VpnState.update {
                        it.copy(pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs, pingLossPct = p.lossPct)
                    }
                } else {
                    fails++
                }
                if (p == null && (wasKick || fails >= 2)) {
                    baseDown += lastDown
                    baseUp += lastUp
                    lastDown = 0L
                    lastUp = 0L
                    if (!reconnect(outboundJson)) return
                    fails = 0
                    lastT = System.nanoTime()
                }
            }
        }
    }

    private suspend fun reconnect(outboundJson: String): Boolean {
        VpnState.update { it.copy(status = VpnStatus.RECONNECTING, downBps = 0L, upBps = 0L) }
        updateNotification(getString(R.string.nt_reconnecting))
        var attempt = 0
        while (attempt < 3) {
            attempt++
            stopEngineOnly()
            delay(1000L * attempt)
            val err = startEngine(outboundJson)
            if (err == null && verifyAndMarkConnected()) return true
        }
        fail("no_traffic", "")
        return false
    }

    private fun verifyAndMarkConnected(): Boolean {
        val m = TunnelProbe.measure(4) ?: return false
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

    private suspend fun startEngine(outboundJson: String): StartErr? {
        val dns = dnsList()

        val b = Builder()
        b.setSession(getString(R.string.app_name))
        b.setMtu(1500)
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
        // Xray takes ownership of the descriptor.
        val fd = pfd.detachFd()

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

        metricsPort = XrayEngine.freePort()
        val cfg = try {
            XrayEngine.buildConfig(outboundJson, fd, metricsPort)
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
                return StartErr("engine_failed", r.error)
            }
            up = XrayEngine.isRunning()
        }
        if (!up) {
            XrayEngine.stop()
            return StartErr("engine_failed", "not_running")
        }
        return null
    }

    private fun closeFd(fd: Int) {
        try { ParcelFileDescriptor.adoptFd(fd).close() } catch (e: Exception) { }
    }

    private fun stopEngineOnly() {
        try { XrayEngine.stop() } catch (e: Throwable) { }
        try { LibXray.resetDNS() } catch (e: Throwable) { }
    }

    private fun teardown() {
        try {
            val cb = netCb
            if (cb != null) {
                getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb)
            }
        } catch (e: Exception) {
        }
        netCb = null
        stopEngineOnly()
    }

    private fun dnsList(): List<String> {
        val ctx = applicationContext
        val mode = Prefs.getString(ctx, "dns_mode", "auto")
        if (mode == "custom") {
            val l = listOf(Prefs.getString(ctx, "dns_p", ""), Prefs.getString(ctx, "dns_s", ""))
                .filter { it.isNotEmpty() && isValidIp(it) }
            if (l.isNotEmpty()) return l
        }
        if (mode == "system") {
            try {
                val cm = getSystemService(ConnectivityManager::class.java)
                val lp = cm.getLinkProperties(cm.activeNetwork)
                val l = lp?.dnsServers?.mapNotNull { it.hostAddress }?.filter { !it.contains(":") } ?: emptyList()
                if (l.isNotEmpty()) return l.take(2)
            } catch (e: Exception) {
            }
        }
        return listOf("1.1.1.1", "8.8.8.8")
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
        session?.cancel()
        session = null
        scope.launch {
            teardown()
            VpnState.update { VpnUiState() }
            try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { }
            stopSelf()
        }
    }

    private fun fail(key: String, detail: String) {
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
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, getString(R.string.v_disconnect), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
