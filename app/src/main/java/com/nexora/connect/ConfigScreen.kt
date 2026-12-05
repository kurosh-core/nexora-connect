package com.nexora.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun readLimited(ctx: Context, uri: Uri): String? {
    val stream = ctx.contentResolver.openInputStream(uri) ?: return null
    stream.bufferedReader().use { r ->
        val sb = StringBuilder()
        val buf = CharArray(8192)
        var n = r.read(buf)
        while (n >= 0) {
            sb.append(buf, 0, n)
            if (sb.length > 2000000) return null
            n = r.read(buf)
        }
        return sb.toString()
    }
}

private fun subErrRes(key: String): Int = when (key) {
    "cf_err_sub_status" -> R.string.cf_err_sub_status
    "cf_err_sub_big" -> R.string.cf_err_sub_big
    else -> R.string.cf_err_sub_network
}

@Composable
private fun reasonText(e: ParseResult.Err): String = when (e.key) {
    "pr_scheme" -> stringResource(R.string.pr_scheme, e.arg)
    "pr_uri" -> stringResource(R.string.pr_uri)
    "pr_uuid" -> stringResource(R.string.pr_uuid)
    "pr_port" -> stringResource(R.string.pr_port)
    "pr_host" -> stringResource(R.string.pr_host)
    "pr_transport" -> stringResource(R.string.pr_transport, e.arg)
    "pr_security" -> stringResource(R.string.pr_security, e.arg)
    "pr_param" -> stringResource(R.string.pr_param, e.arg)
    "pr_cipher" -> stringResource(R.string.pr_cipher, e.arg)
    "pr_json" -> stringResource(R.string.pr_json)
    "pr_no_outbound" -> stringResource(R.string.pr_no_outbound)
    else -> stringResource(R.string.pr_not_config)
}

@Composable
fun ConfigScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msgRes by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<List<ParseResult>>(emptyList()) }
    var sort by rememberSaveable { mutableStateOf("manual") }
    var measuring by remember { mutableStateOf(setOf<String>()) }
    var geoBusy by remember { mutableStateOf(setOf<String>()) }
    var geoFailed by remember { mutableStateOf(setOf<String>()) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var consentFor by remember { mutableStateOf<List<String>?>(null) }
    var qrId by remember { mutableStateOf<String?>(null) }

    val reload: () -> Unit = { profiles = ProfileStore.load(ctx) }

    val testIds: (List<String>) -> Unit = { ids ->
        val todo = ids.filter { id ->
            id !in measuring && profiles.any { it.id == id && it.host.isNotEmpty() && it.port > 0 }
        }
        if (todo.isNotEmpty()) {
            measuring = measuring + todo
            scope.launch {
                for (id in todo) {
                    val p = profiles.firstOrNull { it.id == id }
                    if (p != null) {
                        val l = Net.measure(p.host, p.port)
                        ProfileStore.update(ctx, id) { it.copy(latency = l) }
                        reload()
                    }
                    measuring = measuring - id
                }
            }
        }
    }

    val geoRun: (List<String>) -> Unit = { ids ->
        val todo = ids.filter { id -> id !in geoBusy && profiles.any { it.id == id && it.host.isNotEmpty() } }
        if (todo.isNotEmpty()) {
            geoBusy = geoBusy + todo
            geoFailed = geoFailed - todo.toSet()
            scope.launch {
                for (id in todo) {
                    val p = profiles.firstOrNull { it.id == id }
                    if (p != null) {
                        val g = Net.geolocate(p.host)
                        if (g != null) {
                            ProfileStore.update(ctx, id) { it.copy(geo = g) }
                            reload()
                        } else {
                            geoFailed = geoFailed + id
                        }
                    }
                    geoBusy = geoBusy - id
                }
            }
        }
    }

    val requestGeo: (List<String>, Boolean) -> Unit = { ids, explicit ->
        when (Prefs.getString(ctx, "geo_consent", "")) {
            "yes" -> geoRun(ids)
            "" -> consentFor = ids
            else -> if (explicit) consentFor = ids
        }
    }

    val process: (String) -> Unit = { text ->
        val t = text.trim()
        msgRes = null
        if (t.isEmpty()) {
            msgRes = R.string.cf_err_empty
        } else if (t.startsWith("http://", ignoreCase = true)) {
            msgRes = R.string.cf_err_http
        } else if (t.startsWith("https://", ignoreCase = true) && !t.any { it.isWhitespace() }) {
            busy = true
            scope.launch {
                val r = Net.fetchSubscription(t)
                busy = false
                val body = r.first
                if (body == null) {
                    msgRes = subErrRes(r.second)
                } else {
                    pending = ConfigParser.parseSubscriptionBody(body)
                    if (pending.isEmpty()) msgRes = R.string.cf_err_nothing
                }
            }
        } else {
            pending = ConfigParser.parseText(t)
            if (pending.isEmpty()) msgRes = R.string.cf_err_nothing
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { res ->
        val c = res.contents
        if (c != null) process(c)
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val t = withContext(Dispatchers.IO) {
                    try { readLimited(ctx, uri) } catch (e: Exception) { null }
                }
                if (t == null) msgRes = R.string.cf_err_file else process(t)
            }
        }
    }

    val save: () -> Unit = {
        val ok = pending.filterIsInstance<ParseResult.Ok>().map { it.p }
        val ids = ProfileStore.addAll(ctx, ok)
        reload()
        pending = emptyList()
        input = ""
        if (ids.size <= 20) {
            testIds(ids)
            requestGeo(ids, false)
        }
    }

    val shown = when (sort) {
        "latency" -> profiles.sortedBy { p -> p.latency?.takeIf { it.state == "ok" }?.avgMs ?: Int.MAX_VALUE }
        "name" -> profiles.sortedBy { it.name.lowercase() }
        else -> profiles
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.nav_configs), color = NX.Tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)

        msgRes?.let { m -> Note(stringResource(m), NX.Err) }

        NxCard {
            SectionTitle(stringResource(R.string.cf_add))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(stringResource(R.string.cf_hint), fontSize = 12.sp) },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: ""
                        input = t
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.cf_paste), maxLines = 1) }
                Button(
                    onClick = { process(input) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.cf_import), maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scanLauncher.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setBeepEnabled(false)
                                .setOrientationLocked(false)
                                .setCaptureActivity(PortraitCaptureActivity::class.java)
                                .setPrompt("")
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.cf_scan), maxLines = 1) }
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.cf_file), maxLines = 1) }
            }
        }

        if (pending.isNotEmpty()) {
            val oks = pending.filterIsInstance<ParseResult.Ok>()
            NxCard {
                SectionTitle(stringResource(R.string.cf_preview))
                pending.take(20).forEach { r ->
                    when (r) {
                        is ParseResult.Ok -> Text(
                            r.p.name + "  " + r.p.protocol.uppercase() + "  " + r.p.host + ":" + r.p.port,
                            color = NX.Ok, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)
                        )
                        is ParseResult.Err -> Text(
                            reasonText(r), color = NX.Err, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
                if (pending.size > 20) {
                    Text(stringResource(R.string.cf_more, pending.size - 20), color = NX.Sub, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pending = emptyList() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.cancel), maxLines = 1)
                    }
                    Button(
                        onClick = save,
                        enabled = oks.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
                    ) { Text(stringResource(R.string.cf_save, oks.size), maxLines = 1) }
                }
            }
        }

        if (profiles.isNotEmpty()) {
            Note(stringResource(R.string.cf_engine_note), NX.Gold)
            ChoiceRow(
                listOf(
                    "manual" to stringResource(R.string.cf_sort_manual),
                    "latency" to stringResource(R.string.cf_sort_latency),
                    "name" to stringResource(R.string.cf_sort_name)
                ),
                sort
            ) { sort = it }
            TextButton(onClick = { testIds(profiles.map { it.id }) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cf_ping_all), color = NX.Gold)
            }
        }

        if (profiles.isEmpty()) {
            NxCard { Text(stringResource(R.string.cf_empty), color = NX.Sub, fontSize = 14.sp) }
        }

        shown.forEach { p ->
            ProfileCard(
                p = p,
                measuring = p.id in measuring,
                geoBusy = p.id in geoBusy,
                geoFailed = p.id in geoFailed,
                showMove = sort == "manual",
                onTest = { testIds(listOf(p.id)) },
                onGeo = { requestGeo(listOf(p.id), true) },
                onPrefer = { ProfileStore.setPreferred(ctx, p.id); reload() },
                onCopy = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("config", p.raw))
                    Toast.makeText(ctx, ctx.getString(R.string.cf_copied), Toast.LENGTH_SHORT).show()
                },
                onRename = { renameText = p.name; renameId = p.id },
                onShare = {
                    val i = Intent(Intent.ACTION_SEND)
                    i.type = "text/plain"
                    i.putExtra(Intent.EXTRA_TEXT, p.raw)
                    ctx.startActivity(Intent.createChooser(i, null))
                },
                onDelete = { deleteId = p.id },
                onQr = { qrId = p.id },
                onUp = { ProfileStore.move(ctx, p.id, -1); reload() },
                onDown = { ProfileStore.move(ctx, p.id, 1); reload() }
            )
        }
    }

    if (renameId != null) {
        AlertDialog(
            onDismissRequest = { renameId = null },
            title = { Text(stringResource(R.string.cf_rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(60) },
                    label = { Text(stringResource(R.string.cf_name)) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = renameId
                    if (id != null && renameText.isNotBlank()) {
                        ProfileStore.update(ctx, id) { it.copy(name = renameText.trim()) }
                        reload()
                    }
                    renameId = null
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { renameId = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (deleteId != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.cf_delete_title)) },
            text = { Text(stringResource(R.string.cf_delete_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    val id = deleteId
                    if (id != null) {
                        ProfileStore.delete(ctx, id)
                        reload()
                    }
                    deleteId = null
                }) { Text(stringResource(R.string.cf_delete), color = NX.Err) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    val qp = profiles.firstOrNull { it.id == qrId }
    if (qrId != null && qp != null) {
        QrDialog(qp.name, qp.raw) { qrId = null }
    }

    val cf = consentFor
    if (cf != null) {
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text(stringResource(R.string.cf_consent_title)) },
            text = { Text(stringResource(R.string.cf_consent_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    Prefs.putString(ctx, "geo_consent", "yes")
                    consentFor = null
                    geoRun(cf)
                }) { Text(stringResource(R.string.cf_allow)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    Prefs.putString(ctx, "geo_consent", "no")
                    consentFor = null
                }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun RowScope.MiniBtn(text: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        Text(text, color = if (enabled) color else NX.Sub, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun ProfileCard(
    p: Profile,
    measuring: Boolean,
    geoBusy: Boolean,
    geoFailed: Boolean,
    showMove: Boolean,
    onTest: () -> Unit,
    onGeo: () -> Unit,
    onPrefer: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onQr: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    val hasHost = p.host.isNotEmpty() && p.port > 0
    NxCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(p.name, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(
                    p.protocol.uppercase() + (if (hasHost) "   " + p.host + ":" + p.port else ""),
                    color = NX.Sub, fontSize = 12.sp, maxLines = 2
                )
            }
            if (p.preferred) {
                Text(stringResource(R.string.cf_preferred), color = NX.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))

        val l = p.latency
        val latText = when {
            measuring -> stringResource(R.string.cf_measuring)
            l == null -> stringResource(R.string.cf_not_tested)
            l.state == "ok" -> stringResource(R.string.cf_available, l.avgMs, l.minMs, l.maxMs, l.lossPct)
            l.state == "timeout" -> stringResource(R.string.cf_timeout)
            else -> stringResource(R.string.cf_unreachable)
        }
        val latColor = when {
            measuring -> NX.Gold
            l == null -> NX.Sub
            l.state == "ok" -> NX.Ok
            else -> NX.Err
        }
        Text(stringResource(R.string.cf_lat_label), color = NX.Sub, fontSize = 11.sp)
        Text(latText, color = latColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (l != null && l.at > 0 && !measuring) {
            val t = SimpleDateFormat("HH:mm", Locale.US).format(Date(l.at))
            Text(stringResource(R.string.cf_tested_at, t), color = NX.Sub, fontSize = 11.sp)
        }

        Spacer(Modifier.height(8.dp))
        val g = p.geo
        if (geoBusy) {
            Text(stringResource(R.string.cf_measuring), color = NX.Gold, fontSize = 13.sp)
        } else if (g != null) {
            Text(g.flag + " " + g.country, color = NX.Tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            val area = listOf(g.city, g.region).filter { it.isNotBlank() }.joinToString(", ")
            if (area.isNotEmpty()) {
                Text(stringResource(R.string.cf_geo_city, area), color = NX.Sub, fontSize = 12.sp)
            }
            Text(stringResource(R.string.cf_geo_ip, g.ip), color = NX.Sub, fontSize = 12.sp)
            Text(stringResource(R.string.cf_geo_source, g.source), color = NX.Sub, fontSize = 11.sp)
        } else if (geoFailed) {
            Text(stringResource(R.string.cf_geo_unavailable), color = NX.Sub, fontSize = 13.sp)
        }

        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            MiniBtn(stringResource(R.string.cf_test), NX.Gold, hasHost && !measuring, onTest)
            MiniBtn(stringResource(R.string.cf_location), NX.Gold, hasHost && !geoBusy, onGeo)
            MiniBtn(stringResource(R.string.cf_prefer), NX.Gold, !p.preferred, onPrefer)
            MiniBtn(stringResource(R.string.cf_copy), NX.Tx, true, onCopy)
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            MiniBtn("QR", NX.Gold, true, onQr)
            MiniBtn(stringResource(R.string.cf_rename), NX.Tx, true, onRename)
            MiniBtn(stringResource(R.string.cf_share), NX.Tx, true, onShare)
            MiniBtn(stringResource(R.string.cf_delete), NX.Err, true, onDelete)
        }
        if (showMove) {
            Row(modifier = Modifier.fillMaxWidth()) {
                MiniBtn(stringResource(R.string.cf_up), NX.Sub, true, onUp)
                MiniBtn(stringResource(R.string.cf_down), NX.Sub, true, onDown)
            }
        }
    }
}
