package com.nexora.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

object ThemeState {
    // "dark" | "light" | "system"
    var mode by mutableStateOf("dark")
}

// Design system: deep black + midnight blue cards, electric blue / neon cyan accents, gold for Premium.
object NX {
    var dark by mutableStateOf(true)
    var accent by mutableStateOf<Color?>(null)

    val Bg: Color get() = if (dark) Color(0xFF05070D) else Color(0xFFF2F5FB)
    val Navy: Color get() = if (dark) Color(0xFF0B1220) else Color(0xFFE6ECF7)
    val Card: Color get() = if (dark) Color(0xFF151F35) else Color(0xFFFFFFFF)
    val Border: Color get() = if (dark) Color(0xFF243A63) else Color(0xFFD0D9EA)
    val Blue: Color get() = accent ?: if (dark) Color(0xFF008CFF) else Color(0xFF0A74E6)
    val Cyan: Color get() = accent ?: if (dark) Color(0xFF00CFFF) else Color(0xFF0097C4)
    val Premium: Color get() = if (dark) Color(0xFFFFC629) else Color(0xFFB88400)
    // Older screens still call this name; it is the primary accent (blue) now.
    val Gold: Color get() = Blue
    val Silver: Color get() = if (dark) Color(0xFFE8ECF4) else Color(0xFF3A4458)
    val Tx: Color get() = if (dark) Color(0xFFFFFFFF) else Color(0xFF0E1626)
    val Sub: Color get() = if (dark) Color(0xFFA8B4CC) else Color(0xFF5B667A)
    val Ok: Color get() = if (dark) Color(0xFF19C784) else Color(0xFF138A4B)
    val Err: Color get() = if (dark) Color(0xFFFF5252) else Color(0xFFC62828)
    val Warn: Color get() = if (dark) Color(0xFFFFB300) else Color(0xFFB26A00)
}
