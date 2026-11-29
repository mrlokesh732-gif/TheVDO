package com.example.videoplayer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import com.example.videoplayer.data.PlaybackInfo
import com.example.videoplayer.ui.ThemeStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.videoplayer.data.ResumeStore
import com.example.videoplayer.data.VideoItem
import com.example.videoplayer.data.VideoRepository
import com.example.videoplayer.ui.LocalAppStyle
import com.example.videoplayer.ui.LocalFirstInstallSec
import com.example.videoplayer.ui.loadFirstInstallSec
import com.example.videoplayer.ui.LibraryScreen
import com.example.videoplayer.ui.PermissionScreen
import com.example.videoplayer.ui.PlayerScreen
import com.example.videoplayer.ui.SettingsScreen
import com.example.videoplayer.ui.ThemeMode
import com.example.videoplayer.ui.ThemeStore
import com.example.videoplayer.ui.appStyleFor
import com.example.videoplayer.ui.buildColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // ক্র্যাশ হলে কারণ ফোনে সংরক্ষিত হবে (Settings-এ দেখা যাবে)
        CrashLog.install(this)

        // Status bar পারদর্শী; আইকনের রং থিম অনুযায়ী AppRoot-এ ঠিক হয়
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        // অন্য অ্যাপ/ফাইল ম্যানেজার থেকে "Open with" করলে সরাসরি সেই ভিডিও চালাবে
        val initialUri = if (intent?.action == Intent.ACTION_VIEW) intent.data?.toString() else null

        setContent {
            AppRoot(initialUri)
        }
    }
}

@Composable
fun AppRoot(initialUri: String?) {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    // rememberSaveable: স্ক্রিন ঘোরালে বা ব্যাকগ্রাউন্ডে গেলেও অবস্থা মনে থাকবে
    var selectedUri by rememberSaveable { mutableStateOf(initialUri) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    // থিম পছন্দ: ফোনে সংরক্ষিত, পরিবর্তন হলে সাথে সাথে সেভ হয়
    val themeStore = remember { ThemeStore(context) }
    var theme by remember {
        mutableStateOf(
            themeStore.load().let { loaded ->
                // আগে ক্র্যাশ হয়ে থাকলে Liquid Glass বন্ধ করা হয়, যাতে অ্যাপ বারবার আটকে না যায়
                if (loaded.style == ThemeStyle.GLASS && CrashLog.read(context) != null) {
                    loaded.copy(style = ThemeStyle.BALANCE).also { themeStore.save(it) }
                } else {
                    loaded
                }
            }
        )
    }
    val systemDark = isSystemInDarkTheme()
    val darkNow = when (theme.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    // ডার্ক থিমে সাদা আইকন, লাইট থিমে কালো আইকন
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkNow
            controller.isAppearanceLightNavigationBars = !darkNow
        }
    }

    val videos by produceState(initialValue = emptyList<VideoItem>(), granted) {
        value = if (granted) {
            withContext(Dispatchers.IO) { VideoRepository.loadVideos(context) }
        } else {
            emptyList()
        }
    }

    // প্রতিটি ভিডিওর দেখার অবস্থা। প্লেয়ার বন্ধ হওয়ার পরে (সেভ শেষ হওয়ার পরে) আবার পড়া হয়,
    // তাই LaunchedEffect ব্যবহার: এটি বর্তমান ফ্রেমের পরে চলে, আগে নয়।
    val resumeStore = remember { ResumeStore(context) }
    var playback by remember { mutableStateOf<Map<String, PlaybackInfo>>(emptyMap()) }
    LaunchedEffect(videos, selectedUri) {
        playback = withContext(Dispatchers.IO) {
            videos.associate { it.uri.toString() to resumeStore.info(it.uri.toString()) }
        }
    }

    val current = selectedUri

    // Settings খোলা থাকলে Back চাপলে Settings বন্ধ হবে
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    // অ্যাপ প্রথম কবে চালু হয়েছিল: এর পরে যোগ হওয়া ভিডিওতেই NEW দেখাবে
    val firstInstallSec = remember { loadFirstInstallSec(context) }

    MaterialTheme(colorScheme = buildColorScheme(theme, systemDark)) {
        CompositionLocalProvider(
            LocalAppStyle provides appStyleFor(theme.style),
            LocalFirstInstallSec provides firstInstallSec
        ) {
            Surface(Modifier.fillMaxSize()) {
                // লাইব্রেরি সবসময় থাকে; Settings ও প্লেয়ার তার উপরে খোলে,
                // তাই ফোল্ডার/সার্চের অবস্থা হারায় না
                Box(Modifier.fillMaxSize()) {
                    if (granted) {
                        LibraryScreen(
                            videos = videos,
                            playback = playback,
                            onOpenVideo = {
                                // ক্লিক করলেই "দেখা" হিসেবে গণ্য হবে
                                resumeStore.markOpened(it.uri.toString())
                                selectedUri = it.uri.toString()
                            },
                            onOpenSettings = { settingsOpen = true }
                        )
                    } else {
                        PermissionScreen(onRequest = { permissionLauncher.launch(permission) })
                    }

                    if (settingsOpen) {
                        SettingsScreen(
                            settings = theme,
                            onChange = {
                                theme = it
                                themeStore.save(it)
                            },
                            onBack = { settingsOpen = false }
                        )
                    }

                    if (current != null) {
                        val uri = Uri.parse(current)
                        val title = videos.find { it.uri.toString() == current }?.name
                            ?: uri.lastPathSegment
                            ?: "Video"
                        PlayerScreen(
                            videoUri = uri,
                            title = title,
                            onBack = { selectedUri = null }
                        )
                    }
                }
            }
        }
    }
}
