package com.example.videoplayer.ui

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.content.res.Resources
import android.provider.Settings
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Remove
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import java.util.Locale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.VideoSize
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.videoplayer.data.PowerMode
import com.example.videoplayer.data.ResumeStore
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L

/** স্ক্রিনে চেপে ধরে রাখলে এই স্পিডে চলে। */
private const val HOLD_SPEED = 2f
private const val CONTROLS_HIDE_DELAY_MS = 3_000L

private const val SPEED_MIN = 0.25f
private const val SPEED_MAX = 3f
private const val SPEED_STEP = 0.05f

private val RESIZE_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Fill",
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom"
)

/** প্লেলিস্টের একটি ভিডিও। */
/** portrait = আগে মাপা থাকলে true/false, না জানা থাকলে null। */
data class PlayItem(val uri: Uri, val title: String, val portrait: Boolean? = null)

/** ফোনের বর্তমান brightness (0..1)। পড়া না গেলে ০.৫। */
private fun systemBrightnessFraction(context: Context): Float = try {
    val value = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    val maxId = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
    val max = if (maxId != 0) Resources.getSystem().getInteger(maxId) else 255
    (value.toFloat() / max.coerceAtLeast(1)).coerceIn(0.01f, 1f)
} catch (e: Exception) {
    0.5f
}

/**
 * items = প্লেলিস্ট (লিস্টের ক্রম অনুযায়ী), startIndex = যেটি আগে চলবে।
 * একটি ভিডিও শেষ হলে পরেরটি নিজে চলে; শেষটি শেষ হলে প্লেয়ার বন্ধ হয়ে লিস্টে ফেরে।
 */
@Composable
fun PlayerScreen(items: List<PlayItem>, startIndex: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val window = activity?.window
    val lifecycleOwner = LocalLifecycleOwner.current
    val resumeStore = remember { ResumeStore(context) }
    val onBackState by rememberUpdatedState(onBack)
    val safeStart = startIndex.coerceIn(0, items.lastIndex)

    // ---------- Player ----------
    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            // অডিও ফোকাস: ফোন কল/অন্য অ্যাপের শব্দে নিজে থেমে যায়, ফোকাস ফিরলে আগে চললে আবার চলে
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            // হেডফোন খুললে/ব্লুটুথ কাটলে সাথে সাথে pause
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
            val mediaItems = items.map {
                MediaItem.Builder().setUri(it.uri).setMediaId(it.uri.toString()).build()
            }
            // আগের জায়গা থেকে শুরু
            setMediaItems(mediaItems, safeStart, resumeStore.get(items[safeStart].uri.toString()))
            prepare()
            playWhenReady = true
        }
    }

    // ---------- UI state ----------
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var speedPanelOpen by remember { mutableStateOf(false) }
    // চেপে ধরলে 2x
    var holdingFast by remember { mutableStateOf(false) }
    // Double-tap skip-এর animation (+10 / -10): কোনো কন্ট্রোল বা ছায়া আসে না
    var skipForward by remember { mutableStateOf(true) }
    var skipTotal by remember { mutableIntStateOf(0) }
    var skipVisible by remember { mutableStateOf(false) }
    var skipPending by remember { mutableStateOf(false) }
    var skipTick by remember { mutableIntStateOf(0) }
    var lastSkipAt by remember { mutableLongStateOf(0L) }
    var resizeIndex by remember { mutableIntStateOf(0) }
    // স্ক্রিন জাগিয়ে রাখা: চলার সময় সবসময়, থামালে ৩০ সেকেন্ড পর ছেড়ে দেয় (স্বাভাবিক স্ক্রিন-অফ চলবে)
    var keepAwake by remember { mutableStateOf(true) }
    var indicator by remember { mutableStateOf<String?>(null) }
    var indicatorText by remember { mutableStateOf("") }
    var currentIndex by remember { mutableIntStateOf(safeStart) }
    // null = ভিডিওর মাপ এখনো জানা যায়নি; true = পোর্ট্রেট (9:16, 1:1 ইত্যাদি), false = ল্যান্ডস্কেপ
    var portrait by remember { mutableStateOf(items[safeStart].portrait) }

    // ---------- Brightness & volume ----------
    var brightness by remember {
        // আগে অ্যাপের নিজের মান, না থাকলে ফোনের বর্তমান brightness থেকে শুরু
        mutableFloatStateOf(
            (window?.attributes?.screenBrightness ?: -1f).takeIf { it >= 0f }
                ?: systemBrightnessFraction(context)
        )
    }
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var volumeLevel by remember {
        mutableFloatStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        )
    }

    // ---------- Helper functions ----------
    fun poke() {
        controlsVisible = true
        interactionTick++
    }

    fun seekBy(deltaMs: Long) {
        val target = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        exoPlayer.seekTo(target)
        poke()
    }

    // Double-tap skip: কন্ট্রোল না দেখিয়ে, সবচেয়ে কাছের keyframe-এ লাফ (দ্রুত)
    fun doubleTapSkip(forward: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val sameRun = skipTotal != 0 && skipForward == forward && now - lastSkipAt < 1200L
        skipTotal = if (sameRun) skipTotal + 10 else 10
        skipForward = forward
        lastSkipAt = now

        val delta = if (forward) SEEK_STEP_MS else -SEEK_STEP_MS
        var target = (exoPlayer.currentPosition + delta).coerceAtLeast(0L)
        val dur = exoPlayer.duration
        if (dur > 0) target = target.coerceAtMost(dur)
        exoPlayer.setSeekParameters(
            if (forward) SeekParameters.NEXT_SYNC else SeekParameters.PREVIOUS_SYNC
        )
        exoPlayer.seekTo(target)
        // seek-এর নির্দেশ পাঠানোর পরেই EXACT-এ ফেরানো (নির্দেশ ক্রম মেনে চলে), যাতে পরের seek keyframe-এ আটকে না যায়
        exoPlayer.setSeekParameters(SeekParameters.EXACT)

        // seek শেষ হলে (বা ৩০০ms পরে) animation দেখাবে
        skipPending = true
        skipTick++
    }

    fun startHold() {
        if (locked || holdingFast) return
        holdingFast = true
        controlsVisible = false
        speedPanelOpen = false
        exoPlayer.setPlaybackSpeed(HOLD_SPEED)
        // pause থাকলেও চলবে; ছাড়লে ভিডিও চলতেই থাকবে
        exoPlayer.play()
    }

    fun endHold() {
        if (!holdingFast) return
        holdingFast = false
        exoPlayer.setPlaybackSpeed(speed)
    }

    fun setSpeed(value: Float) {
        // ০.০৫ ধাপে মেলানো, যাতে 1.05, 1.10 ... ঠিক থাকে
        val snapped = (value.coerceIn(SPEED_MIN, SPEED_MAX) * 20f).roundToInt() / 20f
        speed = snapped
        exoPlayer.setPlaybackSpeed(snapped)
        poke()
    }

    fun saveCurrent(touchLast: Boolean = true) {
        // ত্রুটির অবস্থায় পজিশন ০ হয়ে থাকে; তখন সেভ করলে আগের resume জায়গা মুছে যেত
        if (exoPlayer.playerError != null) return
        exoPlayer.currentMediaItem?.mediaId?.let { id ->
            resumeStore.save(id, exoPlayer.currentPosition, exoPlayer.duration, touchLast)
        }
    }

    // বন্ধ করার আগেই পজিশন সেভ, যাতে লিস্টে ফিরেই সঠিক অবস্থা দেখা যায়
    // একবারই বের হওয়া: Back, ভিডিও শেষ বা ত্রুটি একসাথে এলে দুইবার navigate হয় না
    val leftScreen = remember { booleanArrayOf(false) }
    fun leave() {
        if (leftScreen[0]) return
        leftScreen[0] = true
        onBackState()
    }

    fun closePlayer() {
        exoPlayer.pause()
        saveCurrent()
        leave()
    }

    fun applyVideoSize(size: VideoSize) {
        if (size.width > 0 && size.height > 0) {
            val displayWidth = size.width * size.pixelWidthHeightRatio
            portrait = displayWidth <= size.height
        }
    }

    fun applyBrightness(fraction: Float) {
        brightness = (brightness + fraction).coerceIn(0.01f, 1f)
        window?.let { w ->
            w.attributes = w.attributes.also { it.screenBrightness = brightness }
        }
        indicator = "Brightness ${(brightness * 100).toInt()}%"
    }

    fun applyVolume(fraction: Float) {
        volumeLevel = (volumeLevel + fraction).coerceIn(0f, 1f)
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            (volumeLevel * maxVolume).roundToInt(),
            0
        )
        indicator = "Volume ${(volumeLevel * 100).toInt()}%"
    }

    // ---------- Effects ----------

    // Player listener + release + resume-position save
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                isPlaying = isPlayingNow
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                applyVideoSize(videoSize)
            }

            // একটি ভিডিও নিজে নিজে শেষ হলে: সেটি Watched
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    oldPosition.mediaItem?.mediaId?.let { resumeStore.markWatched(it) }
                }
                // seek হলে (বিশেষ করে থামানো অবস্থায়) seek bar সাথে সাথে নতুন জায়গায়
                if (reason == Player.DISCONTINUITY_REASON_SEEK && !seeking) {
                    position = exoPlayer.currentPosition
                }
                // skip সম্পন্ন: এবার +10 / -10 animation
                if (reason == Player.DISCONTINUITY_REASON_SEEK && skipPending) {
                    skipPending = false
                    skipVisible = true
                }
            }

            // পরের ভিডিও চালু হলে: শিরোনাম বদলানো, "দেখা" হিসেবে গণ্য, আগের জায়গা থাকলে সেখান থেকে
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = exoPlayer.currentMediaItemIndex
                // পরের ভিডিওর মাপ আগে মাপা থাকলে সাথে সাথেই ঘুরবে
                items.getOrNull(currentIndex)?.portrait?.let { portrait = it }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    val id = mediaItem?.mediaId
                    if (id != null) {
                        resumeStore.markOpened(id)
                        val saved = resumeStore.get(id)
                        if (saved > 0) exoPlayer.seekTo(saved)
                    }
                }
            }

            // লিস্টের শেষ ভিডিও শেষ হলে প্লেয়ার বন্ধ
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    exoPlayer.currentMediaItem?.mediaId?.let { resumeStore.markWatched(it) }
                    exoPlayer.pause()
                    leave()
                }
            }

            // চালানো যায় না এমন/নষ্ট ফাইল: বার্তা দেখিয়ে পরেরটি চালায়, না থাকলে লিস্টে ফেরে
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(context, "This video can't be played", Toast.LENGTH_SHORT).show()
                if (exoPlayer.hasNextMediaItem()) {
                    exoPlayer.seekToNextMediaItem()
                    exoPlayer.prepare()
                    exoPlayer.play()
                } else {
                    leave()
                }
            }
        }
        exoPlayer.addListener(listener)
        applyVideoSize(exoPlayer.videoSize)
        onDispose {
            saveCurrent()
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // অ্যাপ ব্যাকগ্রাউন্ডে গেলে পজ ও পজিশন সেভ
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                endHold()
                exoPlayer.pause()
                saveCurrent()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Seek bar আপডেট: সময় ও seek bar শুধু কন্ট্রোল দেখা গেলেই লাগে, তাই লুকানো থাকলে polling বন্ধ।
    // কন্ট্রোল আবার এলে effect নতুন করে শুরু হয়ে সাথে সাথে সঠিক মান বসায়।
    val barVisible = controlsVisible && !locked
    LaunchedEffect(exoPlayer, barVisible) {
        if (!barVisible) return@LaunchedEffect
        while (true) {
            if (!seeking) position = exoPlayer.currentPosition
            duration = exoPlayer.duration.coerceAtLeast(0L)
            // থামানো অবস্থায় অবস্থান প্রায় বদলায় না; seek হলে listener সাথে সাথে আপডেট করে
            delay(if (isPlaying && !PowerMode.saver) 250L else 500L)
        }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            keepAwake = true
        } else {
            delay(30_000)
            keepAwake = false
        }
    }

    // চলার সময় নিয়মিত পজিশন সেভ (Battery Saver-এ কম ঘন ঘন): অ্যাপ হঠাৎ বন্ধ হলেও কাছাকাছি জায়গা থেকে শুরু হবে
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(if (PowerMode.saver) 30_000L else 15_000L)
            saveCurrent(touchLast = false)
        }
    }

    // ৩ সেকেন্ড পর কন্ট্রোল নিজে থেকে লুকানো (চালু থাকলে)
    LaunchedEffect(controlsVisible, isPlaying, interactionTick) {
        if (controlsVisible && isPlaying) {
            delay(CONTROLS_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    // seek-এর callback না এলেও ৩০০ms পরে animation দেখাবে
    LaunchedEffect(skipTick) {
        if (skipTick > 0) {
            delay(300)
            if (skipPending) {
                skipPending = false
                skipVisible = true
            }
        }
    }
    // animation কিছুক্ষণ পর নিজে মিলিয়ে যাবে; পরপর tap করলে সময় বাড়ে
    LaunchedEffect(skipVisible, skipTick) {
        if (skipVisible) {
            delay(700)
            skipVisible = false
        }
    }

    // Indicator (Brightness/Volume/Seek) কিছুক্ষণ পর মুছে যাবে
    LaunchedEffect(indicator) {
        val text = indicator
        if (text != null) {
            indicatorText = text
            delay(900)
            indicator = null
        }
    }

    // Fullscreen + landscape; স্ক্রিন ছাড়লে আগের অবস্থায় ফেরত
    DisposableEffect(Unit) {
        val originalOrientation = activity?.requestedOrientation
        val insetsController = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        // মাপ আগে থেকে জানা থাকলে খোলার সাথে সাথেই সঠিক দিকে
        portrait?.let { isPortrait ->
            activity?.requestedOrientation = if (isPortrait) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation =
                originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.let { w ->
                w.attributes = w.attributes.also { it.screenBrightness = -1f } // system brightness
            }
        }
    }

    // ভিডিওর মাপ অনুযায়ী ঘোরানো: পোর্ট্রেট ভিডিও পোর্ট্রেটে, ল্যান্ডস্কেপ ভিডিও ল্যান্ডস্কেপে
    LaunchedEffect(portrait) {
        portrait?.let { isPortrait ->
            activity?.requestedOrientation = if (isPortrait) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    BackHandler { closePlayer() }

    // ---------- UI ----------
    val showControls = controlsVisible && !locked
    val isPortrait = portrait == true

    // কন্ট্রোল লুকালে speed panel-ও বন্ধ হয়ে যায়
    LaunchedEffect(showControls) {
        if (!showControls) speedPanelOpen = false
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {

        // ভিডিও
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                }
            },
            update = { view ->
                view.resizeMode = RESIZE_MODES[resizeIndex].first
                view.keepScreenOn = keepAwake
            },
            // স্ক্রিন ছাড়লে view থেকে player সরানো: surface ও listener ঝুলে থাকে না
            onRelease = { view -> view.player = null }
        )

        // Gesture layer: বাঁ পাশ = brightness + double tap back, ডান পাশ = volume + double tap forward
        // চেপে ধরলে 2x; কিনারা থেকে শুরু হওয়া swipe (সিস্টেমের) উপেক্ষা করা হয়
        Row(Modifier.fillMaxSize()) {
            GestureZone(
                locked = locked,
                outerLeft = true,
                onTap = { if (controlsVisible) controlsVisible = false else poke() },
                onDoubleTap = { doubleTapSkip(forward = false) },
                onHoldStart = { startHold() },
                onHoldEnd = { endHold() },
                onVerticalDrag = { fraction -> if (!holdingFast) applyBrightness(fraction) }
            )
            GestureZone(
                locked = locked,
                outerLeft = false,
                onTap = { if (controlsVisible) controlsVisible = false else poke() },
                onDoubleTap = { doubleTapSkip(forward = true) },
                onHoldStart = { startHold() },
                onHoldEnd = { endHold() },
                onVerticalDrag = { fraction -> if (!holdingFast) applyVolume(fraction) }
            )
        }

        // Double-tap skip animation: ছায়া/বক্স ছাড়া, শুধু আইকন ও সংখ্যা, যে পাশে tap করা হয়েছে সেখানে
        AnimatedVisibility(
            visible = skipVisible,
            modifier = Modifier
                .align(if (skipForward) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 56.dp),
            enter = fadeIn(smoothTween(120)) + scaleIn(smoothTween(160), initialScale = 0.8f),
            exit = fadeOut(smoothTween(250))
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = if (skipForward) Icons.Filled.FastForward else Icons.Filled.FastRewind,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = if (skipForward) "+$skipTotal" else "-$skipTotal",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge.copy(
                        shadow = Shadow(color = Color.Black, blurRadius = 8f)
                    )
                )
            }
        }

        // চেপে ধরলে ছোট "2.00x" লেখা; কন্ট্রোল আসে না
        AnimatedVisibility(
            visible = holdingFast,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(top = 24.dp),
            enter = fadeIn(smoothTween(150)),
            exit = fadeOut(smoothTween(200))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("${formatSpeed(HOLD_SPEED)}x", color = Color.White)
                Icon(
                    imageVector = Icons.Filled.FastForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(start = 6.dp).size(18.dp)
                )
            }
        }

        // Gesture indicator (Brightness 40%, Volume 70% ইত্যাদি)
        AnimatedVisibility(
            visible = indicator != null,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(smoothTween(120)),
            exit = fadeOut(smoothTween(250))
        ) {
            Text(
                text = indicatorText,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // কালো ছায়া: নরমভাবে মিশে যায়
        AnimatedVisibility(
            visible = showControls,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(smoothTween(280)),
            exit = fadeOut(smoothTween(280))
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
        }

        // উপরের বার: উপর থেকে নেমে আসে, লুকালে উপরে উঠে যায়
        AnimatedVisibility(
            visible = showControls,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(smoothTween(280)) + slideInVertically(smoothTween(280)) { -it / 2 },
            exit = fadeOut(smoothTween(220)) + slideOutVertically(smoothTween(220)) { -it / 2 }
        ) {
            ControlsTopBar(
                title = items[currentIndex.coerceIn(0, items.lastIndex)].title,
                speedLabel = "${formatSpeed(speed)}x",
                resizeLabel = RESIZE_MODES[resizeIndex].second,
                onBack = { closePlayer() },
                onSpeedClick = {
                    speedPanelOpen = !speedPanelOpen
                    poke()
                },
                onResizeClick = {
                    resizeIndex = (resizeIndex + 1) % RESIZE_MODES.size
                    poke()
                },
                onLockClick = {
                    locked = true
                    controlsVisible = false
                }
            )
        }

        // মাঝের বাটন: নরম fade + ছোট scale
        AnimatedVisibility(
            visible = showControls,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(smoothTween(280)) + scaleIn(smoothTween(280), initialScale = 0.85f),
            exit = fadeOut(smoothTween(220)) + scaleOut(smoothTween(220), targetScale = 0.85f)
        ) {
            ControlsCenter(
                isPlaying = isPlaying,
                onPlayPause = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    poke()
                },
                onSeekBack = { seekBy(-SEEK_STEP_MS) },
                onSeekForward = { seekBy(SEEK_STEP_MS) }
            )
        }

        // নিচে: speed panel (চাইলে) এবং seek bar, নিচ থেকে উঠে আসে
        Column(
            Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = showControls && speedPanelOpen,
                enter = fadeIn(smoothTween(240)) + slideInVertically(smoothTween(240)) { it / 2 },
                exit = fadeOut(smoothTween(180)) + slideOutVertically(smoothTween(180)) { it / 2 }
            ) {
                SpeedPanel(speed = speed, onSpeedChange = { setSpeed(it) })
            }
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(smoothTween(280)) + slideInVertically(smoothTween(280)) { it / 2 },
                exit = fadeOut(smoothTween(220)) + slideOutVertically(smoothTween(220)) { it / 2 }
            ) {
                ControlsBottomBar(
                    position = position,
                    duration = duration,
                    onSeek = { value ->
                        seeking = true
                        position = value.toLong()
                        poke()
                    },
                    onSeekFinished = {
                        exoPlayer.setSeekParameters(SeekParameters.EXACT)
                        exoPlayer.seekTo(position)
                        seeking = false
                        poke()
                    }
                )
            }
        }

        // Lock অবস্থায় শুধু unlock বাটন: landscape-এ বাঁ দিকের উপরে, portrait-এ আগের জায়গায়
        AnimatedVisibility(
            visible = controlsVisible && locked,
            modifier = Modifier
                .align(if (isPortrait) Alignment.CenterStart else Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(16.dp),
            enter = fadeIn(smoothTween(250)),
            exit = fadeOut(smoothTween(250))
        ) {
            IconButton(
                onClick = {
                    locked = false
                    poke()
                }
            ) {
                Icon(
                    imageVector = Icons.Filled.LockOpen,
                    contentDescription = "Unlock",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

private fun formatSpeed(speed: Float): String = String.format(Locale.US, "%.2f", speed)

/**
 * স্ক্রিনের অর্ধেক অংশের touch হ্যান্ডলার।
 * Tap = কন্ট্রোল দেখানো/লুকানো, Double tap = skip, চেপে ধরা = 2x,
 * Vertical drag = brightness/volume (কিনারা থেকে শুরু হলে নয়)।
 * outerLeft = এই অংশের বাইরের কিনারা স্ক্রিনের বাঁ দিকে (না হলে ডান দিকে)।
 */
@Composable
private fun RowScope.GestureZone(
    locked: Boolean,
    outerLeft: Boolean,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    onVerticalDrag: (Float) -> Unit
) {
    val currentTap by rememberUpdatedState(onTap)
    val currentDoubleTap by rememberUpdatedState(onDoubleTap)
    val currentHoldStart by rememberUpdatedState(onHoldStart)
    val currentHoldEnd by rememberUpdatedState(onHoldEnd)
    val currentDrag by rememberUpdatedState(onVerticalDrag)

    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .pointerInput(locked) {
                detectTapGestures(
                    // আঙুল ওঠালে বা বাতিল হলে 2x বন্ধ (ধরা না থাকলে কিছুই হয় না)
                    onPress = {
                        if (!locked) {
                            tryAwaitRelease()
                            currentHoldEnd()
                        }
                    },
                    onLongPress = { if (!locked) currentHoldStart() },
                    onTap = { currentTap() },
                    onDoubleTap = { if (!locked) currentDoubleTap() }
                )
            }
            .pointerInput(locked) {
                if (!locked) {
                    // উপর/নিচ ও পাশের কিনারা সিস্টেমের swipe-এর জায়গা (সময়/চার্জ, Home, Back)
                    val sideEdge = 28.dp.toPx()
                    val verticalEdge = 56.dp.toPx()
                    var allowed = true
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val nearTopOrBottom =
                                offset.y < verticalEdge || offset.y > size.height - verticalEdge
                            val nearSide = if (outerLeft) {
                                offset.x < sideEdge
                            } else {
                                offset.x > size.width - sideEdge
                            }
                            allowed = !(nearTopOrBottom || nearSide)
                        },
                        onDragEnd = { allowed = true },
                        onDragCancel = { allowed = true },
                        onVerticalDrag = { change, dragAmount ->
                            if (allowed) {
                                change.consume()
                                // উপরে টানলে বাড়বে, নিচে টানলে কমবে
                                currentDrag(-dragAmount / size.height)
                            }
                        }
                    )
                }
            }
    )
}

@Composable
private fun ControlsTopBar(
    title: String,
    speedLabel: String,
    resizeLabel: String,
    onBack: () -> Unit,
    onSpeedClick: () -> Unit,
    onResizeClick: () -> Unit,
    onLockClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }
        Text(
            text = title,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onSpeedClick) { Text(speedLabel, color = Color.White) }
        TextButton(onClick = onResizeClick) { Text(resizeLabel, color = Color.White) }
        IconButton(onClick = onLockClick) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Lock",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun ControlsCenter(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        IconButton(onClick = onSeekBack) {
            Icon(
                imageVector = Icons.Filled.Replay10,
                contentDescription = "Back 10 seconds",
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
        IconButton(onClick = onPlayPause) {
            // Play ↔ Pause আইকন নরমভাবে বদলায়
            Crossfade(
                targetState = isPlaying,
                animationSpec = smoothTween(160),
                label = "playPause"
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(64.dp)
                )
            }
        }
        IconButton(onClick = onSeekForward) {
            Icon(
                imageVector = Icons.Filled.Forward10,
                contentDescription = "Forward 10 seconds",
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
private fun ControlsBottomBar(
    position: Long,
    duration: Long,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit
) {
    val safeMax = maxOf(duration, 1L)
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatTime(position), color = Color.White)
        ThinSlider(
            value = position.coerceIn(0L, safeMax).toFloat(),
            valueRange = 0f..safeMax.toFloat(),
            onValueChange = onSeek,
            onValueChangeFinished = onSeekFinished,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
        )
        Text(formatTime(duration), color = Color.White)
    }
}

/** ( − 1.00 + ) এবং নিচে হালকা slider: + চাপলে 1.05, − চাপলে 0.95 এভাবে বাড়ে/কমে। */
@Composable
private fun SpeedPanel(speed: Float, onSpeedChange: (Float) -> Unit) {
    Column(
        Modifier
            .padding(bottom = 4.dp)
            .width(280.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            IconButton(onClick = { onSpeedChange(speed - SPEED_STEP) }) {
                Icon(Icons.Filled.Remove, contentDescription = "Slower", tint = Color.White)
            }
            // মাঝের সংখ্যায় চাপলে সরাসরি normal speed (1.00)
            Text(
                text = formatSpeed(speed),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(80.dp)
                    .clickable { onSpeedChange(1f) }
                    .padding(vertical = 8.dp)
            )
            IconButton(onClick = { onSpeedChange(speed + SPEED_STEP) }) {
                Icon(Icons.Filled.Add, contentDescription = "Faster", tint = Color.White)
            }
        }
        ThinSlider(
            value = speed,
            valueRange = SPEED_MIN..SPEED_MAX,
            onValueChange = onSpeedChange,
            onValueChangeFinished = {},
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * পাতলা রেখা + বড় গোল ডটওয়ালা slider (seek bar ও speed দুটোতেই)।
 * ট্যাপ করলে সেখানে লাফ দেয়, টানলে সাথে সাথে চলে।
 */
@Composable
private fun ThinSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = Color.White.copy(alpha = 0.35f)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentRange by rememberUpdatedState(valueRange)

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        modifier
            .height(36.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val edge = 7.dp.toPx()
                    val usable = (size.width - 2 * edge).coerceAtLeast(1f)
                    val f = ((offset.x - edge) / usable).coerceIn(0f, 1f)
                    val range = currentRange
                    currentOnChange(range.start + f * (range.endInclusive - range.start))
                    currentOnFinished()
                }
            }
            .pointerInput(Unit) {
                val edge = 7.dp.toPx()
                fun valueAt(x: Float): Float {
                    val usable = (size.width - 2 * edge).coerceAtLeast(1f)
                    val f = ((x - edge) / usable).coerceIn(0f, 1f)
                    val range = currentRange
                    return range.start + f * (range.endInclusive - range.start)
                }
                detectHorizontalDragGestures(
                    onDragStart = { offset -> currentOnChange(valueAt(offset.x)) },
                    onDragEnd = { currentOnFinished() },
                    onDragCancel = { currentOnFinished() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentOnChange(valueAt(change.position.x))
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val dotRadius = 7.dp.toPx()
            val lineWidth = 2.dp.toPx()
            val centerY = size.height / 2f
            val startX = dotRadius
            val endX = size.width - dotRadius
            val dotX = startX + (endX - startX) * fraction

            drawLine(
                color = inactiveColor,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round
            )
            drawLine(
                color = activeColor,
                start = Offset(startX, centerY),
                end = Offset(dotX, centerY),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round
            )
            drawCircle(color = activeColor, radius = dotRadius, center = Offset(dotX, centerY))
        }
    }
}
