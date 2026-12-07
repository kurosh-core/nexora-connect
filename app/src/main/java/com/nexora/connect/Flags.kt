package com.nexora.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Builds the flag from the 2-letter country code of the IP (regional indicator symbols).
fun flagEmoji(code: String): String {
    val a = code.trim().uppercase()
    if (a.length != 2) return ""
    if (a[0] !in 'A'..'Z' || a[1] !in 'A'..'Z') return ""
    val base = 0x1F1E6 - 'A'.code
    return String(Character.toChars(base + a[0].code)) + String(Character.toChars(base + a[1].code))
}

// Shows the flag. If this phone has no flag glyphs, a small badge with the country code is shown instead.
@Composable
fun FlagBadge(code: String, apiEmoji: String, size: Int) {
    val emoji = remember(code, apiEmoji) {
        val e = flagEmoji(code)
        if (e.isNotEmpty()) e else apiEmoji
    }
    val supported = remember(emoji) {
        emoji.isNotEmpty() && try {
            android.graphics.Paint().hasGlyph(emoji)
        } catch (e: Exception) {
            true
        }
    }
    if (supported) {
        Text(emoji, fontSize = size.sp)
    } else if (code.isNotEmpty()) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(NX.Navy)
                .padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Text(code.uppercase(), color = NX.Gold, fontSize = (size / 2).sp, fontWeight = FontWeight.Bold)
        }
    }
}
