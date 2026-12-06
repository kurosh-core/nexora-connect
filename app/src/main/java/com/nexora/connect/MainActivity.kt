package com.nexora.connect

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource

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
