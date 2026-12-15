package com.nexora.connect

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun RowScope.Cell(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, color = NX.Sub, fontSize = 11.sp, maxLines = 1)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun StatsScreen() {
    val ctx = LocalContext.current
    val st by VpnState.flow.collectAsState()
    val live = st.status == VpnStatus.CONNECTED || st.status == VpnStatus.RECONNECTING
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(live) {
        if (live) {
            while (true) {
                kotlinx.coroutines.delay(1000)
                now = System.currentTimeMillis()
            }
        }
    }
    val week = remember(st.status) { TrafficStats.perDay(ctx, 7) }
    val month = remember(st.status) { TrafficStats.perDay(ctx, 30) }
    val history = remember(st.status) { HistoryStore.list(ctx, 20) }
    val today = if (week.isEmpty()) null else week.last()
    val weekDown = week.sumOf { it.down }
    val weekUp = week.sumOf { it.up }
    val monthDown = month.sumOf { it.down }
    val monthUp = month.sumOf { it.up }
    val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.US)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.u2_nav_stats), color = NX.Tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)

        NxCard(glow = live) {
            SectionTitle(stringResource(R.string.u2_live))
            Row(modifier = Modifier.fillMaxWidth()) {
                Cell(stringResource(R.string.u2_down), fmtB(if (live) st.downBps else 0L) + "/s", NX.Blue)
                Cell(stringResource(R.string.u2_up), fmtB(if (live) st.upBps else 0L) + "/s", NX.Cyan)
                Cell(stringResource(R.string.u2_duration), if (live) fmtDur(now - st.connectedAt) else "-", NX.Tx)
            }
            Spacer(Modifier.height(10.dp))
            LineChart(
                series = listOf(SpeedHistory.down, SpeedHistory.up),
                colors = listOf(NX.Blue, NX.Cyan)
            )
            if (SpeedHistory.down.size < 2) {
                Text(stringResource(R.string.u2_chart_wait), color = NX.Sub, fontSize = 11.sp)
            }
        }

        NxCard {
            SectionTitle(stringResource(R.string.u2_session))
            Row(modifier = Modifier.fillMaxWidth()) {
                Cell(stringResource(R.string.u2_total_down), fmtB(if (live) st.downBytes else 0L), NX.Tx)
                Cell(stringResource(R.string.u2_total_up), fmtB(if (live) st.upBytes else 0L), NX.Tx)
            }
        }

        NxCard {
            SectionTitle(stringResource(R.string.u2_usage))
            Row(modifier = Modifier.fillMaxWidth()) {
                Cell(stringResource(R.string.u2_today), fmtB((today?.down ?: 0L) + (today?.up ?: 0L)), NX.Tx)
                Cell(stringResource(R.string.hm_week), fmtB(weekDown + weekUp), NX.Tx)
                Cell(stringResource(R.string.hm_month), fmtB(monthDown + monthUp), NX.Tx)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Cell(stringResource(R.string.u2_down), fmtB(monthDown), NX.Blue)
                Cell(stringResource(R.string.u2_up), fmtB(monthUp), NX.Cyan)
            }
        }

        NxCard {
            SectionTitle(stringResource(R.string.u2_chart_daily))
            BarChart(
                values = week.map { (it.down + it.up).toFloat() },
                labels = week.map { it.label },
                color = NX.Blue
            )
        }

        NxCard {
            SectionTitle(stringResource(R.string.u2_chart_month))
            BarChart(
                values = month.map { (it.down + it.up).toFloat() },
                labels = month.mapIndexed { i, d -> if (i % 5 == 0) d.label else "" },
                color = NX.Cyan,
                chartHeight = 110.dp
            )
        }

        NxCard {
            SectionTitle(stringResource(R.string.u2_history))
            if (history.isEmpty()) {
                Text(stringResource(R.string.u2_hist_empty), color = NX.Sub, fontSize = 13.sp)
            }
            history.forEach { s ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(s.name, color = NX.Tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        fmt.format(Date(s.startedAt)) + "  ·  " + fmtDur(s.durationMs) + "  ·  " +
                            fmtB(s.down) + " / " + fmtB(s.up),
                        color = NX.Sub,
                        fontSize = 12.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
