package com.canett.soundbar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.canett.soundbar.data.Store
import com.canett.soundbar.ui.EventsScreen
import com.canett.soundbar.ui.FavoritesScreen
import com.canett.soundbar.ui.MicScreen
import com.canett.soundbar.ui.MusicScreen
import com.canett.soundbar.ui.NowPlayingCard
import com.canett.soundbar.ui.RadioScreen
import com.canett.soundbar.ui.SettingsScreen
import com.canett.soundbar.ui.SoundBarTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // L'arabe et l'ourdou se lisent de droite à gauche, quelle que soit la langue du téléphone.
            val direction = if (I18n.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                SoundBarTheme { SoundBarScreen() }
            }
        }
    }
}

private class Tab(val key: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("tab.radios", Icons.Filled.Radio),
    Tab("tab.favorites", Icons.Filled.Favorite),
    Tab("tab.events", Icons.Filled.Campaign),
    Tab("tab.mic", Icons.Filled.Mic),
    Tab("tab.music", Icons.Filled.LibraryMusic),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundBarScreen() {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settingsOpen by rememberSaveable { mutableStateOf(store.settings.value.host.isBlank()) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        BarState.events.collect { snackbar.showSnackbar(it) }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (settingsOpen) {
        BackHandler { settingsOpen = false }
        SettingsScreen(store = store, onClose = { settingsOpen = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sound Bar · " + t(tabs[tab].key), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = t("common.settings"))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                NowPlayingCard(store)
                NavigationBar {
                    tabs.forEachIndexed { i, tb ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(tb.icon, contentDescription = null) },
                            label = { Text(t(tb.key), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> RadioScreen(store)
                1 -> FavoritesScreen(store)
                2 -> EventsScreen(store)
                3 -> MicScreen(store)
                else -> MusicScreen(store)
            }
        }
    }
}
