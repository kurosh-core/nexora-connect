package com.nexora.connect

import android.content.Context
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NexoraColors = darkColorScheme(
    primary = NX.Gold,
    onPrimary = Color.Black,
    background = NX.Bg,
    onBackground = NX.Tx,
    surface = NX.Navy,
    onSurface = NX.Tx
)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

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
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val holder = rememberSaveableStateHolder()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NX.Bg)
            .systemBarsPadding()
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            holder.SaveableStateProvider(selected) {
                when (selected) {
                    0 -> HomeScreen()
                    1 -> ConfigScreen()
                    2 -> PlaceholderScreen(stringResource(R.string.nav_speed), stringResource(R.string.soon_speed))
                    else -> SettingsScreen()
                }
            }
        }
        NavigationBar(containerColor = NX.Navy) {
            tabs.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { selected = index },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.Black,
                        selectedTextColor = NX.Gold,
                        indicatorColor = NX.Gold,
                        unselectedIconColor = NX.Sub,
                        unselectedTextColor = NX.Sub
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
        Text("NEXORA", color = NX.Gold, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.tagline), color = NX.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(36.dp))

        Box(
            modifier = Modifier
                .size(190.dp)
                .border(BorderStroke(3.dp, NX.Gold.copy(alpha = 0.4f)), CircleShape)
                .background(NX.Navy, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.btn_connect),
                color = NX.Sub,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.status_not_configured),
            color = NX.Warn,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.msg_not_configured),
            color = NX.Sub,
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
        colors = CardDefaults.cardColors(containerColor = NX.Card)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = NX.Tx, fontSize = 15.sp)
            Text(value, color = NX.Sub, fontSize = 15.sp)
        }
    }
}

@Composable
fun PlaceholderScreen(title: String, message: String) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = NX.Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(message, color = NX.Sub, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.version, appVersion(ctx)), color = NX.Sub, fontSize = 12.sp)
    }
}
