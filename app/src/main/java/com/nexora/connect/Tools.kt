package com.nexora.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun open(url: String) = URL(url).openConnection().let { it as HttpURLConnection }.apply {
    connectTimeout = 8000
    readTimeout = 15000
}

private fun flag(code: String): String =
    if (code.length != 2) "" else code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

private suspend fun io(block: () -> String): String = withContext(Dispatchers.IO) {
    try { block() } catch (_: Exception) { "ناموفق بود. اتصال اینترنت را بررسی کنید." }
}

private fun whereAmI(): String {
    val c = open("https://www.cloudflare.com/cdn-cgi/trace")
    val m = c.inputStream.bufferedReader().use { it.readLines() }.associate { it.substringBefore('=') to it.substringAfter('=') }
    val loc = m["loc"].orEmpty()
    return "IP: ${m["ip"]}\nکشور: ${flag(loc)} $loc"
}

private fun latency(): String {
    val times = (1..5).map {
        val start = System.nanoTime()
        val c = open("https://www.gstatic.com/generate_204")
        c.responseCode
        c.disconnect()
        (System.nanoTime() - start) / 1_000_000
    }
    val jitter = times.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average().toInt()
    return "تأخیر: ${times.average().toInt()} ms\nکمترین: ${times.minOrNull()} | بیشترین: ${times.maxOrNull()}\nنوسان: $jitter ms"
}

private fun speed(): String {
    val start = System.nanoTime()
    var total = 0L
    open("https://speed.cloudflare.com/__down?bytes=5000000").inputStream.use { s ->
        val buffer = ByteArray(32768)
        while (true) { val n = s.read(buffer); if (n < 0) break; total += n }
    }
    val seconds = (System.nanoTime() - start) / 1e9
    return "سرعت دانلود: %.1f Mbps".format(total * 8 / seconds / 1e6)
}

private fun network(ctx: Context): String {
    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val n = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "شبکه‌ای وصل نیست."
    val kind = when {
        n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "دیتای موبایل"
        else -> "سایر"
    }
    val vpn = if (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "فعال" else "غیرفعال"
    return "شبکه: $kind\nVPN: $vpn"
}

private fun copy(ctx: Context, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("NEXORA", text))
    Toast.makeText(ctx, "کپی شد", Toast.LENGTH_SHORT).show()
}

private fun launchSafe(ctx: Context, intent: Intent) {
    try { ctx.startActivity(intent) } catch (_: Exception) { Toast.makeText(ctx, "در این گوشی در دسترس نیست", Toast.LENGTH_SHORT).show() }
}

@Composable
fun ToolsCard() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun run(block: () -> String) {
        scope.launch { busy = true; result = io(block); busy = false }
    }

    @Composable
    fun Tool(label: String, onClick: () -> Unit) {
        OutlinedButton(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(label, color = NX.Tx) }
    }

    NxCard {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) { Text("🧰 جعبه‌ابزار NEXORA", color = NX.Tx) }
        if (!open) return@NxCard
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (result.isNotBlank()) Text(result, color = NX.Cyan, fontSize = 14.sp)

        Tool("🌍 IP و کشور من") { run { whereAmI() } }
        Tool("📶 تست پینگ و نوسان") { run { latency() } }
        Tool("🚀 تست سرعت (۵ مگابایت)") { run { speed() } }
        Tool("🧭 تست DNS") { run { "DNS سالم است: " + InetAddress.getByName("example.com").hostAddress } }
        Tool("📡 وضعیت شبکه") { result = network(ctx) }
        Tool("📊 مصرف برنامه از زمان روشن شدن گوشی") {
            val uid = android.os.Process.myUid()
            result = "دریافت: %.1f MB\nارسال: %.1f MB".format(TrafficStats.getUidRxBytes(uid) / 1e6, TrafficStats.getUidTxBytes(uid) / 1e6)
        }
        Tool("📱 اطلاعات دستگاه") { result = "${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE}" }
        Tool("ℹ️ نسخه برنامه") { result = "نسخه " + ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
        Tool("📋 کپی نتیجه") { if (result.isNotBlank()) copy(ctx, result) }
        Tool("📥 افزودن کانفیگ از کلیپ‌بورد") {
            val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val lines = clip?.getItemAt(0)?.text?.toString().orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
            val good = lines.mapNotNull { (ConfigParser.parseLink(it) as? ParseResult.Ok)?.p }
            if (good.isNotEmpty()) ProfileStore.addAll(ctx, good)
            result = "کانفیگ‌های خوانده‌شده: ${good.size} از ${lines.size}"
        }
        Tool("🔢 تعداد کانفیگ‌ها") { result = "کانفیگ‌های ذخیره‌شده: ${ProfileStore.load(ctx).size}" }
        Tool("🎲 انتخاب تصادفی کانفیگ") {
            val p = ProfileStore.load(ctx).randomOrNull()
            if (p != null) ProfileStore.setPreferred(ctx, p.id)
            result = if (p != null) "یک کانفیگ انتخاب شد." else "کانفیگی ندارید."
        }
        Tool("🔒 همیشه‌روشن و قطع اینترنت بدون VPN") { launchSafe(ctx, Intent(Settings.ACTION_VPN_SETTINGS)) }
        Tool("🔋 تنظیمات باتری") { launchSafe(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        Tool("📈 تنظیمات مصرف داده") { launchSafe(ctx, Intent(Settings.ACTION_DATA_USAGE_SETTINGS)) }
        Tool("🛜 تنظیمات Wi-Fi") { launchSafe(ctx, Intent(Settings.ACTION_WIFI_SETTINGS)) }
        Tool("💡 روشن ماندن صفحه: روشن / خاموش") {
            view.keepScreenOn = !view.keepScreenOn
            result = if (view.keepScreenOn) "صفحه روشن می‌ماند." else "حالت عادی صفحه."
        }
        Tool("📤 اشتراک‌گذاری نتیجه") {
            launchSafe(ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, result), "NEXORA"))
        }
        Tool("🤖 ربات NEXORA") {
            scope.launch {
                val url = Control.storeState(ctx, false)?.botUrl.orEmpty()
                if (url.isBlank()) result = "اول با کد فعال‌سازی وارد شوید."
                else launchSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
        Text("رنگ سریع برنامه", color = NX.Sub, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0xFF008CFF, 0xFFE53935, 0xFF00C853, 0xFFFFB300, 0xFF8E24AA).forEach { c ->
                Button(onClick = { saveAccent(ctx, Color(c)) }, colors = ButtonDefaults.buttonColors(containerColor = Color(c)), modifier = Modifier.weight(1f)) {}
            }
        }
    }
}
