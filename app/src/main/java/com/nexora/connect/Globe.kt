package com.nexora.connect

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import java.net.URL
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Simplified continent outlines as "lon,lat" pairs.
private val LAND = listOf(
    "-168,66 -156,71 -125,70 -95,72 -82,68 -94,58 -82,52 -78,62 -64,60 -56,52 -66,44 -76,35 -81,25 -84,30 -97,28 -97,20 -87,21 -88,16 -83,9 -79,9 -86,13 -105,20 -115,30 -124,40 -124,48 -135,58 -152,59 -165,55",
    "-79,9 -72,12 -60,8 -50,0 -35,-5 -39,-15 -48,-26 -58,-38 -65,-42 -68,-55 -75,-50 -71,-30 -70,-18 -81,-5 -77,7",
    "-17,15 -16,28 -6,36 10,37 20,31 32,31 43,12 51,11 40,-3 40,-16 33,-28 20,-35 12,-17 9,4 -8,5",
    "-10,36 -9,44 -2,44 -5,48 8,54 8,57 12,56 24,60 22,66 16,69 26,71 40,68 70,73 105,77 140,73 180,69 180,65 163,60 156,51 135,55 141,48 130,43 126,35 122,40 121,31 108,21 109,12 103,9 100,13 98,8 95,17 88,22 80,15 77,8 72,20 66,25 57,26 56,27 50,30 48,30 56,24 60,22 52,17 43,13 35,28 36,36 27,37 26,40 20,40 14,45 12,42 16,38 10,44 3,43",
    "114,-22 122,-17 131,-12 137,-12 142,-11 146,-19 153,-28 150,-37 140,-38 131,-31 115,-35",
    "-45,60 -54,67 -58,76 -68,78 -40,83 -18,80 -22,70",
    "-5,50 1,51 0,53 -3,56 -5,58 -6,55 -3,54 -5,52",
    "130,31 136,34 141,36 142,40 145,44 141,45 140,39 137,37 132,35",
    "44,-25 47,-25 50,-15 49,-12 44,-17",
    "95,5 106,-6 120,-9 116,-2 119,5 109,2 103,1"
).map { shape -> shape.split(" ").map { val (x, y) = it.split(","); x.toFloat() to y.toFloat() } }

// Country code to approximate centre (lon, lat).
private val PLACES = mapOf(
    "IR" to (53f to 32f), "US" to (-98f to 39f), "CA" to (-106f to 56f), "GB" to (-2f to 54f), "DE" to (10f to 51f),
    "FR" to (2f to 46f), "NL" to (5f to 52f), "FI" to (26f to 62f), "SE" to (16f to 62f), "NO" to (9f to 61f),
    "PL" to (19f to 52f), "AT" to (14f to 47f), "CH" to (8f to 47f), "IT" to (12f to 43f), "ES" to (-4f to 40f),
    "TR" to (35f to 39f), "AE" to (54f to 24f), "RU" to (90f to 60f), "IN" to (79f to 22f), "SG" to (104f to 1f),
    "HK" to (114f to 22f), "JP" to (138f to 36f), "KR" to (128f to 36f), "CN" to (104f to 35f), "AU" to (134f to -25f),
    "BR" to (-52f to -10f), "IE" to (-8f to 53f), "RO" to (25f to 46f), "LV" to (25f to 57f), "LT" to (24f to 55f),
    "EE" to (26f to 59f), "BG" to (25f to 43f), "CZ" to (15f to 50f), "UA" to (31f to 49f), "AM" to (45f to 40f)
)

/** Country code and IP of the tunnel exit, empty while disconnected. */
@Composable
fun rememberExit(connected: Boolean): Pair<String, String> {
    var exit by remember { mutableStateOf("" to "") }
    LaunchedEffect(connected) {
        exit = "" to ""
        if (!connected) return@LaunchedEffect
        delay(1500)
        exit = withContext(Dispatchers.IO) {
            try {
                val c = URL("https://www.cloudflare.com/cdn-cgi/trace").openConnection()
                c.connectTimeout = 8000; c.readTimeout = 8000
                val m = c.getInputStream().bufferedReader().use { it.readText() }.lines()
                    .associate { it.substringBefore('=') to it.substringAfter('=') }
                m["loc"].orEmpty() to m["ip"].orEmpty()
            } catch (_: Exception) { "" to "" }
        }
    }
    return exit
}

/** Continents on the home globe. The exit country is placed above the connect button so it stays visible. */
fun DrawScope.drawEarth(cx: Float, cy: Float, r: Float, spin: Float, country: String) {
    val place = PLACES[country]
    val lon = place?.first ?: spin
    val lat0 = Math.toRadians(if (place != null) place.second - 50.0 else 15.0)
    fun project(p: Pair<Float, Float>): Pair<Offset, Boolean> {
        val dl = Math.toRadians((p.first - lon).toDouble())
        val phi = Math.toRadians(p.second.toDouble())
        var x = cos(phi) * sin(dl)
        var y = cos(lat0) * sin(phi) - sin(lat0) * cos(phi) * cos(dl)
        val front = sin(lat0) * sin(phi) + cos(lat0) * cos(phi) * cos(dl) >= 0
        if (!front) { val d = max(hypot(x, y), 1e-6); x /= d; y /= d }
        return Offset(cx + (x * r).toFloat(), cy - (y * r).toFloat()) to front
    }
    LAND.forEach { shape ->
        val points = shape.map { project(it) }
        if (points.any { it.second }) {
            val path = Path()
            points.forEachIndexed { i, q -> if (i == 0) path.moveTo(q.first.x, q.first.y) else path.lineTo(q.first.x, q.first.y) }
            path.close()
            drawPath(path, Color(0x553DDC97))
        }
    }
    if (place != null) {
        val at = project(place).first
        drawCircle(Color(0x66FF1744), r * 0.11f, at)
        drawCircle(Color(0xFFFF1744), r * 0.045f, at)
    }
}
