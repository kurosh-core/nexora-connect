package com.nexora.connect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0A0A0F)
private val Surface2 = Color(0xFF12141C)
private val Gold = Color(0xFFFFC107)
private val TextMain = Color(0xFFFFFFFF)
private val TextSub = Color(0xFF9AA3B2)
private val Warn = Color(0xFFFFB300)

private val NexoraColors = darkColorScheme(
    primary = Gold,
    onPrimary = Color.Black,
    background = Bg,
    onBackground = TextMain,
    surface = Surface2,
    onSurface = TextMain
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = NexoraColors) {
                NexoraApp()
            }
        }
    }
}

private data class Tab(val labelRes: Int, val icon: ImageVector)

@Composable
fun NexoraApp() {
    val tabs = listOf(
        Tab(R.string.nav_home, Icons.Filled.Home),
        Tab(R.string.nav_configs, Icons.Filled.Add),
        Tab(R.string.nav_speed, Icons.Filled.Refresh),
        Tab(R.string.nav_settings, Icons.Filled.Settings)
    )
    var selected by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selected) {
                0 -> HomeScreen()
                1 -> PlaceholderScreen(stringResource(R.string.nav_configs), stringResource(R.string.soon_configs))
                2 -> PlaceholderScreen(stringResource(R.string.nav_speed), stringResource(R.string.soon_speed))
                else -> PlaceholderScreen(stringResource(R.string.nav_settings), stringResource(R.string.soon_settings))
            }
        }
        NavigationBar(containerColor = Surface2) {
            tabs.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { selected = index },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = Gold,
                        indicatorColor = Gold,
                        unselectedIconColor = TextSub,
                        unselectedTextColor = TextSub
                    )
                )
            }
        }
    }
}

@Composable
fun HomeScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        Text("NEXORA", color = Gold, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.tagline), color = TextSub, fontSize = 13.sp)
        Spacer(Modifier.height(36.dp))

        Box(
            modifier = Modifier
                .size(190.dp)
                .border(BorderStroke(3.dp, Gold.copy(alpha = 0.4f)), CircleShape)
                .background(Surface2, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.btn_connect),
                color = TextSub,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.status_not_configured),
            color = Warn,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.msg_not_configured),
            color = TextSub,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))

        InfoRow(stringResource(R.string.subscription), stringResource(R.string.not_active))
        Spacer(Modifier.height(10.dp))
        InfoRow(stringResource(R.string.guardian), stringResource(R.string.not_active))
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Surface2)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextMain, fontSize = 15.sp)
            Text(value, color = TextSub, fontSize = 15.sp)
        }
    }
}

@Composable
fun PlaceholderScreen(title: String, message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(message, color = TextSub, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.version), color = TextSub, fontSize = 12.sp)
    }
}
