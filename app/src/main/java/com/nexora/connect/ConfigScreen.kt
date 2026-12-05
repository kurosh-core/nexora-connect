package com.nexora.connect

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CODE_REGEX = Regex("^NXR(-[A-HJ-NP-Z2-9]{4}){4}$")

private fun errRes(code: String): Int = when (code) {
    "invalid_format" -> R.string.e_invalid_format
    "invalid_code" -> R.string.e_invalid_code
    "revoked" -> R.string.e_revoked
    "expired" -> R.string.e_expired
    "device_limit" -> R.string.e_device_limit
    "rate_limited" -> R.string.e_rate
    "network" -> R.string.e_network
    "not_configured" -> R.string.e_not_configured
    "insecure_url" -> R.string.e_insecure
    "unauthorized", "no_token" -> R.string.e_unauth
    else -> R.string.e_other
}

private fun fmtBytes(b: Long): Pair<String, String> {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        b >= gb -> Pair(String.format(Locale.US, "%.2f", b / gb), "GB")
        b >= mb -> Pair(String.format(Locale.US, "%.1f", b / mb), "MB")
        else -> Pair(String.format(Locale.US, "%d", (b / kb).toLong()), "KB")
    }
}

private fun fmtDate(sec: Long): String =
    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(sec * 1000))

@Composable
fun ConfigScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(Api.cachedStatus(ctx)) }
    var hasToken by remember { mutableStateOf(SecureStore.load(ctx, "token") != null) }
    var code by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errCode by remember { mutableStateOf<String?>(null) }
    var apiBase by remember { mutableStateOf(Api.base(ctx)) }
    var askRemove by remember { mutableStateOf(false) }

    val refresh: () -> Unit = {
        scope.launch {
            loading = true
            errCode = null
            when (val r = Api.fetchStatus(ctx)) {
                is ApiResult.Ok -> status = r.status
                is ApiResult.Err -> {
                    if (r.code == "unauthorized" || r.code == "no_token") {
                        hasToken = false
                        status = null
                    }
                    errCode = r.code
                }
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (hasToken) refresh()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.nav_configs), color = NX.Tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)

        errCode?.let { c -> Note(stringResource(errRes(c)), NX.Err) }

        val st = status
        if (!hasToken) {
            NxCard {
                SectionTitle(stringResource(R.string.c_enter))
                OutlinedTextField(
                    value = code,
                    onValueChange = { v ->
                        code = v.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' }.take(24)
                        errCode = null
                    },
                    label = { Text(stringResource(R.string.c_code_label)) },
                    placeholder = { Text("NXR-XXXX-XXXX-XXXX-XXXX") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.c_hint), color = NX.Sub, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (!CODE_REGEX.matches(code)) {
                            errCode = "invalid_format"
                        } else {
                            scope.launch {
                                loading = true
                                errCode = null
                                when (val r = Api.activate(ctx, code)) {
                                    is ApiResult.Ok -> {
                                        hasToken = true
                                        status = r.status
                                        code = ""
                                    }
                                    is ApiResult.Err -> errCode = r.code
                                }
                                loading = false
                            }
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.c_activate))
                    }
                }
            }
        } else if (st != null) {
            StatusView(st, loading, refresh) { askRemove = true }
        } else {
            CircularProgressIndicator(color = NX.Gold)
        }

        NxCard {
            SectionTitle(stringResource(R.string.c_server))
            OutlinedTextField(
                value = apiBase,
                onValueChange = { v ->
                    apiBase = v.trim()
                    Prefs.putString(ctx, "api_base", v.trim())
                },
                placeholder = { Text("https://...workers.dev") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.c_server_note), color = NX.Sub, fontSize = 12.sp)
        }
    }

    if (askRemove) {
        AlertDialog(
            onDismissRequest = { askRemove = false },
            title = { Text(stringResource(R.string.c_remove_title)) },
            text = { Text(stringResource(R.string.c_remove_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    askRemove = false
                    scope.launch {
                        loading = true
                        if (Api.release(ctx)) {
                            hasToken = false
                            status = null
                            errCode = null
                        } else {
                            errCode = "network"
                        }
                        loading = false
                    }
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { askRemove = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun StatusView(st: LicenseStatus, loading: Boolean, onRefresh: () -> Unit, onRemove: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30000)
            tick = tick + 1
        }
    }
    val nowSrv = remember(tick, st) { (System.currentTimeMillis() + st.offsetMs) / 1000 }

    val exp = st.expiresAt
    val act = st.activatedAt
    val remSec = if (exp != null) (exp - nowSrv).coerceAtLeast(0L) else 0L
    val totalSec = if (exp != null && act != null) (exp - act) else 0L
    val tFrac = if (totalSec > 0) (remSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) else 0f
    val days = remSec / 86400
    val hours = (remSec % 86400) / 3600
    val mins = (remSec % 3600) / 60
    val unitDays = stringResource(R.string.t_days)
    val unitHours = stringResource(R.string.t_hours)
    val unitMins = stringResource(R.string.t_minutes)
    val timeBig = if (days > 0) days.toString() else if (hours > 0) hours.toString() else mins.toString()
    val timeSmall = if (days > 0) unitDays else if (hours > 0) unitHours else unitMins

    val total = st.totalBytes
    val remBytes = if (total != null) (total - st.usedBytes).coerceAtLeast(0L) else 0L
    val dFrac = if (total != null && total > 0) (remBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val dataFmt = fmtBytes(remBytes)

    val eff = if (st.state == "active" && exp != null && nowSrv >= exp) "expired" else st.state
    val stateRes = when (eff) {
        "active" -> R.string.c_state_active
        "expired" -> R.string.c_state_expired
        "revoked" -> R.string.c_state_revoked
        "depleted" -> R.string.c_state_depleted
        else -> R.string.e_other
    }
    val stateColor = when (eff) {
        "active" -> NX.Ok
        "depleted" -> NX.Warn
        else -> NX.Err
    }

    NxCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (st.label.isNotBlank()) st.label else "NEXORA",
                color = NX.Tx,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Text(stringResource(stateRes), color = stateColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RingGauge(tFrac, timeBig, timeSmall, stringResource(R.string.c_time), exp == null)
            RingGauge(dFrac, dataFmt.first, dataFmt.second, stringResource(R.string.c_data), total == null)
        }
    }

    NxCard {
        if (exp != null) {
            InfoLine(stringResource(R.string.c_expires), fmtDate(exp), NX.Tx)
            InfoLine(
                stringResource(R.string.c_time),
                stringResource(R.string.c_remaining, days.toInt(), hours.toInt(), mins.toInt()),
                NX.Tx
            )
        }
        if (total != null) {
            val tt = fmtBytes(total)
            val uu = fmtBytes(st.usedBytes)
            InfoLine(stringResource(R.string.c_total_data), tt.first + " " + tt.second, NX.Tx)
            InfoLine(stringResource(R.string.c_used_data), uu.first + " " + uu.second, NX.Tx)
        }
        InfoLine(stringResource(R.string.c_devices), st.devices.toString() + " / " + st.maxDevices.toString(), NX.Tx)
        InfoLine(stringResource(R.string.c_updated), fmtDate(st.fetchedAt / 1000))
    }

    Button(
        onClick = onRefresh,
        enabled = !loading,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = NX.Gold, contentColor = Color.Black)
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.d_refresh))
        }
    }
    TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.c_remove), color = NX.Err)
    }
}

@Composable
private fun RingGauge(fraction: Float, big: String, small: String, title: String, unlimited: Boolean) {
    val ringColor = if (!unlimited && fraction < 0.1f) NX.Err else NX.Gold
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val m = size.minDimension
                if (unlimited) {
                    val stroke = 9.dp.toPx()
                    val r = m * 0.24f
                    val d = m * 0.155f
                    drawCircle(
                        color = NX.Gold,
                        radius = r,
                        center = Offset(center.x - d, center.y),
                        style = Stroke(width = stroke)
                    )
                    drawCircle(
                        color = NX.Silver,
                        radius = r,
                        center = Offset(center.x + d, center.y),
                        style = Stroke(width = stroke)
                    )
                } else {
                    val stroke = 12.dp.toPx()
                    val tl = Offset(stroke / 2, stroke / 2)
                    val sz = Size(m - stroke, m - stroke)
                    drawArc(
                        color = NX.Border,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = tl,
                        size = sz,
                        style = Stroke(width = stroke)
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = tl,
                        size = sz,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
            if (!unlimited) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(big, color = NX.Tx, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(small, color = NX.Sub, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(title, color = NX.Tx, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (unlimited) {
            Text(stringResource(R.string.c_unlimited), color = NX.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}
