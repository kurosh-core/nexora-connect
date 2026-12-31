package com.nexora.connect

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Activation with the 15-character code, shown on the home screen. */
@Composable
fun ActivateCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(true) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    NxCard {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) { Text("🔑 فعال‌سازی با کد NEXORA", color = NX.Tx) }
        if (!open) return@NxCard
        OutlinedTextField(value = code, onValueChange = { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(15) }, label = { Text("کد ۱۵ کاراکتری") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            scope.launch {
                busy = true
                message = when (Control.activateDevice(ctx, code)) {
                    null -> {
                        code = ""
                        val parsed = Control.testNode(ctx)?.let { ConfigParser.parseLink(it) }
                        if (parsed is ParseResult.Ok) {
                            ProfileStore.addAll(ctx, listOf(parsed.p))
                            ProfileStore.load(ctx).firstOrNull { it.raw == parsed.p.raw }?.let { ProfileStore.setPreferred(ctx, it.id) }
                            "فعال شد. حالا اتصال را بزنید."
                        } else "فعال شد، ولی سروری تنظیم نشده است."
                    }
                    "device_limit" -> "سقف دستگاه پر است. از ربات یکی را حذف کنید."
                    "no_subscription" -> "اشتراک فعالی ندارید."
                    "network" -> "ارتباط با سرور برقرار نشد."
                    else -> "کد نادرست است."
                }
                busy = false
            }
        }, enabled = !busy && code.length == 15, modifier = Modifier.fillMaxWidth()) { Text("فعال‌سازی") }
        if (message.isNotBlank()) Text(message, color = NX.Premium, fontSize = 13.sp)
    }
}

private fun prefs(ctx: Context) = ctx.getSharedPreferences("nx_style", Context.MODE_PRIVATE)

fun loadAccent(ctx: Context) {
    val p = prefs(ctx)
    AppStyle.vpnMode = true
    NX.accent = if (p.contains("accent")) Color(p.getInt("accent", 0)) else null
}

fun saveAccent(ctx: Context, color: Color?) {
    NX.accent = color
    val e = prefs(ctx).edit()
    if (color == null) e.remove("accent") else e.putInt("accent", color.toArgb())
    e.apply()
}

object AppStyle {
    /** VPN mode hides configs and looks like a standalone VPN. */
    var vpnMode by mutableStateOf(false)
}

@Composable
fun HomeActions() {
    var page by rememberSaveable { mutableStateOf("") }
    val ctx = LocalContext.current
    Failover()
    ExitInfo()
    AdPopup()
    val tunnel by VpnState.flow.collectAsState()
    // After the first successful connection, open the channel once.
    LaunchedEffect(tunnel.status) {
        if (tunnel.status == VpnStatus.CONNECTED && Prefs.getString(ctx, "tg_connected", "") != "1") {
            kotlinx.coroutines.delay(2500)
            Prefs.putString(ctx, "tg_connected", "1")
            openLink(ctx, NX_CHANNEL_URL)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        
    }
    if (page.isNotEmpty()) Dialog(onDismissRequest = { page = "" }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (page == "code") ActivateCard() else ToolsCard()
        }
    }
}

private val PALETTE = listOf(
    0xFF008CFF, 0xFF00B8D4, 0xFF00BFA5, 0xFF00C853, 0xFF64DD17, 0xFFAEEA00,
    0xFFFFD600, 0xFFFFAB00, 0xFFFF6D00, 0xFFFF3D00, 0xFFE53935, 0xFFD50000,
    0xFFFF4081, 0xFFC51162, 0xFFD500F9, 0xFF8E24AA, 0xFF651FFF, 0xFF304FFE,
    0xFF2962FF, 0xFF40C4FF, 0xFF1DE9B6, 0xFFBCAAA4, 0xFF90A4AE, 0xFFE0B34A
)

@Composable
fun AccentCard() {
    val ctx = LocalContext.current
    val c = NX.Blue
    var custom by rememberSaveable { mutableStateOf(false) }
    NxCard {
        Text(tr("رنگ برنامه", "App color"), color = c)
        PALETTE.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                row.forEach { v ->
                    Box(Modifier.size(40.dp).background(Color(v), CircleShape).clickable { saveAccent(ctx, Color(v)) }, contentAlignment = Alignment.Center) {
                        if (NX.accent == Color(v)) Text("✓", color = Color.White)
                    }
                }
            }
        }
        TextButton(onClick = { custom = !custom }) { Text(tr("رنگ کاملاً دلخواه", "Custom color"), color = NX.Sub) }
        if (custom) {
            Slider(value = c.red, onValueChange = { saveAccent(ctx, Color(it, c.green, c.blue)) })
            Slider(value = c.green, onValueChange = { saveAccent(ctx, Color(c.red, it, c.blue)) })
            Slider(value = c.blue, onValueChange = { saveAccent(ctx, Color(c.red, c.green, it)) })
        }
        TextButton(onClick = { saveAccent(ctx, null) }) { Text(tr("رنگ پیش‌فرض", "Default color"), color = NX.Sub) }
    }
}

/** Flag, country and IP of the tunnel exit. */
@Composable
fun ExitInfo() {
    val vpn by VpnState.flow.collectAsState()
    val exit = rememberExit(vpn.status == VpnStatus.CONNECTED)
    val code = exit.first
    if (code.length != 2) return
    val flag = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    val name = java.util.Locale("", code).getDisplayCountry(java.util.Locale(if (Prefs.getString(LocalContext.current, "lang", "fa") == "en") "en" else "fa"))
    NxCard { Text("$flag  $name\nIP: ${exit.second}", color = NX.Tx, fontSize = 16.sp) }
}

private var adShown = false

/** Advertisement set by the admin in the bot; appears after 3 seconds, once per app start. */
@Composable
fun AdPopup() {
    val ctx = LocalContext.current
    var ad by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(Unit) {
        if (adShown) return@LaunchedEffect
        kotlinx.coroutines.delay(3000)
        ad = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val c = java.net.URL("https://nexorabot.saman431506.workers.dev/app/ad").openConnection()
                c.connectTimeout = 8000; c.readTimeout = 8000
                val j = org.json.JSONObject(c.getInputStream().bufferedReader().use { it.readText() })
                j.optString("text").takeIf { it.isNotBlank() }?.let { it to j.optString("url") }
            } catch (_: Exception) { null }
        }
        if (ad != null) adShown = true
    }
    val (text, url) = ad ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { ad = null },
        title = { Text("📢 NEXORA") },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { ad = null }) { Text(tr("✕ بستن", "✕ Close")) } },
        dismissButton = {
            if (url.startsWith("https://")) TextButton(onClick = {
                try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (_: Exception) {}
                ad = null
            }) { Text(tr("مشاهده", "Open")) }
        }
    )
}

private const val BOT_API = "https://nexorabot.saman431506.workers.dev"
private const val NX_CHANNEL_URL = "https://t.me/NEXORAConnect1"

private fun openLink(ctx: Context, url: String) {
    try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (_: Exception) {}
}

private suspend fun getJson(path: String, token: String? = null): org.json.JSONObject? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val c = java.net.URL(BOT_API + path).openConnection()
            c.connectTimeout = 7000; c.readTimeout = 7000
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            org.json.JSONObject(c.getInputStream().bufferedReader().use { it.readText() })
        } catch (_: Exception) { null }
    }

/** First run: tutorial and rules, then the code. Afterwards the channel membership is checked on each start. */
@Composable
fun NexoraGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(SecureStore.load(ctx, "account_token") != null) }
    var member by remember { mutableStateOf(true) }
    var recheck by remember { mutableIntStateOf(0) }
    var en by rememberSaveable { mutableStateOf(Prefs.getString(ctx, "lang", "fa") == "en") }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(ready, recheck) {
        val token = if (ready) SecureStore.load(ctx, "account_token") else null
        // An unreachable server never locks the user out.
        if (token != null) member = getJson("/app/member", token)?.optBoolean("member", true) ?: true
    }
    // Telegram opens by itself when the user has left the channel.
    LaunchedEffect(member) {
        if (!member) {
            openLink(ctx, NX_CHANNEL_URL)
            while (true) { kotlinx.coroutines.delay(4000); recheck++ }
        }
    }
    // Servers are ready before the home screen appears, so the first connect has one.
    var prepared by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready) {
            kotlinx.coroutines.withTimeoutOrNull(14000) { NxServers.refresh(ctx) }
            prepared = true
        }
    }
    if (ready && member && prepared) { content(); return }
    if (ready && member) {
        Column(Modifier.fillMaxSize().background(nxBackground()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("NEXORA", color = NX.Cyan, fontSize = 36.sp)
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.CircularProgressIndicator(color = NX.Blue)
            Spacer(Modifier.height(12.dp))
            Text(if (en) "Finding the fastest server…" else "در حال انتخاب سریع‌ترین سرور…", color = NX.Sub)
        }
        return
    }

    fun t(fa: String, english: String) = if (en) english else fa
    val blue = ButtonDefaults.buttonColors(containerColor = NX.Blue, contentColor = Color.White,
        disabledContainerColor = NX.Blue.copy(alpha = 0.3f), disabledContentColor = Color.White.copy(alpha = 0.6f))
    CompositionLocalProvider(LocalLayoutDirection provides if (en) LayoutDirection.Ltr else LayoutDirection.Rtl) {
    Column(Modifier.fillMaxSize().background(nxBackground()).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("NEXORA", color = NX.Cyan, fontSize = 34.sp)
        if (ready) {
            Text(t("NEXORA رایگان است. برای حمایت از ما عضو کانال شوید.", "NEXORA is free. Please join our channel to support us."), color = NX.Tx)
            Button(onClick = { openLink(ctx, NX_CHANNEL_URL) }, modifier = Modifier.fillMaxWidth(), colors = blue) { Text(t("📣 عضویت در کانال", "📣 Join channel")) }
            OutlinedButton(onClick = { recheck++ }, modifier = Modifier.fillMaxWidth()) { Text(t("✅ عضو شدم، بررسی کن", "✅ I joined, check"), color = NX.Tx) }
        } else if (step == 0) {
            NxCard {
                Text(t("آموزش سریع\n۱. در کانال ما عضو شوید.\n۲. از ربات رسمی کد رایگان بگیرید.\n۳. کد ۱۵ کاراکتری را وارد کنید.\n۴. دکمه اتصال را بزنید و مجوز VPN بدهید.",
                    "Quick start\n1. Join our channel.\n2. Get a free code from the official bot.\n3. Enter the 15-character code.\n4. Tap connect and allow VPN."), color = NX.Tx, fontSize = 14.sp)
            }
            NxLegal(privacy = false, english = en)
            Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth(), colors = blue) { Text(t("قوانین را می‌پذیرم", "I accept the rules")) }
        } else {
            OutlinedButton(onClick = {
                scope.launch {
                    val bot = getJson("/app/ad")?.optString("bot").orEmpty()
                    if (bot.startsWith("https://")) openLink(ctx, bot) else message = t("ربات در دسترس نیست؛ ربات را از کانال باز کنید.", "Bot unavailable; open it from the channel.")
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(t("۱. دریافت کد رایگان از ربات", "1. Get a free code from the bot"), color = NX.Tx) }
            OutlinedTextField(value = code, onValueChange = { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(15) },
                label = { Text(t("۲. کد ۱۵ کاراکتری", "2. 15-character code")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    busy = true
                    when (val error = Control.activateDevice(ctx, code)) {
                        null -> { Prefs.putString(ctx, "lang", if (en) "en" else "fa"); ready = true }
                        "network" -> message = t("ارتباط با سرور برقرار نشد.", "Server unreachable.")
                        "device_limit" -> message = t("سقف دستگاه پر است. از ربات یکی را حذف کنید.", "Device limit reached. Remove one in the bot.")
                        else -> message = t("فعال‌سازی ناموفق: ", "Activation failed: ") + error
                    }
                    busy = false
                }
            }, enabled = !busy && code.length == 15, modifier = Modifier.fillMaxWidth(), colors = blue) { Text(t("فعال‌سازی", "Activate")) }
        }
        if (message.isNotEmpty()) Text(message, color = NX.Premium, fontSize = 13.sp)
        TextButton(onClick = { en = !en; Prefs.putString(ctx, "lang", if (en) "en" else "fa") }) { Text(if (en) "فارسی" else "English", color = NX.Sub) }
    }
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, subtitle: String, body: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    NxCard(onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(NX.Gold.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = NX.Gold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = NX.Sub, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = NX.Sub)
        }
    }
    if (open) body()
}

@Composable
fun EngineCard() {
    val en = isEn(LocalContext.current)
    Section(Icons.Filled.Build, if (en) "Engine settings" else "تنظیمات موتور", if (en) "Toolbox and network tests" else "جعبه‌ابزار و تست شبکه") { ToolsCard() }
}

@Composable
fun GuideCard() {
    val en = isEn(LocalContext.current)
    Section(Icons.Filled.Info, if (en) "Full guide" else "آموزش کامل برنامه", if (en) "How to use NEXORA" else "روش کار با برنامه") {
        NxCard {
        Text(if (en) "• Activation: get a free code from the bot and enter it.\n• Connect: tap the big button on Home and allow VPN. Tap again to disconnect.\n• After connecting, the exit country and IP appear and the globe marks it.\n• Statistics: see your usage.\n• Settings ▸ Appearance: app colour and theme.\n• Engine settings ▸ Toolbox: ping, speed, DNS and network tests, always-on VPN, battery.\n• About NEXORA: check for updates.\n• Problems: reconnect, switch network, install the latest version, or open a ticket in the bot."
            else "• فعال‌سازی: از ربات کد رایگان بگیرید و وارد کنید.\n• اتصال: در خانه دکمه بزرگ را بزنید و مجوز VPN بدهید. برای قطع دوباره بزنید.\n• بعد از اتصال، کشور و IP خروجی نمایش داده و روی کره علامت زده می‌شود.\n• آمار: مصرف خود را ببینید.\n• تنظیمات ▸ ظاهر: رنگ و تم برنامه.\n• تنظیمات موتور ▸ جعبه‌ابزار: تست پینگ، سرعت، DNS و شبکه، VPN همیشه‌روشن و باتری.\n• درباره NEXORA: بررسی به‌روزرسانی.\n• مشکل داشتید: دوباره وصل شوید، شبکه را عوض کنید، آخرین نسخه را نصب کنید یا در ربات تیکت بزنید.", color = NX.Tx, fontSize = 14.sp)
        }
    }
}

object NxLang { var en by mutableStateOf(false) }
fun tr(fa: String, en: String) = if (NxLang.en) en else fa

private fun isEn(ctx: Context) = Prefs.getString(ctx, "lang", "fa") == "en"

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val en = isEn(ctx)
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() }
    NxCard {
        Text((if (en) "Version " else "نسخه ") + version, color = NX.Tx)
        Button(onClick = {
            scope.launch {
                busy = true; link = ""
                val info = Control.check(ctx)
                val offer = Control.updateOffer(ctx)
                message = when {
                    offer != null -> { link = offer.second; (if (en) "New version available: " else "نسخه جدید موجود است: ") + offer.first }
                    info == null -> if (en) "Could not check. Try again." else "بررسی انجام نشد. دوباره تلاش کنید."
                    else -> if (en) "✓ Your app is up to date." else "✓ برنامه شما به‌روز است."
                }
                busy = false
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (en) "Check for update" else "بررسی به‌روزرسانی") }
        if (message.isNotEmpty()) Text(message, color = NX.Sub, fontSize = 13.sp)
        if (link.isNotEmpty()) OutlinedButton(onClick = {
            try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) } catch (_: Exception) {}
        }, modifier = Modifier.fillMaxWidth()) { Text(if (en) "Download" else "دانلود", color = NX.Tx) }
    }
}

@Composable
fun MadeBy() {
    Text(if (isEn(LocalContext.current)) "Made with love by Saman🤍" else "ساخته شده با عشق توسط Saman🤍",
        color = NX.Sub, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
}

@Composable
fun NxLegal(privacy: Boolean, english: Boolean? = null) {
    val en = english ?: isEn(LocalContext.current)
    val text = if (privacy) {
        if (en) "We store your Telegram ID and name, device model, an installation ID, a hash of your activation code and your support messages. The app may send diagnostic data such as its version. While connected, traffic passes through the VPN server, whose operator can see connection metadata. The app contacts Cloudflare to show your exit IP and country. Ads from NEXORA may be shown. To delete your data, open a support ticket in the bot."
        else "شناسه و نام تلگرام، مدل دستگاه، شناسه نصب، هش کد فعال‌سازی و پیام‌های پشتیبانی شما ذخیره می‌شود. برنامه ممکن است اطلاعات عیب‌یابی مثل نسخه را بفرستد. هنگام اتصال، ترافیک از سرور VPN رد می‌شود و گرداننده سرور می‌تواند مشخصات اتصال را ببیند. برای نمایش IP و کشور خروجی به Cloudflare وصل می‌شود. ممکن است تبلیغ NEXORA نمایش داده شود. برای حذف داده‌ها در ربات تیکت بزنید."
    } else {
        if (en) "NEXORA is free. Selling this app or access to it is inhumane and forbidden. Install every update quickly so the app keeps working as well as possible during internet restrictions. Use only the official channel and bot.\n\nUse NEXORA lawfully. Do not use it for abuse, spam or attacks. Keep your activation code private. The free service has no guarantee of speed or availability and may change or stop. Access may be revoked for misuse."
        else "این برنامه رایگان است. فروش برنامه یا دسترسی آن کاری به دور از انسانیت و ممنوع است. هر به‌روزرسانی را سریع نصب کنید تا برنامه در شرایط محدودیت اینترنت هم بهترین عملکرد ممکن را داشته باشد. فقط از کانال و ربات رسمی استفاده کنید.\n\nاز NEXORA به‌صورت قانونی استفاده کنید. سوءاستفاده، هرزنامه و حمله ممنوع است. کد فعال‌سازی را خصوصی نگه دارید. سرویس رایگان تضمینی برای سرعت یا در دسترس بودن ندارد و ممکن است تغییر کند یا متوقف شود. در صورت سوءاستفاده دسترسی لغو می‌شود."
    }
    NxCard { Text(text, color = NX.Tx, fontSize = 14.sp) }
}

@Composable
private fun nxBackground() = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(NX.Blue.copy(alpha = 0.28f).compositeOver(NX.Bg), NX.Bg, NX.Bg))
