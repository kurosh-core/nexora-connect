package com.nexora.connect

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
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
    "dns" -> R.string.cat_dns
    "language" -> R.string.cat_language
    "help" -> R.string.cat_help
    "privacy" -> R.string.ab_privacy
    "terms" -> R.string.ab_terms
    else -> R.string.cat_about
}

@Composable
fun SettingsScreen() {
    var page by rememberSaveable { mutableStateOf("") }
    val goBack: () -> Unit = {
        page = if (page == "privacy" || page == "terms") "about" else ""
    }
    BackHandler(enabled = page.isNotEmpty()) { goBack() }

    if (page.isEmpty()) {
        SettingsHome { page = it }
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
                Text(stringResource(titleOf(page)), color = NX.Tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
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
                    "dns" -> DnsPage()
                    "language" -> LanguagePage()
                    "help" -> HelpPage()
                    "privacy" -> LegalPage(R.string.legal_privacy)
                    "terms" -> LegalPage(R.string.legal_terms)
                    else -> AboutPage { page = it }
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
            InfoLine(stringResource(R.string.s_version_label), appVersion(ctx))
        }
        CategoryItem(Icons.Filled.Search, R.string.cat_dns, R.string.sub_dns) { onOpen("dns") }
        CategoryItem(Icons.Filled.Place, R.string.cat_language, R.string.sub_language) { onOpen("language") }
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
        ChoiceRow(listOf("en" to "English", "fa" to "فارسی"), current) { lang ->
            if (lang != current) {
                Prefs.putString(ctx, "lang", lang)
                ctx.findActivity()?.recreate()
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
        FaqItem(stringResource(R.string.faq_q1), stringResource(R.string.faq_a1))
        FaqItem(stringResource(R.string.faq_q2), stringResource(R.string.faq_a2))
        FaqItem(stringResource(R.string.faq_q3), stringResource(R.string.faq_a3))
        FaqItem(stringResource(R.string.faq_q4), stringResource(R.string.faq_a4))
        FaqItem(stringResource(R.string.faq_q5), stringResource(R.string.faq_a5))
        FaqItem(stringResource(R.string.faq_q6b), stringResource(R.string.faq_a6b))
        FaqItem(stringResource(R.string.faq_q7), stringResource(R.string.faq_a7))
        FaqItem(stringResource(R.string.faq_q8), stringResource(R.string.faq_a8))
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
private fun LegalPage(textRes: Int) {
    val text = stringResource(textRes)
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
