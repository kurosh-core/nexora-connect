package com.nexora.connect

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Build as BuildIcon
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

const val TELEGRAM_URL = "https://t.me/NexoraLinkHubBot"
const val CHANNEL_URL = "https://t.me/NEXORAConnect1"

fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
} catch (e: Exception) {
    ""
}

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun openUrl(ctx: Context, url: String): Boolean = try {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    true
} catch (e: Exception) {
    false
}

fun isValidIp(v: String): Boolean {
    if (v.contains(":")) {
        if (!v.matches(Regex("[0-9a-fA-F:.]+"))) return false
        return try {
            java.net.InetAddress.getByName(v) is java.net.Inet6Address
        } catch (e: Exception) {
            false
        }
    }
    return Patterns.IP_ADDRESS.matcher(v).matches()
}

private fun titleOf(page: String): Int = when (page) {
    "appearance" -> R.string.cat_appearance
    "dns" -> R.string.cat_conn
    "language" -> R.string.cat_language
    "logs" -> R.string.cat_logs
    "help" -> R.string.cat_help
    "privacy" -> R.string.ab_privacy
    "terms" -> R.string.ab_terms
    else -> R.string.cat_about
}

@Composable
fun SettingsScreen(page: String, onPage: (String) -> Unit) {
    val goBack: () -> Unit = {
        onPage(if (page == "privacy" || page == "terms") "about" else "")
    }
    BackHandler(enabled = page.isNotEmpty()) { goBack() }

    if (page.isEmpty()) {
        SettingsHome(onPage)
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = goBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = NX.Gold
                    )
                }
                Text(if (page == "account") (if (Prefs.getString(LocalContext.current, "lang", "fa") == "en") "NEXORA Account" else "حساب NEXORA") else stringResource(titleOf(page)), color = NX.Tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            if (page == "logs") {
                LogsPage(Modifier.weight(1f).fillMaxWidth())
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (page) {
                        "appearance" -> AppearancePage()
                        "dns" -> DnsPage()
                        "language" -> LanguagePage()
                        "help" -> HelpPage()
                        "account" -> AccountPage()
                        "privacy" -> LegalPage(listOf(R.string.legal_privacy, R.string.legal_privacy_extra, R.string.legal_privacy_extra2))
                        "terms" -> LegalPage(listOf(R.string.legal_terms))
                        else -> AboutPage(onPage)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsHome(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(stringResource(R.string.s_title), color = NX.Tx, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.s_subtitle), color = NX.Sub, fontSize = 13.sp)
        NxCard {
            InfoLine(stringResource(R.string.s_version_label), appVersion(ctx))
        }
        CategoryItem(Icons.Filled.Star, R.string.cat_appearance, R.string.sub_appearance) { onOpen("appearance") }
        CategoryItem(Icons.Filled.Search, R.string.cat_conn, R.string.sub_conn) { onOpen("dns") }
        CategoryItem(Icons.Filled.Place, R.string.cat_language, R.string.sub_language) { onOpen("language") }
        CategoryItem(Icons.Filled.BuildIcon, R.string.cat_logs, R.string.sub_logs) { onOpen("logs") }
        CategoryItem(Icons.Filled.Email, R.string.cat_help, R.string.sub_help) { onOpen("help") }
        CategoryItem(Icons.Filled.Info, R.string.cat_about, R.string.sub_about) { onOpen("about") }
        AccountCategoryItem { onOpen("account") }
    }
}

@Composable
private fun AccountCategoryItem(onClick: () -> Unit) {
    val ctx = LocalContext.current
    val en = Prefs.getString(ctx, "lang", "fa") == "en"
    NxCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(NX.Gold.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Text("N", color = NX.Gold, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (en) "NEXORA Account" else "حساب NEXORA", color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (en) "Link Telegram and view your subscription" else "اتصال تلگرام و مشاهده اشتراک", color = NX.Sub, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = NX.Sub)
        }
    }
}

@Composable
private fun StoreCards(en: Boolean, refreshKey: Any?) {
    val ctx = LocalContext.current
    var store by remember { mutableStateOf<Control.StoreState?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(refreshKey) { loading = true; store = Control.storeState(ctx, en); loading = false }
    val data = store
    val connect = rememberConnector()
    val scope = rememberCoroutineScope()
    NxCard {
        Text(if (en) "NEXORA connection (test)" else "اتصال NEXORA (آزمایشی)", color = NX.Tx, fontWeight = FontWeight.Bold)
        Button(onClick = {
            scope.launch {
                val parsed = Control.testNode(ctx)?.let { ConfigParser.parseLink(it) }
                if (parsed is ParseResult.Ok) {
                    ProfileStore.addAll(ctx, listOf(parsed.p))
                    ProfileStore.load(ctx).firstOrNull { it.raw == parsed.p.raw }?.let { connect(it) }
                } else {
                    Toast.makeText(ctx, if (en) "Connection is not available for this account." else "اتصال برای این حساب در دسترس نیست.", Toast.LENGTH_LONG).show()
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (en) "Connect" else "اتصال") }
    }
    if (data == null) {
        Text(if (loading) "…" else if (en) "Could not load the store." else "فروشگاه بارگیری نشد.", color = NX.Sub, fontSize = 13.sp)
        return
    }
    NxCard {
        Text(if (en) "Plans" else "پلن‌ها", color = NX.Tx, fontWeight = FontWeight.Bold)
        if (data.plans.isEmpty()) Text(if (en) "No active plans." else "پلن فعالی وجود ندارد.", color = NX.Sub, fontSize = 13.sp)
        data.plans.forEach { Text(it, color = NX.Tx, fontSize = 13.sp) }
        if (data.botUrl.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(data.botUrl))) }
                catch (_: Exception) { Toast.makeText(ctx, data.botUrl, Toast.LENGTH_LONG).show() }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (en) "Buy or renew in the bot" else "خرید یا تمدید در ربات") }
        }
    }
    NxCard {
        Text(if (en) "My orders" else "سفارش‌های من", color = NX.Tx, fontWeight = FontWeight.Bold)
        if (data.orders.isEmpty()) Text(if (en) "No orders yet." else "هنوز سفارشی ندارید.", color = NX.Sub, fontSize = 13.sp)
        data.orders.forEach { Text(it, color = NX.Sub, fontSize = 13.sp) }
    }
}

@Composable
private fun AccountPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val en = Prefs.getString(ctx, "lang", "fa") == "en"
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var sub by remember { mutableStateOf<Control.SubscriptionState?>(null) }
    fun refresh() { scope.launch { busy = true; sub = Control.subscriptionState(ctx); busy = false } }
    LaunchedEffect(Unit) { refresh() }
    NxCard {
        Text(if (en) "Connect your Telegram account" else "اتصال حساب تلگرام", color = NX.Tx, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(6.dp))
        Text(if (en) "In the official NEXORA bot, send /link and enter the 6-digit code here. The code expires in 10 minutes and can be used once." else "در ربات رسمی NEXORA دستور /link را بفرست و کد ۶ رقمی را اینجا وارد کن. کد پس از ۱۰ دقیقه منقضی می‌شود و فقط یک‌بار قابل استفاده است.", color = NX.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(value = code, onValueChange = { code = it.filter(Char::isDigit).take(6); message = "" }, label = { Text(if (en) "6-digit code" else "کد ۶ رقمی") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Button(onClick = { scope.launch { busy = true; val ok = Control.linkTelegramAccount(ctx, code); message = if (ok) { code = ""; if (en) "Account linked successfully." else "حساب با موفقیت متصل شد." } else { if (en) "Invalid or expired code. Request a new one in the bot." else "کد نامعتبر یا منقضی شده است. از ربات کد تازه بگیر." }; sub = Control.subscriptionState(ctx); busy = false } }, enabled = !busy && code.length == 6, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "…" else if (en) "Link account" else "اتصال حساب") }
        if (message.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(message, color = NX.Gold, fontSize = 13.sp) }
    }
    NxCard {
        var longCode by rememberSaveable { mutableStateOf("") }
        val mine = remember(sub, busy) { SecureStore.load(ctx, "activation_code") }
        Text(if (en) "15-character activation code" else "کد فعال‌سازی ۱۵ کاراکتری", color = NX.Tx, fontWeight = FontWeight.Bold)
        if (!mine.isNullOrBlank()) {
            Text(if (en) "Your code (keep it private):" else "کد شما (محرمانه نگه دارید):", color = NX.Sub, fontSize = 12.sp)
            androidx.compose.foundation.text.selection.SelectionContainer { Text(mine, color = NX.Gold, fontSize = 18.sp) }
        }
        OutlinedTextField(value = longCode, onValueChange = { v -> longCode = v.uppercase().filter { it.isLetterOrDigit() }.take(15) }, label = { Text(if (en) "Enter code" else "کد را وارد کنید") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            scope.launch {
                busy = true
                val error = Control.activateDevice(ctx, longCode)
                message = when (error) {
                    null -> { longCode = ""; if (en) "Device activated." else "دستگاه فعال شد." }
                    "device_limit" -> if (en) "Device limit reached. Remove one in the bot." else "سقف دستگاه پر است. از ربات یکی را حذف کنید."
                    "no_subscription" -> if (en) "No active subscription." else "اشتراک فعالی ندارید."
                    "network" -> if (en) "Server unreachable." else "ارتباط با سرور برقرار نشد."
                    else -> if (en) "Activation failed. Check the code." else "فعال‌سازی ناموفق بود. کد را بررسی کنید."
                }
                sub = Control.subscriptionState(ctx)
                busy = false
            }
        }, enabled = !busy && longCode.length == 15, modifier = Modifier.fillMaxWidth()) { Text(if (en) "Activate device" else "فعال‌سازی دستگاه") }
    }
    NxCard {
        Text(if (en) "Subscription status" else "وضعیت اشتراک", color = NX.Tx, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (busy) Text("…", color = NX.Sub)
        else if (sub == null) Text(if (en) "Not linked. Link your Telegram account first." else "حساب متصل نیست. ابتدا تلگرام را متصل کن.", color = NX.Sub, fontSize = 13.sp)
        else {
            Text(if (sub!!.active) (if (en) "Active" else "فعال") else (if (en) "No active subscription" else "اشتراک فعالی وجود ندارد"), color = if (sub!!.active) NX.Ok else NX.Gold, fontWeight = FontWeight.Bold)
            if (sub!!.planName.isNotBlank()) Text((if (en) "Plan: " else "طرح: ") + sub!!.planName, color = NX.Tx)
            if (sub!!.expiresAt > 0) Text((if (en) "Expires: " else "انقضا: ") + java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(sub!!.expiresAt)), color = NX.Sub, fontSize = 12.sp)
            TextButton(onClick = { Control.unlinkTelegramAccount(ctx); sub = null; message = if (en) "Account unlinked on this device." else "حساب از این دستگاه جدا شد." }) { Text(if (en) "Unlink this device" else "قطع اتصال این دستگاه", color = NX.Err) }
        }
        TextButton(onClick = { refresh() }) { Text(if (en) "Refresh" else "بروزرسانی", color = NX.Gold) }
    }
    if (sub != null) StoreCards(en, sub)
}

@Composable
private fun CategoryItem(icon: ImageVector, titleRes: Int, subRes: Int, onClick: () -> Unit) {
    NxCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).background(NX.Gold.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = NX.Gold)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(titleRes), color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(subRes), color = NX.Sub, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = NX.Sub)
        }
    }
}

@Composable
private fun AppearancePage() {
    val ctx = LocalContext.current
    Note(stringResource(R.string.th_note), NX.Gold)
    NxCard {
        ChoiceRow(
            listOf(
                "dark" to stringResource(R.string.th_dark),
                "light" to stringResource(R.string.th_light),
                "system" to stringResource(R.string.th_system)
            ),
            ThemeState.mode
        ) {
            ThemeState.mode = it
            Prefs.putString(ctx, "theme", it)
        }
    }
}

@Composable
private fun DnsPage() {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(Prefs.getString(ctx, "dns_mode", "auto")) }
    var p by remember { mutableStateOf(Prefs.getString(ctx, "dns_p", "")) }
    var s by remember { mutableStateOf(Prefs.getString(ctx, "dns_s", "")) }
    var err by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    NxCard {
        PrefSwitch("auto_reconnect", true, stringResource(R.string.ar_title), stringResource(R.string.ar_sub))
    }

    Note(stringResource(R.string.dns_note))

    NxCard {
        SectionTitle(stringResource(R.string.dns_mode))
        ChoiceRow(
            listOf(
                "auto" to stringResource(R.string.dns_auto),
                "system" to stringResource(R.string.dns_system),
                "custom" to stringResource(R.string.dns_custom)
            ),
            mode
        ) {
            mode = it
            Prefs.putString(ctx, "dns_mode", it)
        }
    }

    if (mode == "custom") {
        NxCard {
            OutlinedTextField(
                value = p,
                onValueChange = { p = it.trim(); saved = false; err = false },
                label = { Text(stringResource(R.string.dns_primary)) },
                singleLine = true,
                isError = err,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = s,
                onValueChange = { s = it.trim(); saved = false; err = false },
                label = { Text(stringResource(R.string.dns_secondary)) },
                singleLine = true,
                isError = err,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth()
            )
            if (err) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.dns_invalid), color = NX.Err, fontSize = 13.sp)
            }
            if (saved) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.dns_saved), color = NX.Ok, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val okP = isValidIp(p)
                    val okS = s.isEmpty() || isValidIp(s)
                    if (okP && okS) {
                        Prefs.putString(ctx, "dns_p", p)
                        Prefs.putString(ctx, "dns_s", s)
                        err = false
                        saved = true
                    } else {
                        err = true
                        saved = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
            ) {
                Text(stringResource(R.string.dns_save))
            }
        }
    }

    TextButton(onClick = {
        mode = "auto"
        p = ""
        s = ""
        err = false
        saved = false
        Prefs.putString(ctx, "dns_mode", "auto")
        Prefs.putString(ctx, "dns_p", "")
        Prefs.putString(ctx, "dns_s", "")
    }) {
        Text(stringResource(R.string.dns_restore), color = NX.Gold)
    }

    NxCard {
        Text(stringResource(R.string.dns_status2), color = NX.Sub, fontSize = 13.sp)
    }
}

@Composable
private fun LanguagePage() {
    val ctx = LocalContext.current
    val saved = Prefs.getString(ctx, "lang", "")
    val current = if (saved.isEmpty()) ctx.resources.configuration.locales[0].language else saved
    Note(stringResource(R.string.l_note), NX.Gold)
    NxCard {
        ChoiceRow(listOf("en" to "English", "fa" to "فارسی"), current) { lang ->
            if (lang != current) {
                Prefs.putString(ctx, "lang", lang)
                ctx.findActivity()?.recreate()
            }
        }
    }
}

@Composable
private fun LogsPage(modifier: Modifier) {
    val ctx = LocalContext.current
    val live by LogStore.flow.collectAsState()
    var paused by remember { mutableStateOf(false) }
    var frozen by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var auto by rememberSaveable { mutableStateOf(true) }
    val base = if (paused) frozen else live
    val shown = when (filter) {
        "info" -> base.filter { it.level == LogLevel.INFO }
        "warn" -> base.filter { it.level == LogLevel.WARN }
        "error" -> base.filter { it.level == LogLevel.ERROR }
        else -> base
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val vpnNow by VpnState.flow.collectAsState()
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(shown.size, auto) {
        if (auto && shown.isNotEmpty()) listState.scrollToItem(shown.size - 1)
    }
    val okMsg = stringResource(R.string.lg_exported)
    val failMsg = stringResource(R.string.lg_export_fail)
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use {
                    it.write(LogStore.format(shown).toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(ctx, okMsg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val copiedMsg = stringResource(R.string.lg_copied)
    val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)

    Column(modifier = modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.lg_note), color = NX.Sub, fontSize = 11.sp)
        ChoiceRow(
            listOf(
                "all" to stringResource(R.string.lg_all),
                "info" to stringResource(R.string.lg_info),
                "warn" to stringResource(R.string.lg_warn),
                "error" to stringResource(R.string.lg_error)
            ),
            filter
        ) { filter = it }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                if (paused) paused = false else { frozen = live; paused = true }
            }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(
                    stringResource(if (paused) R.string.lg_resume else R.string.lg_pause),
                    color = NX.Gold, fontSize = 12.sp, maxLines = 1
                )
            }
            TextButton(onClick = { LogStore.clear(); frozen = emptyList() },
                modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(stringResource(R.string.lg_clear), color = NX.Gold, fontSize = 12.sp, maxLines = 1)
            }
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("logs", LogStore.format(shown)))
                Toast.makeText(ctx, copiedMsg, Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(stringResource(R.string.lg_copy), color = NX.Gold, fontSize = 12.sp, maxLines = 1)
            }
            TextButton(onClick = { exportLauncher.launch("nexora-logs.txt") },
                modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(stringResource(R.string.lg_export), color = NX.Gold, fontSize = 12.sp, maxLines = 1)
            }
        }
        OutlinedButton(
            onClick = {
                if (!testing) {
                    testing = true
                    scope.launch {
                        SelfTest.run(ctx)
                        testing = false
                    }
                }
            },
            enabled = vpnNow.status == VpnStatus.CONNECTED && !testing,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(if (testing) R.string.lg_test_running else R.string.lg_test), fontSize = 12.sp) }
        SwitchRow(stringResource(R.string.lg_auto), null, auto) { auto = it }
        if (shown.isEmpty()) {
            Text(stringResource(R.string.lg_empty), color = NX.Sub, fontSize = 13.sp)
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(shown) { e ->
                val c = when (e.level) {
                    LogLevel.INFO -> NX.Tx
                    LogLevel.WARN -> NX.Warn
                    LogLevel.ERROR -> NX.Err
                }
                Text(
                    fmt.format(java.util.Date(e.time)) + "  " + e.msg,
                    color = c,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HelpPage() {
    val ctx = LocalContext.current
    val failMsg = stringResource(R.string.h_open_fail)
    val open: (String) -> Unit = { url ->
        if (!openUrl(ctx, url)) {
            Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show()
        }
    }
    Button(
        onClick = { open(TELEGRAM_URL) },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
    ) {
        Text(stringResource(R.string.h_telegram))
    }
    NxCard(onClick = { open(TELEGRAM_URL) }) {
        Text(stringResource(R.string.h_contact), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("@NexoraLinkHubBot", color = NX.Sub, fontSize = 13.sp)
    }
    NxCard(onClick = { open(CHANNEL_URL) }) {
        Text(stringResource(R.string.h_channel), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.h_channel_sub), color = NX.Sub, fontSize = 13.sp)
    }
    NxCard(onClick = { open(TELEGRAM_URL) }) {
        Text(stringResource(R.string.h_report), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.h_report_sub), color = NX.Sub, fontSize = 13.sp)
    }
    NxCard {
        SectionTitle(stringResource(R.string.faq_title))
        FaqItem(stringResource(R.string.faq2_q1), stringResource(R.string.faq2_a1))
        FaqItem(stringResource(R.string.faq2_q2), stringResource(R.string.faq2_a2))
        FaqItem(stringResource(R.string.faq2_q3), stringResource(R.string.faq2_a3))
        FaqItem(stringResource(R.string.faq2_q4), stringResource(R.string.faq2_a4))
        FaqItem(stringResource(R.string.faq2_q5), stringResource(R.string.faq2_a5))
        FaqItem(stringResource(R.string.faq2_q6), stringResource(R.string.faq2_a6))
        FaqItem(stringResource(R.string.faq2_q7), stringResource(R.string.faq2_a7))
        FaqItem(stringResource(R.string.faq2_q8), stringResource(R.string.faq2_a8))
    }
}

@Composable
private fun FaqItem(q: String, a: String) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
            Text(q, color = NX.Tx, fontSize = 14.sp, textAlign = TextAlign.Start, modifier = Modifier.weight(1f))
        }
        if (open) {
            Text(
                a,
                color = NX.Sub,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun LegalPage(textRes: List<Int>) {
    val parts = textRes.map { stringResource(it) }
    val text = parts.joinToString("\n")
    NxCard {
        text.split("\n").forEach { line ->
            if (line.startsWith("# ")) {
                Spacer(Modifier.height(10.dp))
                Text(line.removePrefix("# "), color = NX.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            } else if (line.isNotBlank()) {
                Text(
                    line,
                    color = NX.Tx,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun AboutPage(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val failMsg = stringResource(R.string.h_open_fail)
    val open: (String) -> Unit = { url ->
        if (!openUrl(ctx, url)) {
            Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show()
        }
    }
    NxCard {
        Text("NEXORA CONNECT", color = NX.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("CONNECT THE FUTURE", color = NX.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.version, appVersion(ctx)), color = NX.Tx, fontSize = 14.sp)
    }
    NxCard(onClick = { onOpen("privacy") }) {
        Text(stringResource(R.string.ab_privacy), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    NxCard(onClick = { onOpen("terms") }) {
        Text(stringResource(R.string.ab_terms), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    NxCard {
        SectionTitle(stringResource(R.string.ab_licenses))
        Text(stringResource(R.string.ab_licenses_val2), color = NX.Sub, fontSize = 13.sp)
    }
    NxCard(onClick = { open(TELEGRAM_URL) }) {
        Text(stringResource(R.string.ab_support), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(TELEGRAM_URL, color = NX.Gold, fontSize = 13.sp)
    }
    NxCard(onClick = { open(CHANNEL_URL) }) {
        Text(stringResource(R.string.h_channel), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(CHANNEL_URL, color = NX.Gold, fontSize = 13.sp)
    }
    Text(stringResource(R.string.ab_copyright), color = NX.Sub, fontSize = 12.sp)
}
