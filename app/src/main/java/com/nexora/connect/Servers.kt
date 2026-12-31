package com.nexora.connect

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

object NxServers {
    /** Links ordered from fastest to slowest at the last measurement. */
    var ranked: List<String> = emptyList()
    var failed = 0

    private fun ping(link: String): Long {
        val m = Regex("@([^/?#]+):(\\d+)").find(link) ?: return Long.MAX_VALUE - 1
        return try {
            val start = System.nanoTime()
            Socket().use { it.connect(InetSocketAddress(m.groupValues[1].trim('[', ']'), m.groupValues[2].toInt()), 2500) }
            System.nanoTime() - start
        } catch (_: Exception) { Long.MAX_VALUE }
    }

    /** Downloads the server list, measures every server and selects the fastest. */
    suspend fun refresh(ctx: Context) {
        val links = Control.testNodes(ctx)
        if (links.isEmpty()) return
        ranked = withContext(Dispatchers.IO) {
            coroutineScope { links.map { async { it to ping(it) } }.awaitAll() }.sortedBy { it.second }.map { it.first }
        }
        val parsed = ranked.mapNotNull { (ConfigParser.parseLink(it) as? ParseResult.Ok)?.p }
        if (parsed.isEmpty()) return
        ProfileStore.addAll(ctx, parsed)
        val wanted = parsed.map { it.raw }.toSet()
        ProfileStore.load(ctx).filter { it.raw !in wanted }.forEach { ProfileStore.delete(ctx, it.id) }
        select(ctx, 0)
    }

    fun select(ctx: Context, index: Int): Boolean {
        val link = ranked.getOrNull(index) ?: return false
        val raw = (ConfigParser.parseLink(link) as? ParseResult.Ok)?.p?.raw ?: return false
        val profile = ProfileStore.load(ctx).firstOrNull { it.raw == raw } ?: return false
        ProfileStore.setPreferred(ctx, profile.id)
        return true
    }
}

/** When a server passes no traffic, the next one is tried (up to three). */
@Composable
fun Failover() {
    val ctx = LocalContext.current
    val connect = rememberConnector()
    val tunnel by VpnState.flow.collectAsState()
    LaunchedEffect(tunnel.status) {
        if (tunnel.status == VpnStatus.CONNECTED) NxServers.failed = 0
        if (tunnel.status == VpnStatus.ERROR && tunnel.errorKey == "no_traffic" && NxServers.failed < 3) {
            NxServers.failed++
            if (NxServers.select(ctx, NxServers.failed)) {
                kotlinx.coroutines.delay(1200)
                ProfileStore.load(ctx).firstOrNull { it.preferred }?.let { connect(it) }
            }
        }
    }
}

@Composable
fun LogoutCard() {
    val ctx = LocalContext.current
    val en = Prefs.getString(ctx, "lang", "fa") == "en"
    val tunnel by VpnState.flow.collectAsState()
    var ask by remember { mutableStateOf(false) }
    NxCard {
        TextButton(onClick = { ask = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (en) "Log out / use a new code" else "خروج از حساب / ورود کد جدید", color = Color(0xFFFF5252))
        }
    }
    if (!ask) return
    val busy = tunnel.status == VpnStatus.CONNECTED
    AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(if (en) "Log out?" else "خارج می‌شوید؟") },
        text = { Text(if (busy) (if (en) "Disconnect the VPN first." else "اول اتصال را قطع کنید.") else (if (en) "You will need a code to sign in again." else "برای ورود دوباره کد لازم است.")) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                Control.unlinkTelegramAccount(ctx)
                SecureStore.clear(ctx, "account_token")
                ProfileStore.load(ctx).forEach { ProfileStore.delete(ctx, it.id) }
                NxServers.ranked = emptyList()
                var c: Context? = ctx
                while (c is ContextWrapper && c !is Activity) c = c.baseContext
                (c as? Activity)?.recreate()
            }) { Text(if (en) "Log out" else "خروج") }
        },
        dismissButton = { TextButton(onClick = { ask = false }) { Text(if (en) "Cancel" else "انصراف") } }
    )
}
