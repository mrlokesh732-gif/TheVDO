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
import kotlinx.coroutines.launch
import com.example.videoplayer.ui.animateColorScheme
import com.example.videoplayer.ui.PlayItem
import com.example.videoplayer.data.OpResult
import com.example.videoplayer.data.VideoShapeCache
import com.example.videoplayer.ui.smoothTween
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.activity.result.IntentSenderRequest
import android.widget.Toast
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
import com.example.videoplayer.ui.FIRST_RUN_THEME
import com.example.videoplayer.ui.WelcomeDialog
import com.example.videoplayer.ui.isSetupDone
import com.example.videoplayer.ui.markSetupDone
import com.example.videoplayer.ui.PermissionScreen
import com.example.videoplayer.ui.PlayerScreen
import com.example.videoplayer.ui.SettingsScreen
import com.example.videoplayer.ui.ThemeMode
import com.example.videoplayer.ui.ThemeStore
import com.example.videoplayer.ui.appStyleFor
import com.example.videoplayer.ui.buildColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.SideEffect
import com.example.videoplayer.data.BatterySaverStore
import com.example.videoplayer.data.PowerMode
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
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

/** সিস্টেমের অনুমতি-ডায়ালগের পরে যে কাজ চালাতে হবে। */
private sealed interface PendingOp {
    class Rename(val item: VideoItem, val newName: String) : PendingOp
    class Delete(val item: VideoItem) : PendingOp
}

/** retry = অনুমতির পরে কাজটি আবার চালাতে হবে (না হলে সিস্টেম নিজেই করে দিয়েছে)। */
private class PendingPermission(val op: PendingOp, val retry: Boolean)

@Composable
fun AppRoot(initialUri: String?) {
    val context = LocalContext.current
    val readPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    // Android 8–9: ফাইলের নাম বদল/মোছার জন্য write অনুমতিও লাগে
    val legacyWrite = Build.VERSION.SDK_INT <= 28

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, readPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        granted = ContextCompat.checkSelfPermission(context, readPermission) ==
            PackageManager.PERMISSION_GRANTED
    }
    // অনুমতি Settings থেকে বদলে অ্যাপে ফিরলে আবার যাচাই (PermissionScreen-এ আটকে না থাকতে)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = ContextCompat.checkSelfPermission(context, readPermission) ==
                    PackageManager.PERMISSION_GRANTED
                if (now != granted) granted = now
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(granted) {
        if (granted && legacyWrite &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    // rememberSaveable: স্ক্রিন ঘোরালে বা ব্যাকগ্রাউন্ডে গেলেও অবস্থা মনে থাকবে
    var selectedUri by rememberSaveable { mutableStateOf(initialUri) }
    // লিস্টের ক্রমে প্লেলিস্ট (শেষ হলে পরেরটি চলবে)। খালি হলে শুধু নির্বাচিত ভিডিও চলবে
    var playlist by remember { mutableStateOf<List<String>>(emptyList()) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    // ---------- Battery Saver (অ্যাপের নিজস্ব; সিস্টেম সেটিং বদলানো হয় না) ----------
    val batteryStore = remember { BatterySaverStore(context) }
    var battery by remember { mutableStateOf(batteryStore.load()) }
    var autoSaverActive by remember { mutableStateOf(false) }
    // ব্যবহারকারী "Restore normal" চাপলে ব্যাটারি আবার ফেরা পর্যন্ত অটো চালু হবে না
    val autoSuppressed = remember { booleanArrayOf(false) }
    val saverOn = battery.enabled || autoSaverActive
    SideEffect { PowerMode.saver = saverOn }

    // ব্যাটারি লেভেল: polling নয়, সিস্টেমের broadcast; শুধু অ্যাপ স্ক্রিনে থাকলে ও Auto চালু থাকলে
    DisposableEffect(lifecycleOwner, battery.auto, battery.threshold, battery.autoRestore) {
        if (!battery.auto) {
            autoSaverActive = false
            autoSuppressed[0] = false
            return@DisposableEffect onDispose { }
        }
        val threshold = battery.threshold
        val restore = battery.autoRestore

        fun evaluate(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return // তথ্য নেই: কিছু করা হয় না
            val percent = level * 100 / scale
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (percent <= threshold && !charging) {
                if (!autoSuppressed[0]) autoSaverActive = true
            } else if (charging || percent >= threshold + 5) {
                autoSuppressed[0] = false
                if (restore) autoSaverActive = false
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = evaluate(intent)
        }
        var registered = false
        fun stopListening() {
            if (!registered) return
            registered = false
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && !registered) {
                registered = true
                // sticky broadcast: নিবন্ধনের সাথে সাথে বর্তমান লেভেল পাওয়া যায়
                evaluate(
                    ContextCompat.registerReceiver(
                        context,
                        receiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                )
            } else if (event == Lifecycle.Event.ON_STOP) {
                stopListening()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListening()
        }
    }

    // থিম পছন্দ: ফোনে সংরক্ষিত, পরিবর্তন হলে সাথে সাথে সেভ হয়
    val themeStore = remember { ThemeStore(context) }
    var theme by remember {
        mutableStateOf(
            // একদম নতুন ইনস্টলে ডিফল্ট: AMOLED Dark, #00FFF4, Liquid Glass
            (if (themeStore.hasSaved()) themeStore.load() else FIRST_RUN_THEME).let { loaded ->
                // আগে ক্র্যাশ হয়ে থাকলে Liquid Glass বন্ধ করা হয়, যাতে অ্যাপ বারবার আটকে না যায়
                if (loaded.style == ThemeStyle.GLASS && CrashLog.read(context) != null) {
                    loaded.copy(style = ThemeStyle.BALANCE).also { themeStore.save(it) }
                } else {
                    loaded
                }
            }
        )
    }
    // প্রথমবার খোলার Setup popup (একবারই)
    var showSetup by remember { mutableStateOf(!isSetupDone(context)) }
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

    // refreshTick বাড়লে ভিডিওর তালিকা আবার পড়া হয় (Rename/Delete বা বাইরের পরিবর্তনের পরে)
    var refreshTick by remember { mutableIntStateOf(0) }
    val videos by produceState(
        initialValue = if (granted) VideoRepository.cachedVideos() else emptyList<VideoItem>(),
        granted,
        refreshTick
    ) {
        if (granted) {
            val loaded = try {
                withContext(Dispatchers.IO) { VideoRepository.loadVideos(context) { ensureActive() } }
            } catch (e: SecurityException) {
                null // অনুমতি চলে গেছে: আগের তালিকা থাকবে, পরের ON_RESUME-এ যাচাই হবে
            }
            // একই তালিকা এলে state বদলানো হয় না, তাই নিচের সব হিসাব আবার চলে না
            if (loaded != null && loaded != value) value = loaded
        } else {
            VideoRepository.clearCache()
            value = emptyList()
        }
    }

    // অন্য অ্যাপ/ক্যামেরা/ডাউনলোডে ভিডিও যোগ, মোছা বা বদলালে MediaStore জানায়
    var mediaChangeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mediaChangeTick++
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    // একসাথে অনেক পরিবর্তন এলে (নতুন tick আসলে এই effect নতুন করে শুরু হয়) একবারই পড়া হয়;
    // অ্যাপ স্ক্রিনে না থাকলে ফিরে আসা পর্যন্ত অপেক্ষা
    LaunchedEffect(mediaChangeTick) {
        if (mediaChangeTick > 0) {
            delay(if (PowerMode.saver) 5_000L else 700L)
            lifecycleOwner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
            refreshTick++
        }
    }

    // প্রতিটি ভিডিওর দেখার অবস্থা। প্লেয়ার বন্ধ হওয়ার পরে (সেভ শেষ হওয়ার পরে) আবার পড়া হয়,
    // তাই LaunchedEffect ব্যবহার: এটি বর্তমান ফ্রেমের পরে চলে, আগে নয়।
    val resumeStore = remember { ResumeStore(context) }
    // ভিডিও portrait না landscape, আগে থেকে মাপা থাকে (player খোলার সময় অপেক্ষা লাগে না)
    val shapeCache = remember { VideoShapeCache(context) }
    var playback by remember { mutableStateOf<Map<String, PlaybackInfo>>(emptyMap()) }
    val current = selectedUri
    LaunchedEffect(videos, current) {
        val loaded = withContext(Dispatchers.IO) {
            videos.associate { it.uri.toString() to resumeStore.info(it.uri.toString()) }
        }
        // কিছু না বদলালে state বদলানো হয় না: তালিকা আবার হিসাব হয় না
        if (loaded != playback) playback = loaded
    }

    // ---------- Rename / Delete ----------
    val scope = rememberCoroutineScope()
    // নতুন ফোল্ডার/প্লেলিস্টে গেলে আগের মাপার কাজ বাতিল (যা মাপা হয়েছে তা সেভ থাকে)
    val prefetchJob = remember { arrayOfNulls<Job>(1) }
    fun startPrefetch(list: List<VideoItem>) {
        if (PowerMode.saver) return // Battery Saver: আগে-থেকে মাপা বন্ধ, শুধু খোলার সময় মাপা হবে
        prefetchJob[0]?.cancel()
        prefetchJob[0] = scope.launch { shapeCache.prefetch(list) }
    }
    var pendingPermission by remember { mutableStateOf<PendingPermission?>(null) }
    var retryOp by remember { mutableStateOf<PendingOp?>(null) }

    val permissionDialogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingPermission
        pendingPermission = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            if (pending.retry) {
                retryOp = pending.op
            } else {
                (pending.op as? PendingOp.Delete)?.let { resumeStore.clear(it.item.uri.toString()) }
                refreshTick++
            }
        }
    }

    suspend fun perform(op: PendingOp): OpResult = withContext(Dispatchers.IO) {
        when (op) {
            is PendingOp.Rename -> VideoRepository.rename(context, op.item, op.newName)
            is PendingOp.Delete -> VideoRepository.delete(context, op.item)
        }
    }

    fun onOpDone(op: PendingOp) {
        if (op is PendingOp.Delete) resumeStore.clear(op.item.uri.toString())
        refreshTick++
    }

    fun startOp(op: PendingOp) {
        scope.launch {
            when (val result = perform(op)) {
                is OpResult.Done -> onOpDone(op)
                is OpResult.NeedsPermission -> {
                    pendingPermission = PendingPermission(op, result.retryAfter)
                    permissionDialogLauncher.launch(IntentSenderRequest.Builder(result.sender).build())
                }
                is OpResult.Failed ->
                    Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // অনুমতি পাওয়ার পরে একই কাজ আবার চালানো
    LaunchedEffect(retryOp) {
        val op = retryOp ?: return@LaunchedEffect
        retryOp = null
        when (val result = perform(op)) {
            is OpResult.Done -> onOpDone(op)
            is OpResult.NeedsPermission ->
                Toast.makeText(context, "Permission denied", Toast.LENGTH_SHORT).show()
            is OpResult.Failed ->
                Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
        }
    }

    // Settings খোলা থাকলে Back চাপলে Settings বন্ধ হবে
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    // অ্যাপ প্রথম কবে চালু হয়েছিল: এর পরে যোগ হওয়া ভিডিওতেই NEW দেখাবে
    val firstInstallSec = remember { loadFirstInstallSec(context) }

    // থিম/রং বদলালে ধীরে ধীরে মিশে যাবে
    MaterialTheme(colorScheme = animateColorScheme(buildColorScheme(theme, systemDark))) {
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
                            onOpenVideo = { item, list ->
                                // ক্লিক করলেই "দেখা" হিসেবে গণ্য হবে
                                resumeStore.markOpened(item.uri.toString())
                                playlist = list.map { it.uri.toString() }
                                scope.launch {
                                    // মাপ জানা না থাকলে শুধু এই ভিডিওটিই চট করে মেপে নিয়ে খোলা
                                    if (shapeCache.get(item) == null) {
                                        withContext(Dispatchers.IO) { shapeCache.measure(item) }
                                    }
                                    selectedUri = item.uri.toString()
                                    // বাকি প্লেলিস্টের মাপ ব্যাকগ্রাউন্ডে (অটো-নেক্সটের জন্য)
                                    startPrefetch(list)
                                }
                            },
                            onFolderOpened = { list -> startPrefetch(list) },
                            onRename = { item, newName -> startOp(PendingOp.Rename(item, newName)) },
                            onDelete = { item -> startOp(PendingOp.Delete(item)) },
                            onOpenSettings = { settingsOpen = true }
                        )
                    } else {
                        PermissionScreen(
                            onRequest = {
                                val list = if (legacyWrite) {
                                    arrayOf(readPermission, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                } else {
                                    arrayOf(readPermission)
                                }
                                permissionLauncher.launch(list)
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = settingsOpen,
                        enter = slideInHorizontally(smoothTween(260)) { it / 4 } + fadeIn(smoothTween(260)),
                        exit = slideOutHorizontally(smoothTween(220)) { it / 4 } + fadeOut(smoothTween(220))
                    ) {
                        SettingsScreen(
                            settings = theme,
                            onChange = {
                                theme = it
                                themeStore.save(it)
                            },
                            battery = battery,
                            autoSaverActive = autoSaverActive,
                            onBatteryChange = {
                                battery = it
                                batteryStore.save(it)
                            },
                            onRestoreNormal = {
                                autoSaverActive = false
                                autoSuppressed[0] = true
                            },
                            onBack = { settingsOpen = false }
                        )
                    }

                    if (showSetup) {
                        WelcomeDialog(
                            settings = theme,
                            onChange = {
                                theme = it
                                themeStore.save(it)
                            },
                            onContinue = {
                                themeStore.save(theme)
                                markSetupDone(context)
                                showSetup = false
                            }
                        )
                    }

                    // প্লেয়ার খোলা/বন্ধে নরম ফেড
                    AnimatedContent(
                        targetState = current,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { fadeIn(smoothTween(220)) togetherWith fadeOut(smoothTween(180)) },
                        label = "playerTransition"
                    ) { uriString ->
                        if (uriString != null) {
                            val session = remember(uriString) {
                                val uris = if (playlist.contains(uriString)) playlist else listOf(uriString)
                                val byUri = videos.associateBy { it.uri.toString() }
                                val items = uris.map { u ->
                                    val parsed = Uri.parse(u)
                                    val video = byUri[u]
                                    PlayItem(
                                        uri = parsed,
                                        title = video?.name ?: parsed.lastPathSegment ?: "Video",
                                        portrait = video?.let { shapeCache.get(it) }
                                    )
                                }
                                items to uris.indexOf(uriString)
                            }
                            PlayerScreen(
                                items = session.first,
                                startIndex = session.second,
                                onBack = { selectedUri = null }
                            )
                        }
                    }
                }
            }
        }
    }
}
