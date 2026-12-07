package com.nexora.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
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

private fun decodeQr(ctx: Context, uri: Uri): String? {
    return try {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val big = maxOf(bounds.outWidth, bounds.outHeight)
        val opts = BitmapFactory.Options()
        opts.inSampleSize = if (big > 1600) big / 1600 else 1
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        val hints = HashMap<DecodeHintType, Any>()
        hints[DecodeHintType.POSSIBLE_FORMATS] = listOf(BarcodeFormat.QR_CODE)
        hints[DecodeHintType.TRY_HARDER] = true
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (e: Exception) {
        null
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
    val vpn by VpnState.flow.collectAsState()
    val locked = vpn.status != VpnStatus.DISCONNECTED && vpn.status != VpnStatus.ERROR

    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("default") }
    var busy by remember { mutableStateOf(false) }
    var msgRes by remember { mutableStateOf<Int?>(null) }
    var infoText by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<ParseResult>>(emptyList()) }
    var measuring by remember { mutableStateOf(setOf<String>()) }
    var geoBusy by remember { mutableStateOf(setOf<String>()) }
    var geoFailed by remember { mutableStateOf(setOf<String>()) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var consentFor by remember { mutableStateOf<List<String>?>(null) }
    var qrId by remember { mutableStateOf<String?>(null) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var shareId by remember { mutableStateOf<String?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var showSub by remember { mutableStateOf(false) }
    var subText by remember { mutableStateOf("") }
    var probing by remember { mutableStateOf(false) }

    val reload: () -> Unit = { profiles = ProfileStore.load(ctx) }

    val testIds: (List<String>) -> Unit = { ids ->
        val todo = ids.filter { id ->
            id !in measuring && profiles.any { it.id == id && it.host.isNotEmpty() && it.port > 0 }
        }
        if (todo.isNotEmpty() && !locked) {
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

    val probeTunnel: () -> Unit = {
        if (!probing) {
            probing = true
            scope.launch {
                val p = withContext(Dispatchers.IO) { TunnelProbe.measure(4) }
                if (p != null) {
                    VpnState.update {
                        it.copy(pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs, pingLossPct = p.lossPct)
                    }
                }
                probing = false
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
        infoText = null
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
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val t = withContext(Dispatchers.IO) { decodeQr(ctx, uri) }
                if (t == null) msgRes = R.string.cf_qr_none else process(t)
            }
        }
    }

    val save: () -> Unit = {
        val ok = pending.filterIsInstance<ParseResult.Ok>().map { it.p }
        val ids = ProfileStore.addAll(ctx, ok)
        reload()
        pending = emptyList()
        val dup = ok.size - ids.size
        infoText = if (dup > 0) ctx.getString(R.string.cf_dup, dup) else ctx.getString(R.string.cf_added, ids.size)
        if (ids.isNotEmpty() && ids.size <= 20) {
            testIds(ids)
            requestGeo(ids, false)
        }
    }

    // Configs that have no country yet get their flag automatically (only if lookups were allowed).
    LaunchedEffect(Unit) {
        if (Prefs.getString(ctx, "geo_consent", "") == "yes") {
            val missing = profiles.filter { it.geo == null && it.host.isNotEmpty() }.map { it.id }.take(20)
            if (missing.isNotEmpty()) geoRun(missing)
        }
    }

    val q = query.trim().lowercase()
    val filtered = if (q.isEmpty()) profiles else profiles.filter { p ->
        p.name.lowercase().contains(q) || p.host.lowercase().contains(q) ||
            p.protocol.contains(q) || (p.geo?.country ?: "").lowercase().contains(q)
    }
    val shown = when (sort) {
        "ping" -> filtered.sortedBy { p -> p.latency?.takeIf { it.state == "ok" }?.avgMs ?: Int.MAX_VALUE }
        "az" -> filtered.sortedBy { it.name.lowercase() }
        else -> filtered
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nav_configs),
                color = NX.Tx,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = NX.Gold, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            Button(
                onClick = { showImport = true },
                enabled = !locked && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
            ) { Text(stringResource(R.string.cf_add_btn)) }
        }

        if (locked) Note(stringResource(R.string.cf_locked), NX.Warn)
        msgRes?.let { m -> Note(stringResource(m), NX.Err) }
        infoText?.let { t -> Note(t, NX.Gold) }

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
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.cf_search), fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            ChoiceRow(
                listOf(
                    "default" to stringResource(R.string.cf_sort_default),
                    "ping" to stringResource(R.string.cf_sort_ping),
                    "az" to stringResource(R.string.cf_sort_az)
                ),
                sort
            ) { sort = it }
            TextButton(
                onClick = { testIds(profiles.map { it.id }) },
                enabled = !locked,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.cf_ping_all), color = if (locked) NX.Sub else NX.Gold) }
        } else {
            NxCard { Text(stringResource(R.string.cf_empty), color = NX.Sub, fontSize = 14.sp) }
        }

        shown.forEach { p ->
            val isActive = locked && vpn.profileId == p.id
            ProfileCard(
                p = p,
                isActive = isActive,
                connected = isActive && vpn.status == VpnStatus.CONNECTED,
                livePing = if (isActive) vpn.pingMs else -1,
                measuring = p.id in measuring || (isActive && probing),
                geoBusy = p.id in geoBusy,
                geoFailed = p.id in geoFailed,
                locked = locked,
                onSelect = { ProfileStore.setPreferred(ctx, p.id); reload() },
                onTest = { if (isActive) probeTunnel() else testIds(listOf(p.id)) },
                onQr = { qrId = p.id },
                onShare = { shareId = p.id },
                onRename = { renameText = p.name; renameId = p.id },
                onDetails = { detailId = p.id },
                onDelete = { deleteId = p.id },
                onLocation = { requestGeo(listOf(p.id), true) },
                onCopy = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("config", p.raw))
                    Toast.makeText(ctx, ctx.getString(R.string.cf_copied), Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text(stringResource(R.string.cf_menu_title)) },
            text = {
                Column {
                    TextButton(onClick = {
                        showImport = false
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: ""
                        if (t.isBlank()) msgRes = R.string.cf_clip_empty else process(t)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cf_imp_clip), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                    }
                    TextButton(onClick = {
                        showImport = false
                        scanLauncher.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setBeepEnabled(false)
                                .setOrientationLocked(false)
                                .setCaptureActivity(PortraitCaptureActivity::class.java)
                                .setPrompt("")
                        )
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cf_imp_scan), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                    }
                    TextButton(onClick = {
                        showImport = false
                        galleryLauncher.launch("image/*")
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cf_imp_gallery), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                    }
                    TextButton(onClick = {
                        showImport = false
                        fileLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cf_imp_file), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                    }
                    TextButton(onClick = {
                        showImport = false
                        subText = ""
                        showSub = true
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cf_imp_sub), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showImport = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (showSub) {
        AlertDialog(
            onDismissRequest = { showSub = false },
            title = { Text(stringResource(R.string.cf_sub_title)) },
            text = {
                OutlinedTextField(
                    value = subText,
                    onValueChange = { subText = it },
                    placeholder = { Text(stringResource(R.string.cf_sub_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSub = false
                    process(subText)
                }) { Text(stringResource(R.string.cf_import)) }
            },
            dismissButton = { TextButton(onClick = { showSub = false }) { Text(stringResource(R.string.cancel)) } }
        )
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

    val shareP = profiles.firstOrNull { it.id == shareId }
    if (shareId != null && shareP != null) {
        AlertDialog(
            onDismissRequest = { shareId = null },
            title = { Text(stringResource(R.string.cf_share_title)) },
            text = { Text(stringResource(R.string.cf_share_warn)) },
            confirmButton = {
                TextButton(onClick = {
                    val i = Intent(Intent.ACTION_SEND)
                    i.type = "text/plain"
                    i.putExtra(Intent.EXTRA_TEXT, shareP.raw)
                    shareId = null
                    ctx.startActivity(Intent.createChooser(i, null))
                }) { Text(stringResource(R.string.cf_share)) }
            },
            dismissButton = { TextButton(onClick = { shareId = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    val detP = profiles.firstOrNull { it.id == detailId }
    if (detailId != null && detP != null) {
        AlertDialog(
            onDismissRequest = { detailId = null },
            title = { Text(detP.name, maxLines = 2) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    InfoLine(stringResource(R.string.cf_d_protocol), ConfigParser.badge(detP), NX.Tx)
                    if (detP.host.isNotEmpty()) {
                        InfoLine(stringResource(R.string.cf_d_server), detP.host + ":" + detP.port, NX.Tx)
                    }
                    val g = detP.geo
                    if (g != null) {
                        InfoLine(stringResource(R.string.cf_location), g.flag + " " + g.country, NX.Tx)
                        InfoLine(stringResource(R.string.hm_server_ip), g.ip, NX.Tx)
                    }
                    val l = detP.latency
                    if (l != null && l.state == "ok") {
                        InfoLine(
                            stringResource(R.string.cf_d_tcp),
                            l.minMs.toString() + " / " + l.avgMs + " / " + l.maxMs + " ms",
                            NX.Tx
                        )
                        InfoLine(stringResource(R.string.cf_d_loss), l.lossPct.toString() + "%", NX.Tx)
                        InfoLine(stringResource(R.string.cf_d_dns), l.dnsMs.toString() + " ms", NX.Tx)
                        val t = SimpleDateFormat("HH:mm", Locale.US).format(Date(l.at))
                        InfoLine(stringResource(R.string.cf_tested_at, t), "", NX.Sub)
                    } else {
                        InfoLine(stringResource(R.string.cf_d_tcp), stringResource(R.string.cf_d_none), NX.Sub)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.cf_d_note), color = NX.Sub, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { detailId = null }) { Text(stringResource(R.string.qr_close)) } }
        )
    }

    val qrP = profiles.firstOrNull { it.id == qrId }
    if (qrId != null && qrP != null) {
        QrDialog(qrP.name, qrP.raw) { qrId = null }
    }

    val cf = consentFor
    if (cf != null) {
        AlertDialog(
            onDismissRequest = { consentFor = null },
            title = { Text(stringResource(R.string.cf_consent_title)) },
            text = { Text(stringResource(R.string.cf_consent_msg2)) },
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
private fun QrGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val u = size.minDimension / 7f
        val st = Stroke(width = u * 0.8f)
        drawRect(tint, Offset(0.4f * u, 0.4f * u), Size(2.2f * u, 2.2f * u), style = st)
        drawRect(tint, Offset(4.4f * u, 0.4f * u), Size(2.2f * u, 2.2f * u), style = st)
        drawRect(tint, Offset(0.4f * u, 4.4f * u), Size(2.2f * u, 2.2f * u), style = st)
        drawRect(tint, Offset(4.4f * u, 4.4f * u), Size(1.1f * u, 1.1f * u))
        drawRect(tint, Offset(5.9f * u, 5.9f * u), Size(1.1f * u, 1.1f * u))
    }
}

@Composable
private fun RowScope.InfoCol(label: String, value: String, color: Color) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, color = NX.Sub, fontSize = 11.sp, letterSpacing = 0.8.sp)
        Text(
            value,
            color = color,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProfileCard(
    p: Profile,
    isActive: Boolean,
    connected: Boolean,
    livePing: Int,
    measuring: Boolean,
    geoBusy: Boolean,
    geoFailed: Boolean,
    locked: Boolean,
    onSelect: () -> Unit,
    onTest: () -> Unit,
    onQr: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onLocation: () -> Unit,
    onCopy: () -> Unit
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(16.dp)
    val l = p.latency
    val g = p.geo
    val hasHost = p.host.isNotEmpty() && p.port > 0

    val statusText = when {
        measuring -> stringResource(R.string.cf_testing)
        connected -> stringResource(R.string.cf_online)
        l == null -> stringResource(R.string.cf_not_tested)
        l.state == "ok" -> stringResource(R.string.cf_online)
        l.state == "timeout" -> stringResource(R.string.cf_timeout)
        else -> stringResource(R.string.cf_unreachable)
    }
    val statusColor = when {
        measuring -> NX.Gold
        connected -> NX.Ok
        l == null -> NX.Sub
        l.state == "ok" -> NX.Ok
        else -> NX.Err
    }
    val pingText = when {
        livePing >= 0 -> livePing.toString() + " ms"
        l != null && l.state == "ok" -> l.avgMs.toString() + " ms"
        else -> "-"
    }
    val ipText = g?.ip ?: p.host

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = !locked, onClick = onSelect),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = NX.Card),
        border = BorderStroke(if (p.preferred) 1.5.dp else 1.dp, if (p.preferred) NX.Gold else NX.Border)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (g != null && g.code.isNotEmpty()) {
                    FlagBadge(g.code, g.flag, 28)
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        p.name,
                        color = NX.Tx,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(ConfigParser.badge(p), color = NX.Sub, fontSize = 13.sp, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                if (connected) {
                    Chip(stringResource(R.string.cf_connected_chip), NX.Ok)
                } else if (p.preferred) {
                    Chip(stringResource(R.string.cf_default_chip), NX.Gold)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = NX.Border)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                if (rtl) {
                    InfoCol(stringResource(R.string.cf_lbl_ping), pingText, NX.Tx)
                    InfoCol(stringResource(R.string.cf_lbl_ip), ipText, NX.Tx)
                    InfoCol(stringResource(R.string.cf_lbl_status), statusText, statusColor)
                } else {
                    InfoCol(stringResource(R.string.cf_lbl_status), statusText, statusColor)
                    InfoCol(stringResource(R.string.cf_lbl_ip), ipText, NX.Tx)
                    InfoCol(stringResource(R.string.cf_lbl_ping), pingText, NX.Tx)
                }
            }
            if (geoBusy) {
                Text(stringResource(R.string.cf_measuring), color = NX.Gold, fontSize = 12.sp)
            } else if (geoFailed && g == null) {
                Text(stringResource(R.string.cf_geo_unavailable), color = NX.Sub, fontSize = 12.sp)
            }
            Spacer(Modifier.height(4.dp))

            var menu by remember { mutableStateOf(false) }
            val moreBtn: @Composable () -> Unit = {
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cf_menu_more), tint = NX.Sub)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_test_conn)) },
                            enabled = hasHost && !measuring && (!locked || isActive),
                            onClick = { menu = false; onTest() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_server_location)) },
                            enabled = hasHost && !geoBusy,
                            onClick = { menu = false; onLocation() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_details)) },
                            onClick = { menu = false; onDetails() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_set_default)) },
                            enabled = !locked && !p.preferred,
                            onClick = { menu = false; onSelect() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_rename)) },
                            enabled = !locked,
                            onClick = { menu = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_copy)) },
                            onClick = { menu = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cf_delete), color = if (locked) NX.Sub else NX.Err) },
                            enabled = !locked,
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
            val shareBtn: @Composable () -> Unit = {
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.cf_share), tint = NX.Sub)
                }
            }
            val qrBtn: @Composable () -> Unit = {
                IconButton(onClick = onQr) { QrGlyph(NX.Sub) }
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // visual order on screen (left to right): More, Share, QR
                if (rtl) {
                    qrBtn()
                    shareBtn()
                    moreBtn()
                } else {
                    moreBtn()
                    shareBtn()
                    qrBtn()
                }
            }
        }
    }
}
