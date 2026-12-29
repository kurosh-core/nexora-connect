package com.nexora.connect

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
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
    var open by rememberSaveable { mutableStateOf(false) }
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
    NX.accent = if (p.contains("accent")) Color(p.getInt("accent", 0)) else null
}

fun saveAccent(ctx: Context, color: Color?) {
    NX.accent = color
    val e = prefs(ctx).edit()
    if (color == null) e.remove("accent") else e.putInt("accent", color.toArgb())
    e.apply()
}

/** Free choice of the app accent colour. */
@Composable
fun AccentCard() {
    val ctx = LocalContext.current
    val c = NX.Blue
    NxCard {
        Text("رنگ دلخواه برنامه", color = c)
        Slider(value = c.red, onValueChange = { saveAccent(ctx, Color(it, c.green, c.blue)) })
        Slider(value = c.green, onValueChange = { saveAccent(ctx, Color(c.red, it, c.blue)) })
        Slider(value = c.blue, onValueChange = { saveAccent(ctx, Color(c.red, c.green, it)) })
        TextButton(onClick = { saveAccent(ctx, null) }) { Text("رنگ پیش‌فرض", color = NX.Sub) }
    }
}
