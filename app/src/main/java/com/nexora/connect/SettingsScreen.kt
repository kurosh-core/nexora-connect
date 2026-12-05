package com.nexora.connect

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Build as BuildIcon
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val TELEGRAM_URL = "https://t.me/NexoraLinkHubBot"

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
    "guardian" -> R.string.cat_guardian
    "security" -> R.string.cat_security
    "devices" -> R.string.cat_devices
    "data" -> R.string.cat_data
    "advanced" -> R.string.cat_advanced
    "dns" -> R.string.cat_dns
    "language" -> R.string.cat_language
    "notifications" -> R.string.cat_notifications
    "help" -> R.string.cat_help
    else -> R.string.cat_about
}

@Composable
fun SettingsScreen() {
    var page by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = page.isNotEmpty()) { page = "" }

    if (page.isEmpty()) {
        SettingsHome { page = it }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { page = "" }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = NX.Gold
                    )
                }
                Text(
                    stringResource(titleOf(page)),
                    color = NX.Tx,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    "guardian" -> GuardianPage()
                    "security" -> SecurityPage()
                    "devices" -> DevicesPage()
                    "data" -> DataPage()
                    "advanced" -> AdvancedPage()
                    "dns" -> DnsPage()
                    "language" -> LanguagePage()
                    "notifications" -> NotificationsPage()
                    "help" -> HelpPage()
                    else -> AboutPage()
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.s_title), color = NX.Tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.s_subtitle), color = NX.Sub, fontSize = 14.sp)

        NxCard {
            InfoLine(stringResource(R.string.s_account), stringResource(R.string.s_not_signed))
            InfoLine(stringResource(R.string.s_version_label), appVersion(ctx))
            InfoLine(
                stringResource(R.string.s_connection),
                stringResource(R.string.status_not_configured),
                NX.Warn
            )
        }

        CategoryItem(Icons.Filled.Star, R.string.cat_guardian, R.string.sub_guardian) { onOpen("guardian") }
        CategoryItem(Icons.Filled.Lock, R.string.cat_security, R.string.sub_security) { onOpen("security") }
        CategoryItem(Icons.Filled.Phone, R.string.cat_devices, R.string.sub_devices) { onOpen("devices") }
        CategoryItem(Icons.Filled.DateRange, R.string.cat_data, R.string.sub_data) { onOpen("data") }
        CategoryItem(Icons.Filled.BuildIcon, R.string.cat_advanced, R.string.sub_advanced) { onOpen("advanced") }
        CategoryItem(Icons.Filled.Search, R.string.cat_dns, R.string.sub_dns) { onOpen("dns") }

        Spacer(Modifier.height(4.dp))

        CategoryItem(Icons.Filled.Place, R.string.cat_language, R.string.sub_language) { onOpen("language") }
        CategoryItem(Icons.Filled.Notifications, R.string.cat_notifications, R.string.sub_notifications) { onOpen("notifications") }
        CategoryItem(Icons.Filled.Email, R.string.cat_help, R.string.sub_help) { onOpen("help") }
        CategoryItem(Icons.Filled.Info, R.string.cat_about, R.string.sub_about) { onOpen("about") }
    }
}

@Composable
private fun CategoryItem(icon: ImageVector, titleRes: Int, subRes: Int, onClick: () -> Unit) {
    NxCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).background(NX.Gold.copy(alpha = 0.15f), CircleShape),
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
private fun GuardianPage() {
    val ctx = LocalContext.current
    val na = stringResource(R.string.unavailable)
    Note(stringResource(R.string.g_note))

    NxCard {
        SectionTitle(stringResource(R.string.g_status))
        InfoLine(stringResource(R.string.g_route), "-")
        InfoLine(stringResource(R.string.g_health), na)
        InfoLine(stringResource(R.string.g_latency), na)
        InfoLine(stringResource(R.string.g_monitoring), na)
        InfoLine(stringResource(R.string.g_recommend), na)
        InfoLine(stringResource(R.string.g_switching), na)
    }

    NxCard {
        PrefSwitch("g_auto", false, stringResource(R.string.g_auto))
        PrefSwitch("g_recovery", false, stringResource(R.string.g_recovery))
    }

    NxCard {
        SectionTitle(stringResource(R.string.g_pref))
        PrefChoice(
            "g_pref", "balanced",
            listOf(
                "lowest" to stringResource(R.string.g_lowest),
                "stable" to stringResource(R.string.g_stable),
                "balanced" to stringResource(R.string.g_balanced)
            )
        )
    }

    NxCard {
        SectionTitle(stringResource(R.string.g_sens))
        PrefChoice(
            "g_sens", "med",
            listOf(
                "low" to stringResource(R.string.lvl_low),
                "med" to stringResource(R.string.lvl_med),
                "high" to stringResource(R.string.lvl_high)
            )
        )
    }

    NxCard {
        SectionTitle(stringResource(R.string.g_cooldown))
        var cd by remember { mutableFloatStateOf(Prefs.getInt(ctx, "g_cooldown", 30).toFloat()) }
        Text(stringResource(R.string.g_cooldown_value, cd.toInt()), color = NX.Tx, fontSize = 14.sp)
        Slider(
            value = cd,
            onValueChange = { cd = it },
            onValueChangeFinished = { Prefs.putInt(ctx, "g_cooldown", cd.toInt()) },
            valueRange = 5f..120f,
            colors = SliderDefaults.colors(
                thumbColor = NX.Gold,
                activeTrackColor = NX.Gold,
                inactiveTrackColor = NX.Navy
            )
        )
    }

    NxCard {
        SectionTitle(stringResource(R.string.g_history))
        Text(stringResource(R.string.g_history_empty), color = NX.Sub, fontSize = 14.sp)
    }
}

@Composable
private fun SecurityPage() {
    val ctx = LocalContext.current
    val bioText = when (BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
        BiometricManager.BIOMETRIC_SUCCESS -> stringResource(R.string.sec_bio_ok)
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> stringResource(R.string.sec_bio_nohw)
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> stringResource(R.string.sec_bio_none)
        else -> stringResource(R.string.sec_bio_other)
    }

    NxCard {
        SectionTitle(stringResource(R.string.sec_biometric))
        Text(bioText, color = NX.Tx, fontSize = 14.sp)
    }
    NxCard {
        InfoLine(stringResource(R.string.sec_lock), stringResource(R.string.sec_lock_na))
    }
    NxCard {
        SectionTitle(stringResource(R.string.sec_session))
        Text(stringResource(R.string.sec_session_none), color = NX.Sub, fontSize = 14.sp)
    }
    NxCard {
        PrefSwitch("diag_share", false, stringResource(R.string.sec_diag), stringResource(R.string.sec_diag_note))
    }
    NxCard {
        SectionTitle(stringResource(R.string.sec_logout))
        Text(stringResource(R.string.sec_logout_na), color = NX.Sub, fontSize = 14.sp)
    }
}

@Composable
private fun DevicesPage() {
    Note(stringResource(R.string.d_note))
    NxCard {
        InfoLine(stringResource(R.string.d_max), "5", NX.Gold)
        InfoLine(stringResource(R.string.d_registered), "-")
        InfoLine(stringResource(R.string.d_available), "-")
    }
    NxCard {
        SectionTitle(stringResource(R.string.d_this))
        Text(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, color = NX.Tx, fontSize = 15.sp)
    }
    Button(
        onClick = {},
        enabled = false,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
    ) {
        Text(stringResource(R.string.d_refresh))
    }
}

@Composable
private fun DataPage() {
    Note(stringResource(R.string.u_note))
    NxCard {
        Text(stringResource(R.string.u_na), color = NX.Tx, fontSize = 15.sp)
    }
    Button(
        onClick = {},
        enabled = false,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
    ) {
        Text(stringResource(R.string.d_refresh))
    }
}

@Composable
private fun AdvancedPage() {
    val ctx = LocalContext.current
    Note(stringResource(R.string.a_note))

    NxCard {
        PrefSwitch("a_auto", false, stringResource(R.string.a_auto))
        PrefSwitch("a_launch", false, stringResource(R.string.a_launch))

        var reconnect by remember { mutableStateOf(Prefs.getBool(ctx, "a_reconnect", true)) }
        var askOff by remember { mutableStateOf(false) }
        SwitchRow(stringResource(R.string.a_reconnect), null, reconnect) { on ->
            if (on) {
                reconnect = true
                Prefs.putBool(ctx, "a_reconnect", true)
            } else {
                askOff = true
            }
        }
        if (askOff) {
            AlertDialog(
                onDismissRequest = { askOff = false },
                title = { Text(stringResource(R.string.a_confirm_title)) },
                text = { Text(stringResource(R.string.a_confirm_msg)) },
                confirmButton = {
                    TextButton(onClick = {
                        reconnect = false
                        Prefs.putBool(ctx, "a_reconnect", false)
                        askOff = false
                    }) { Text(stringResource(R.string.confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { askOff = false }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
    }

    NxCard {
        SectionTitle(stringResource(R.string.a_timeout))
        PrefChoice(
            "a_timeout", "20",
            listOf(
                "10" to stringResource(R.string.sec_unit, 10),
                "20" to stringResource(R.string.sec_unit, 20),
                "30" to stringResource(R.string.sec_unit, 30)
            )
        )
    }

    NxCard {
        SectionTitle(stringResource(R.string.a_protocol))
        Text(stringResource(R.string.a_protocol_na), color = NX.Sub, fontSize = 14.sp)
    }

    NxCard {
        InfoLine(stringResource(R.string.a_killswitch), stringResource(R.string.a_not_supported))
        InfoLine(stringResource(R.string.a_split), stringResource(R.string.a_not_supported))
    }

    NxCard {
        SectionTitle(stringResource(R.string.a_diag))
        var tick by remember { mutableIntStateOf(0) }
        val netRes = remember(tick) {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> R.string.net_none
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> R.string.net_wifi
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> R.string.net_cell
                else -> R.string.net_other
            }
        }
        InfoLine(stringResource(R.string.a_net), stringResource(netRes), NX.Tx)
        TextButton(onClick = { tick = tick + 1 }) {
            Text(stringResource(R.string.d_refresh), color = NX.Gold)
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
        Text(stringResource(R.string.dns_status), color = NX.Sub, fontSize = 13.sp)
    }
}

@Composable
private fun LanguagePage() {
    val ctx = LocalContext.current
    val saved = Prefs.getString(ctx, "lang", "")
    val current = if (saved.isEmpty()) ctx.resources.configuration.locales[0].language else saved
    Note(stringResource(R.string.l_note), NX.Gold)
    NxCard {
        ChoiceRow(
            listOf("en" to "English", "fa" to "فارسی"),
            current
        ) { lang ->
            if (lang != current) {
                Prefs.putString(ctx, "lang", lang)
                ctx.findActivity()?.recreate()
            }
        }
    }
}

@Composable
private fun NotificationsPage() {
    Note(stringResource(R.string.n_note))
    NxCard {
        PrefSwitch("n_connected", true, stringResource(R.string.n_connected))
        PrefSwitch("n_interrupt", true, stringResource(R.string.n_interrupt))
        PrefSwitch("n_guardian", true, stringResource(R.string.n_guardian))
        PrefSwitch("n_expiry", true, stringResource(R.string.n_expiry))
        PrefSwitch("n_security", true, stringResource(R.string.n_security))
    }
}

@Composable
private fun HelpPage() {
    val ctx = LocalContext.current
    val failMsg = stringResource(R.string.h_open_fail)
    val open = {
        if (!openUrl(ctx, TELEGRAM_URL)) {
            Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show()
        }
    }

    Button(
        onClick = { open() },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
    ) {
        Text(stringResource(R.string.h_telegram))
    }

    NxCard(onClick = { open() }) {
        Text(stringResource(R.string.h_contact), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("@NexoraLinkHubBot", color = NX.Sub, fontSize = 13.sp)
    }

    NxCard(onClick = { open() }) {
        Text(stringResource(R.string.h_report), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.h_report_sub), color = NX.Sub, fontSize = 13.sp)
    }

    NxCard {
        SectionTitle(stringResource(R.string.h_faq))
        FaqItem(stringResource(R.string.h_q1), stringResource(R.string.h_a1))
        FaqItem(stringResource(R.string.h_q2), stringResource(R.string.h_a2))
        FaqItem(stringResource(R.string.h_q3), stringResource(R.string.h_a3))
    }
}

@Composable
private fun FaqItem(q: String, a: String) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
            Text(q, color = NX.Tx, fontSize = 14.sp, modifier = Modifier.weight(1f))
        }
        if (open) {
            Text(a, color = NX.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun AboutPage() {
    val ctx = LocalContext.current
    val failMsg = stringResource(R.string.h_open_fail)
    NxCard {
        Text("NEXORA CONNECT", color = NX.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("CONNECT THE FUTURE", color = NX.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.version, appVersion(ctx)), color = NX.Tx, fontSize = 14.sp)
    }
    NxCard {
        InfoLine(stringResource(R.string.ab_privacy), stringResource(R.string.ab_not_published))
        InfoLine(stringResource(R.string.ab_terms), stringResource(R.string.ab_not_published))
    }
    NxCard {
        SectionTitle(stringResource(R.string.ab_licenses))
        Text(stringResource(R.string.ab_licenses_val), color = NX.Sub, fontSize = 13.sp)
    }
    NxCard(onClick = {
        if (!openUrl(ctx, TELEGRAM_URL)) {
            Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show()
        }
    }) {
        Text(stringResource(R.string.ab_support), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(TELEGRAM_URL, color = NX.Gold, fontSize = 13.sp)
    }
    Text(stringResource(R.string.ab_copyright), color = NX.Sub, fontSize = 12.sp)
}
