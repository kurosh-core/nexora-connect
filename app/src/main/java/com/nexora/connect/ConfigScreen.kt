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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

// Computed once per list change so scrolling stays smooth.
private class Metric(val score: Float?, val stab: Int, val jitter: Int, val label: String)

@Composable
fun ConfigScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val vpn by VpnState.flow.collectAsState()
    val locked = vpn.status != VpnStatus.DISCONNECTED && vpn.status != VpnStatus.ERROR
    val connect = rememberConnector()

    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var favs by remember { mutableStateOf(Favs.all(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var sort by rememberSaveable { mutableStateOf("default") }
    var busy by remember { mutableStateOf(false) }
    var msgRes by remember { mutableStateOf<Int?>(null) }
    var infoText by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<ParseResult>>(emptyList()) }
    var measuring by remember { mutableStateOf(setOf<String>()) }
    var testDone by remember { mutableIntStateOf(0) }
    var testTotal by remember { mutableIntStateOf(0) }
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
    var liveLat by remember { mutableStateOf<Map<String, Latency>>(emptyMap()) }

    val reload: () -> Unit = { profiles = ProfileStore.load(ctx) }

    // Tests the given servers (direct TCP connect time, jitter, loss) and stores real results.
    val testIds: (List<String>, Int) -> Unit = { ids, samples ->
        val todo = profiles.filter { p ->
            p.id in ids && p.id !in measuring && p.host.isNotEmpty() && p.port > 0
        }
        if (todo.isNotEmpty() && !locked) {
            measuring = measuring + todo.map { it.id }
            testDone = 0
            testTotal = todo.size
            scope.launch {
                val results = ArrayList<Pair<Profile, FullProbe>>()
                val staged = HashMap<String, Latency>()
                Health.testMany(todo, samples, 3000) { p, fp ->
                    // main thread: only light bookkeeping, the cards update in small batches
                    results.add(Pair(p, fp))
                    staged[p.id] = fp.latency
                    measuring = measuring - p.id
                    testDone += 1
                    if (testDone % 4 == 0 || testDone == testTotal) liveLat = HashMap(staged)
                }
                // one background pass does the encryption and disk writes
                withContext(Dispatchers.IO) {
                    for ((p, fp) in results) {
                        ProfileStore.update(ctx, p.id) { it.copy(latency = fp.latency) }
                        Health.record(ctx, p.id, fp)
                    }
                }
                profiles = withContext(Dispatchers.IO) { ProfileStore.load(ctx) }
                liveLat = emptyMap()
                tick += 1
                testTotal = 0
            }
        }
    }

    val probeTunnel: () -> Unit = {
        if (!probing) {
            probing = true
            scope.launch {
                val p = withContext(Dispatchers.IO) { TunnelProbe.measure(5) }
                if (p != null) {
                    VpnState.update {
                        it.copy(
                            pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs,
                            pingLossPct = p.lossPct
                        )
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
            testIds(ids, 4)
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

    val shownProfiles = remember(profiles, liveLat) {
        if (liveLat.isEmpty()) profiles else profiles.map { p -> liveLat[p.id]?.let { l -> p.copy(latency = l) } ?: p }
    }
    val metrics = remember(shownProfiles, tick) {
        val m = HashMap<String, Metric>(shownProfiles.size * 2)
        for (p in shownProfiles) {
            m[p.id] = Metric(Health.score(ctx, p), Health.stability(ctx, p.id), Health.jitterOf(ctx, p.id), Health.label(ctx, p))
        }
        m
    }
    val bestId = remember(shownProfiles, tick) { Health.best(ctx, shownProfiles)?.id }

    val shown = remember(shownProfiles, metrics, favs, query, filter, sort) {
        val q = query.trim().lowercase()
        val base = if (q.isEmpty()) shownProfiles else shownProfiles.filter { p ->
            p.name.lowercase().contains(q) || p.host.lowercase().contains(q) ||
                p.protocol.contains(q) || (p.geo?.country ?: "").lowercase().contains(q) ||
                (p.geo?.city ?: "").lowercase().contains(q)
        }
        val byFilter = when (filter) {
            "rec" -> base.filter { metrics[it.id]?.score != null }
                .sortedBy { metrics[it.id]?.score ?: Float.MAX_VALUE }.take(3)
            "fast" -> base.filter { it.latency?.state == "ok" }
                .sortedBy { it.latency?.avgMs ?: Int.MAX_VALUE }
            "fav" -> base.filter { it.id in favs }
            "stable" -> base.filter { (metrics[it.id]?.stab ?: -1) >= 70 }
            else -> base
        }
        when (sort) {
            "ping" -> byFilter.sortedBy { p -> p.latency?.takeIf { it.state == "ok" }?.avgMs ?: Int.MAX_VALUE }
            "stab" -> byFilter.sortedByDescending { metrics[it.id]?.stab ?: -1 }
            "az" -> byFilter.sortedBy { it.name.lowercase() }
            else -> byFilter
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = {
                    // Same server under a different name counts as a duplicate; the selected one is kept.
                    ProfileStore.load(ctx).sortedByDescending { it.preferred }.groupBy { it.raw.substringBefore('#') }
                        .values.forEach { same -> same.drop(1).forEach { ProfileStore.delete(ctx, it.id) } }
                    reload()
                }, enabled = !locked, modifier = Modifier.weight(1f)) { Text("🧹 حذف تکراری‌ها") }
                OutlinedButton(onClick = {
                    profiles.filter { it.latency?.state == "ok" }.minByOrNull { it.latency?.avgMs ?: Int.MAX_VALUE }
                        ?.let { ProfileStore.setPreferred(ctx, it.id) }
                    reload()
                }, enabled = !locked, modifier = Modifier.weight(1f)) { Text("⚡ انتخاب سریع‌ترین") }
            }
        }
        item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.u2_cfg_title),
                color = NX.Tx,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = NX.Cyan, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            IconButton(onClick = { showSearch = !showSearch; if (!showSearch) query = "" }) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cf_search), tint = NX.Tx)
            }
            IconButton(
                onClick = { testIds(profiles.map { it.id }, 4) },
                enabled = !locked && testTotal == 0
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.u2_refresh),
                    tint = if (locked) NX.Border else NX.Tx
                )
            }
            IconButton(onClick = { showImport = true }, enabled = !locked && !busy) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cf_add_btn),
                    tint = if (locked) NX.Border else NX.Cyan
                )
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.u2_search_hint), fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillChip(stringResource(R.string.u2_f_all), filter == "all") { filter = "all" }
            PillChip(stringResource(R.string.u2_f_rec), filter == "rec") { filter = "rec" }
            PillChip(stringResource(R.string.u2_f_fast), filter == "fast") { filter = "fast" }
            PillChip(stringResource(R.string.u2_f_fav), filter == "fav") { filter = "fav" }
            PillChip(stringResource(R.string.u2_f_stable), filter == "stable") { filter = "stable" }
        }
        ChoiceRow(
            listOf(
                "default" to stringResource(R.string.u2_sort_def),
                "ping" to stringResource(R.string.u2_sort_ping),
                "stab" to stringResource(R.string.u2_sort_stab),
                "az" to stringResource(R.string.u2_sort_name)
            ),
            sort
        ) { sort = it }

        if (testTotal > 0) {
            Note(stringResource(R.string.u2_testing_all, testDone, testTotal), NX.Cyan)
        }
        if (locked) Note(stringResource(R.string.cf_locked), NX.Warn)
        msgRes?.let { m -> Note(stringResource(m), NX.Err) }
        infoText?.let { t -> Note(t, NX.Cyan) }

        if (pending.isNotEmpty()) {
            val oks = pending.filterIsInstance<ParseResult.Ok>()
            NxCard(glow = true) {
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
                    GlowButton(
                        text = stringResource(R.string.cf_save, oks.size),
                        modifier = Modifier.weight(1f),
                        enabled = oks.isNotEmpty(),
                        onClick = save
                    )
                }
            }
        }

        if (profiles.isEmpty()) {
            NxCard { Text(stringResource(R.string.cf_empty), color = NX.Sub, fontSize = 14.sp) }
        } else if (shown.isEmpty()) {
            NxCard { Text(stringResource(R.string.u2_empty_filter), color = NX.Sub, fontSize = 14.sp) }
        }

        }
        }

        items(shown, key = { it.id }) { p ->
            val isActive = locked && vpn.profileId == p.id
            val m = metrics[p.id] ?: Metric(null, -1, 0, "unknown")
            ServerCard(
                p = p,
                m = m,
                isBest = p.id == bestId && m.score != null,
                isFav = p.id in favs,
                isActive = isActive,
                connected = isActive && vpn.status == VpnStatus.CONNECTED,
                livePing = if (isActive) vpn.pingMs else -1,
                measuring = p.id in measuring || (isActive && probing),
                geoBusy = p.id in geoBusy,
                geoFailed = p.id in geoFailed,
                locked = locked,
                onConnect = { connect(p) },
                onFav = { favs = Favs.toggle(ctx, p.id) },
                onSelect = { ProfileStore.setPreferred(ctx, p.id); reload() },
                onTest = { if (isActive) probeTunnel() else testIds(listOf(p.id), 5) },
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

        item {
        if (vpn.status == VpnStatus.CONNECTED) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NX.Ok.copy(alpha = 0.10f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(9.dp).background(NX.Ok, androidx.compose.foundation.shape.CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.u2_banner_ok), color = NX.Ok, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(8.dp))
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
                        Health.forget(ctx, id)
                        if (id in favs) favs = Favs.toggle(ctx, id)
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
        val dm = metrics[detP.id]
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
                        InfoLine(stringResource(R.string.u2_jitter), (dm?.jitter ?: 0).toString() + " ms", NX.Tx)
                        InfoLine(stringResource(R.string.cf_d_loss), l.lossPct.toString() + "%", NX.Tx)
                        InfoLine(stringResource(R.string.cf_d_dns), l.dnsMs.toString() + " ms", NX.Tx)
                        val t = SimpleDateFormat("HH:mm", Locale.US).format(Date(l.at))
                        InfoLine(stringResource(R.string.cf_tested_at, t), "", NX.Sub)
                    } else {
                        InfoLine(stringResource(R.string.cf_d_tcp), stringResource(R.string.cf_d_none), NX.Sub)
                    }
                    val stab = dm?.stab ?: -1
                    InfoLine(
                        stringResource(R.string.u2_stability),
                        if (stab >= 0) stab.toString() + "/100" else stringResource(R.string.u2_untested),
                        NX.Tx
                    )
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
            text = { Text(stringResource(R.string.u2_consent_msg)) },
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
private fun MetricChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ServerCard(
    p: Profile,
    m: Metric,
    isBest: Boolean,
    isFav: Boolean,
    isActive: Boolean,
    connected: Boolean,
    livePing: Int,
    measuring: Boolean,
    geoBusy: Boolean,
    geoFailed: Boolean,
    locked: Boolean,
    onConnect: () -> Unit,
    onFav: () -> Unit,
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
    val shape = RoundedCornerShape(18.dp)
    val l = p.latency
    val g = p.geo
    val hasHost = p.host.isNotEmpty() && p.port > 0
    val highlight = isBest || connected || p.preferred
    val border = if (highlight) {
        BorderStroke(1.5.dp, Brush.linearGradient(listOf(NX.Blue, NX.Cyan)))
    } else {
        BorderStroke(1.dp, NX.Border)
    }
    val place = if (g == null) "" else listOf(g.country, g.city).filter { it.isNotBlank() }.joinToString(" - ")
    val online = connected || (l != null && l.state == "ok")
    val pingText = when {
        livePing >= 0 -> livePing.toString() + " ms"
        l != null && l.state == "ok" -> l.avgMs.toString() + " ms"
        else -> "-"
    }

    Card(
        modifier = Modifier.fillMaxWidth().clip(shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = NX.Card),
        border = border
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (g != null && g.code.isNotEmpty()) {
                    FlagBadge(g.code, g.flag, 30)
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (place.isNotEmpty()) place else p.name,
                        color = NX.Tx,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        (if (place.isNotEmpty()) p.name + "  ·  " else "") + ConfigParser.badge(p),
                        color = NX.Sub,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isBest) {
                    MetricChip(stringResource(R.string.u2_best), NX.Ok)
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(onClick = onFav) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = stringResource(R.string.u2_f_fav),
                        tint = if (isFav) NX.Premium else NX.Border
                    )
                }
            }
            if (geoBusy) {
                Text(stringResource(R.string.cf_measuring), color = NX.Cyan, fontSize = 12.sp)
            } else if (geoFailed && g == null) {
                Text(stringResource(R.string.cf_geo_unavailable), color = NX.Sub, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (measuring) {
                    MetricChip(stringResource(R.string.cf_testing), NX.Cyan)
                } else {
                    MetricChip(
                        if (online) stringResource(R.string.u2_online) else if (l == null) stringResource(R.string.u2_untested) else stringResource(R.string.u2_offline),
                        if (online) NX.Ok else if (l == null) NX.Sub else NX.Err
                    )
                    MetricChip(pingText, NX.Cyan)
                    MetricChip(healthText(m.label), healthColor(m.label))
                }
            }
            if (!measuring && l != null && l.state == "ok") {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetricChip(stringResource(R.string.u2_jitter) + " " + m.jitter + " ms", NX.Blue)
                    MetricChip(stringResource(R.string.u2_loss) + " " + l.lossPct + "%", if (l.lossPct == 0) NX.Ok else NX.Warn)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (connected) {
                    MetricChip(stringResource(R.string.u2_connected_chip), NX.Ok)
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = !locked && hasHost,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NX.Blue, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
                    ) { Text(stringResource(R.string.u2_connect), fontSize = 13.sp) }
                }
                Spacer(Modifier.weight(1f))
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.cf_share), tint = NX.Sub)
                }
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
                            text = { Text("QR") },
                            onClick = { menu = false; onQr() }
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
        }
    }
}
