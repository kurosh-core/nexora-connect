package com.nexora.connect

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat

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
                XrayEngine.warmUp()
            } catch (e: Exception) {
            }
        }.start()

        ThemeState.mode = Prefs.getString(this, "theme", "dark")
        val sysDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        NX.dark = when (ThemeState.mode) {
            "light" -> false
            "dark" -> true
            else -> sysDark
        }

        setContent { NexoraRoot() }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
    }

    override fun onStop() {
        AppVisibility.visible = false
        super.onStop()
    }
}

@Composable
fun NexoraRoot() {
    val sys = isSystemInDarkTheme()
    val dark = when (ThemeState.mode) {
        "light" -> false
        "dark" -> true
        else -> sys
    }
    SideEffect { NX.dark = dark }

    val scheme = if (dark) {
        darkColorScheme(
            primary = NX.Gold, onPrimary = Color.Black,
            background = NX.Bg, onBackground = NX.Tx,
            surface = NX.Navy, onSurface = NX.Tx
        )
    } else {
        lightColorScheme(
            primary = NX.Gold, onPrimary = Color.Black,
            background = NX.Bg, onBackground = NX.Tx,
            surface = NX.Card, onSurface = NX.Tx
        )
    }

    val view = LocalView.current
    SideEffect {
        val w = view.context.findActivity()?.window
        if (w != null) {
            w.statusBarColor = NX.Bg.toArgb()
            w.navigationBarColor = NX.Navy.toArgb()
            val c = WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(colorScheme = scheme) {
        NexoraApp()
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
    var settingsPage by rememberSaveable { mutableStateOf("") }
    val holder = rememberSaveableStateHolder()

    // Back from Configs or Settings (top level) goes to Home; Settings sub-pages handle their own back.
    BackHandler(enabled = selected != 0 && !(selected == 2 && settingsPage.isNotEmpty())) {
        selected = 0
    }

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
                    else -> SettingsScreen(settingsPage) { settingsPage = it }
                }
            }
        }
        NavigationBar(containerColor = NX.Navy) {
            tabs.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = {
                        if (index == selected) {
                            if (index == 2) settingsPage = ""
                        } else {
                            if (selected == 2) settingsPage = ""
                            selected = index
                        }
                    },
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
