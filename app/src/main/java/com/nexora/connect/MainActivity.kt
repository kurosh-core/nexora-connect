package com.nexora.connect

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
        val appCtx = applicationContext
        Thread {
            try {
                ProfileStore.load(appCtx)
            } catch (e: Exception) {
            }
        }.start()
        setContent {
            MaterialTheme(colorScheme = NexoraColors) {
                NexoraApp()
            }
        }
    }
}

private data class NavTab(val labelRes: Int, val icon: ImageVector)

@Composable
fun NexoraApp() {
    val tabs = listOf(
        NavTab(R.string.nav_home, Icons.Filled.Home),
        NavTab(R.string.nav_configs, Icons.Filled.Add),
        NavTab(R.string.nav_settings, Icons.Filled.Settings)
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
    val ctx = LocalContext.current
    val sel = remember { ProfileStore.preferred(ctx) }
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
        Spacer(Modifier.height(32.dp))

        Box(
            modifier = Modifier
                .size(190.dp)
                .border(BorderStroke(3.dp, NX.Border), CircleShape)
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

        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.h_status_disc), color = NX.Tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        if (sel == null) {
            Text(
                stringResource(R.string.h_choose),
                color = NX.Sub,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        } else {
            NxCard {
                Text(stringResource(R.string.h_selected), color = NX.Sub, fontSize = 12.sp)
                Text(sel.name, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (sel.host.isNotEmpty()) {
                    Text(sel.protocol.uppercase() + "   " + sel.host + ":" + sel.port, color = NX.Sub, fontSize = 12.sp)
                }
                val g = sel.geo
                if (g != null) {
                    Text(g.flag + " " + g.country, color = NX.Tx, fontSize = 14.sp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Note(stringResource(R.string.h_engine_note), NX.Gold)
    }
}
