package com.nexora.connect

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
            } catch (e: Throwable) {
            }
        }.start()

        ThemeState.mode = Prefs.getString(this, "theme", "dark")
        val sysDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        NX.dark = when (ThemeState.mode) {
            "light" -> false
            "dark" -> true
            else -> sysDark
        }

        loadAccent(this)
        setContent { NexoraGate { NexoraRoot() } }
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
            primary = NX.Blue, onPrimary = Color.White,
            background = NX.Bg, onBackground = NX.Tx,
            surface = NX.Navy, onSurface = NX.Tx
        )
    } else {
        lightColorScheme(
            primary = NX.Blue, onPrimary = Color.White,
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
        Box(modifier = Modifier.fillMaxSize()) {
            NexoraApp()
            UpdateGate()
        }
    }
}

private data class NavTab(val labelRes: Int, val icon: ImageVector)

@Composable
fun NexoraApp() {
    val ctx = LocalContext.current
    val tabs = listOf(
        NavTab(R.string.nav_home, Icons.Filled.Home),
        NavTab(R.string.nav_configs, Icons.Filled.Place),
        NavTab(R.string.u2_nav_stats, Icons.Filled.DateRange),
        NavTab(R.string.nav_settings, Icons.Filled.Settings)
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var settingsPage by rememberSaveable { mutableStateOf("") }
    val holder = rememberSaveableStateHolder()

    // Records real speed samples and finished sessions while the app is open.
    LaunchedEffect(Unit) {
        var prev = VpnStatus.DISCONNECTED
        var last = VpnUiState()
        VpnState.flow.collect { s ->
            if (s.status == VpnStatus.CONNECTED) SpeedHistory.add(s.downBps.toFloat(), s.upBps.toFloat())
            if (prev != VpnStatus.CONNECTED && s.status == VpnStatus.CONNECTED) Control.event(ctx, "connect_ok", "")
            if (prev != VpnStatus.ERROR && s.status == VpnStatus.ERROR) Control.event(ctx, "connect_fail", s.errorKey)
            val wasLive = prev == VpnStatus.CONNECTED || prev == VpnStatus.RECONNECTING
            val isLive = s.status == VpnStatus.CONNECTED || s.status == VpnStatus.RECONNECTING
            if (wasLive && !isLive) {
                HistoryStore.add(ctx, last)
                SpeedHistory.clear()
            }
            if (isLive) last = s
            prev = s.status
        }
    }

    BackHandler(enabled = selected != 0 && !(selected == 3 && settingsPage.isNotEmpty())) {
        selected = 0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NX.Bg)
            .systemBarsPadding()
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "tabs"
            ) { tab ->
                holder.SaveableStateProvider(tab) {
                    when (tab) {
                        0 -> HomeScreen(onNavigate = { selected = it })
                        1 -> if (AppStyle.vpnMode) HomeScreen(onNavigate = { selected = it }) else ConfigScreen()
                        2 -> StatsScreen()
                        else -> SettingsScreen(settingsPage) { settingsPage = it }
                    }
                }
            }
        }
        NavigationBar(containerColor = NX.Navy) {
            tabs.forEachIndexed { index, tab ->
                if (index == 1 && AppStyle.vpnMode) return@forEachIndexed
                NavigationBarItem(
                    selected = selected == index,
                    onClick = {
                        if (index == selected) {
                            if (index == 3) settingsPage = ""
                        } else {
                            if (selected == 3) settingsPage = ""
                            selected = index
                        }
                    },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NX.Cyan,
                        selectedTextColor = NX.Cyan,
                        indicatorColor = NX.Blue.copy(alpha = 0.22f),
                        unselectedIconColor = NX.Sub,
                        unselectedTextColor = NX.Sub
                    )
                )
            }
        }
    }
}
