package com.nexora.connect

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class UpdateInfo(
    val status: String,
    val msgFa: String,
    val msgEn: String,
    val latestName: String,
    val apkUrl: String,
    val notes: String,
    val annId: Int,
    val annTitleFa: String,
    val annTitleEn: String,
    val annBodyFa: String,
    val annBodyEn: String
)

// Talks to the NEXORA Control Center. Anonymous: a random install ID, app version and Android version only.
object Control {
    // bumped after every successful check so the Home screen can show a new-version button right away
    var tick by mutableIntStateOf(0)

    fun enabled(): Boolean = ControlConfig.BASE_URL.startsWith("https://")

    // (versionName, downloadUrl) when the panel has a newer build than the one installed, otherwise null.
    fun updateOffer(ctx: Context): Pair<String, String>? {
        val latest = Prefs.getString(ctx, "ctl_latest_code", "0").toIntOrNull() ?: 0
        val url = Prefs.getString(ctx, "ctl_latest_url", "")
        val name = Prefs.getString(ctx, "ctl_latest_name", "")
        return if (latest > versionCode(ctx) && url.startsWith("https://")) Pair(name, url) else null
    }

    private fun installId(ctx: Context): String {
        var id = Prefs.getString(ctx, "install_id", "")
        if (id.length < 16) {
            id = UUID.randomUUID().toString()
            Prefs.putString(ctx, "install_id", id)
        }
        return id
    }

    @Suppress("DEPRECATION")
    private fun versionCode(ctx: Context): Int {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    }

    private fun versionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    data class SubscriptionState(val linked: Boolean, val active: Boolean, val planName: String, val expiresAt: Long)

    suspend fun linkTelegramAccount(ctx: Context, code: String): Boolean = withContext(Dispatchers.IO) {
        if (!enabled() || !code.matches(Regex("\\d{6}"))) return@withContext false
        try {
            val model = android.os.Build.MODEL.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(24)
            val payload = JSONObject().put("id", model + "--" + installId(ctx).takeLast(12)).put("code", code).toString()
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/account/link").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 8000; c.readTimeout = 8000; c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (c.responseCode != 200) { c.disconnect(); return@withContext false }
            val result = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            c.disconnect()
            val token = result.optString("token", "")
            if (token.length != 64) return@withContext false
            SecureStore.save(ctx, "account_token", token)
            SecureStore.save(ctx, "activation_code", result.optString("activationCode", ""))
            true
        } catch (_: Exception) { false }
    }

    suspend fun subscriptionState(ctx: Context): SubscriptionState? = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "account_token") ?: return@withContext null
        try {
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/account/subscription").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode != 200) { c.disconnect(); return@withContext null }
            val result = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            c.disconnect()
            val sub = result.optJSONObject("subscription")
            SubscriptionState(result.optBoolean("linked"), result.optBoolean("active"), sub?.optString("planName", "") ?: "", sub?.optLong("expiresAt", 0L) ?: 0L)
        } catch (_: Exception) { null }
    }

    data class StoreState(val plans: List<String>, val orders: List<String>, val botUrl: String)

    suspend fun storeState(ctx: Context, en: Boolean): StoreState? = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "account_token") ?: return@withContext null
        try {
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/account/store").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode != 200) { c.disconnect(); return@withContext null }
            val r = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            c.disconnect()
            val toman = if (en) "Toman" else "تومان"
            val days = if (en) "days" else "روز"
            fun rows(key: String, line: (JSONObject) -> String): List<String> {
                val a = r.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).map { line(a.getJSONObject(it)) }
            }
            StoreState(
                rows("plans") { "${it.optString("name")} • ${it.optInt("days")} $days • ${it.optLong("price")} $toman" },
                rows("orders") {
                    val s = when (it.optString("status")) {
                        "approved" -> if (en) "Approved" else "تأیید شده"
                        "rejected" -> if (en) "Rejected" else "رد شده"
                        "review" -> if (en) "In review" else "در حال بررسی"
                        else -> if (en) "Awaiting payment" else "منتظر پرداخت"
                    }
                    "${it.optString("id")} • ${it.optString("plan")} • $s"
                },
                r.optString("botUrl", "")
            )
        } catch (_: Exception) { null }
    }

    // Returns the test server link, or null when this account is not allowed to connect.
    suspend fun testNode(ctx: Context): String? = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "account_token") ?: return@withContext null
        try {
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/connection/config").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode != 200) { c.disconnect(); return@withContext null }
            val link = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("link", "")
            c.disconnect()
            link.ifBlank { null }
        } catch (_: Exception) { null }
    }

    // Registers this device with the 15-character code. Returns null on success, else the server error.
    suspend fun activateDevice(ctx: Context, code: String): String? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("id", installId(ctx)).put("code", code).toString()
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/account/activate").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 8000; c.readTimeout = 8000; c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val ok = c.responseCode == 200
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
            c.disconnect()
            val r = JSONObject(text)
            val token = r.optString("token", "")
            if (ok && token.length == 64) { SecureStore.save(ctx, "account_token", token); null }
            else r.optString("error", "failed")
        } catch (_: Exception) { "network" }
    }

    /** All servers this account may use; empty when the panel cannot be reached. */
    suspend fun testNodes(ctx: Context): List<String> = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "account_token") ?: return@withContext emptyList<String>()
        try {
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/connection/config").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Authorization", "Bearer $token")
            if (c.responseCode != 200) { c.disconnect(); return@withContext emptyList<String>() }
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            c.disconnect()
            val a = json.optJSONArray("links")
            if (a == null) listOf(json.optString("link")).filter { it.isNotBlank() } else (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList<String>() }
    }

    fun unlinkTelegramAccount(ctx: Context) {
        val token = SecureStore.load(ctx, "account_token") ?: return
        Thread {
            try {
                val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/account/unlink").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.connectTimeout = 5000; c.readTimeout = 5000
                c.setRequestProperty("Authorization", "Bearer $token")
                c.doOutput = true; c.setRequestProperty("content-type", "application/json"); c.outputStream.use { it.write("{}".toByteArray()) }
                c.responseCode; c.disconnect()
            } catch (_: Exception) {}
        }.start()
        SecureStore.clear(ctx, "account_token")
        SecureStore.clear(ctx, "activation_code")
    }

    // Returns null when the server cannot be reached: the app then keeps working (fail-open).
    suspend fun check(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!enabled()) return@withContext null
        try {
            val q = "?vc=" + versionCode(ctx) + "&vn=" + java.net.URLEncoder.encode(versionName(ctx), "UTF-8") +
                "&sdk=" + Build.VERSION.SDK_INT + "&id=" + installId(ctx)
            val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/app/check" + q).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 8000
            if (c.responseCode != 200) {
                c.disconnect()
                return@withContext null
            }
            val text = c.inputStream.bufferedReader().use { r ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var n = r.read(buf)
                while (n >= 0) {
                    sb.append(buf, 0, n)
                    if (sb.length > 65536) break
                    n = r.read(buf)
                }
                sb.toString()
            }
            c.disconnect()
            val j = JSONObject(text)
            val links = j.optJSONObject("links")
            val brand = j.optJSONObject("brand")
            Prefs.putString(ctx, "ctl_telegram", links?.optString("telegram", "") ?: "")
            Prefs.putString(ctx, "ctl_support", links?.optString("support", "") ?: "")
            Prefs.putString(ctx, "ctl_website", links?.optString("website", "") ?: "")
            Prefs.putString(ctx, "ctl_brand", brand?.optString("text", "") ?: "")
            val msg = j.optJSONObject("message")
            val latest = j.optJSONObject("latest")
            Prefs.putString(ctx, "ctl_latest_code", (latest?.optInt("versionCode", 0) ?: 0).toString())
            Prefs.putString(ctx, "ctl_latest_name", latest?.optString("versionName", "") ?: "")
            Prefs.putString(ctx, "ctl_latest_url", latest?.optString("apkUrl", "") ?: "")
            tick += 1
            val anns = j.optJSONArray("announcements")
            val a = if (anns != null && anns.length() > 0) anns.optJSONObject(0) else null
            val at = a?.optJSONObject("title")
            val ab = a?.optJSONObject("body")
            UpdateInfo(
                status = j.optString("status", "ok"),
                msgFa = msg?.optString("fa", "") ?: "",
                msgEn = msg?.optString("en", "") ?: "",
                latestName = latest?.optString("versionName", "") ?: "",
                apkUrl = latest?.optString("apkUrl", "") ?: "",
                notes = latest?.optString("notes", "") ?: "",
                annId = a?.optInt("id", 0) ?: 0,
                annTitleFa = at?.optString("fa", "") ?: "",
                annTitleEn = at?.optString("en", "") ?: "",
                annBodyFa = ab?.optString("fa", "") ?: "",
                annBodyEn = ab?.optString("en", "") ?: ""
            )
        } catch (e: Exception) {
            null
        }
    }

    // Values the admin sets in the panel (settings page). Safe fallbacks when the panel was never reached.
    fun telegramUrl(ctx: Context): String {
        val v = Prefs.getString(ctx, "ctl_telegram", "")
        return if (v.startsWith("https://")) v else TELEGRAM_URL
    }

    fun brandText(ctx: Context): String {
        val v = Prefs.getString(ctx, "ctl_brand", "").trim()
        return if (v.isNotEmpty() && v.length <= 24) v else "NEXORA"
    }

    // Sends a user message to the panel's Support page. Only the anonymous install ID and version go with it.
    fun sendFeedback(ctx: Context, message: String, onDone: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            var ok = false
            try {
                if (enabled()) {
                    val body = JSONObject()
                        .put("id", installId(app)).put("vc", versionCode(app)).put("kind", "bug")
                        .put("message", message.take(1000)).toString()
                    val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/feedback").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"
                    c.connectTimeout = 8000
                    c.readTimeout = 8000
                    c.doOutput = true
                    c.setRequestProperty("content-type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    ok = c.responseCode == 200
                    c.disconnect()
                }
            } catch (e: Exception) {
                ok = false
            }
            Handler(Looper.getMainLooper()).post { onDone(ok) }
        }.start()
    }

    // Fire-and-forget usage event. Switch off with the "telemetry" preference.
    fun event(ctx: Context, type: String, detail: String) {
        if (!enabled() || !Prefs.getBool(ctx, "telemetry", true)) return
        val app = ctx.applicationContext
        Thread {
            try {
                val body = JSONObject()
                    .put("id", installId(app)).put("vc", versionCode(app)).put("type", type)
                    .put("detail", detail.take(60)).toString()
                val c = URL(ControlConfig.BASE_URL.trimEnd('/') + "/api/v1/telemetry").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 6000
                c.readTimeout = 6000
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                c.responseCode
                c.disconnect()
            } catch (e: Exception) {
            }
        }.start()
    }
}

// Full-screen block for disabled / outdated versions and maintenance; dialogs for optional updates and announcements.
@Composable
fun UpdateGate() {
    if (!Control.enabled()) return
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var laterTapped by rememberSaveable { mutableStateOf(false) }
    var annClosed by rememberSaveable { mutableStateOf(false) }
    val fa = Prefs.getString(ctx, "lang", "fa") != "en"

    LaunchedEffect(Unit) {
        Control.event(ctx, "open", "")
        while (true) {
            info = Control.check(ctx)
            delay(30 * 60 * 1000L)
        }
    }

    val cur = info ?: return
    val blocked = cur.status == "update_required" || cur.status == "disabled" || cur.status == "maintenance"

    if (blocked) {
        // A blocked version must not keep a tunnel running.
        LaunchedEffect(cur.status) {
            val s = VpnState.flow.value.status
            if (s == VpnStatus.CONNECTED || s == VpnStatus.CONNECTING || s == VpnStatus.RECONNECTING) stopVpn(ctx)
        }
        BackHandler(enabled = true) { (ctx as? Activity)?.finish() }
        val title = when (cur.status) {
            "maintenance" -> if (fa) "سرویس در حال نگهداری است" else "Service under maintenance"
            "disabled" -> if (fa) "این نسخه غیرفعال شده است" else "This version is disabled"
            else -> if (fa) "به‌روزرسانی اجباری" else "Update required"
        }
        val msg = if (fa) cur.msgFa else cur.msgEn
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NX.Bg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .systemBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("NEXORA", color = NX.Tx, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                NxCard(glow = true) {
                    Text(title, color = NX.Tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Text(msg, color = NX.Sub, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    if (cur.status != "maintenance" && cur.latestName.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text((if (fa) "نسخه جدید: " else "New version: ") + cur.latestName, color = NX.Cyan, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }
                if (cur.status == "update_required" && cur.apkUrl.startsWith("https://")) {
                    GlowButton(
                        text = if (fa) "دریافت نسخه جدید" else "Get the new version",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { openUrl(ctx, cur.apkUrl) }
                    )
                }
            }
        }
        return
    }

    if (cur.status == "update_available" && !laterTapped && cur.apkUrl.startsWith("https://")) {
        AlertDialog(
            onDismissRequest = { laterTapped = true },
            title = { Text(if (fa) "نسخه جدید موجود است" else "New version available") },
            text = {
                Text(
                    (if (fa) "نسخه " else "Version ") + cur.latestName +
                        (if (cur.notes.isNotBlank()) "\n\n" + cur.notes else "")
                )
            },
            confirmButton = {
                TextButton(onClick = { laterTapped = true; openUrl(ctx, cur.apkUrl) }) {
                    Text(if (fa) "به‌روزرسانی" else "Update")
                }
            },
            dismissButton = { TextButton(onClick = { laterTapped = true }) { Text(if (fa) "بعداً" else "Later") } }
        )
        return
    }

    val title = if (fa) cur.annTitleFa.ifBlank { cur.annTitleEn } else cur.annTitleEn.ifBlank { cur.annTitleFa }
    val body = if (fa) cur.annBodyFa.ifBlank { cur.annBodyEn } else cur.annBodyEn.ifBlank { cur.annBodyFa }
    val seen = Prefs.getString(ctx, "ann_seen", "").split(",")
    if (cur.annId > 0 && title.isNotBlank() && !annClosed && !seen.contains(cur.annId.toString())) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    annClosed = true
                    Prefs.putString(ctx, "ann_seen", (seen + cur.annId.toString()).filter { it.isNotEmpty() }.takeLast(30).joinToString(","))
                }) { Text(if (fa) "باشه" else "OK") }
            }
        )
    }
}
