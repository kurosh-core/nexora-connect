package com.nexora.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

object ThemeState {
    // "dark" | "light" | "system"
    var mode by mutableStateOf("dark")
}

object NX {
    var dark by mutableStateOf(true)

    val Bg: Color get() = if (dark) Color(0xFF05070B) else Color(0xFFF4F6FA)
    val Navy: Color get() = if (dark) Color(0xFF121A2B) else Color(0xFFE8ECF4)
    val Card: Color get() = if (dark) Color(0xFF171F31) else Color(0xFFFFFFFF)
    val Border: Color get() = if (dark) Color(0xFF263049) else Color(0xFFD3DAE6)
    val Gold: Color get() = if (dark) Color(0xFFFFC62F) else Color(0xFFB88400)
    val Silver: Color get() = if (dark) Color(0xFFE8ECF4) else Color(0xFF3A4458)
    val Tx: Color get() = if (dark) Color(0xFFE8ECF4) else Color(0xFF121A2B)
    val Sub: Color get() = if (dark) Color(0xFF9AA4B5) else Color(0xFF5B667A)
    val Ok: Color get() = if (dark) Color(0xFF3DDC84) else Color(0xFF138A4B)
    val Err: Color get() = if (dark) Color(0xFFFF5252) else Color(0xFFC62828)
    val Warn: Color get() = if (dark) Color(0xFFFFB300) else Color(0xFFB26A00)
}
