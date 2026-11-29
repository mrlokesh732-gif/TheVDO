package com.example.videoplayer.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.videoplayer.data.ResumeStore
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L
private const val CONTROLS_HIDE_DELAY_MS = 3_000L

private val SPEEDS = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)

private val RESIZE_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Fill",
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom"
)

@Composable
fun PlayerScreen(videoUri: Uri, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val window = activity?.window
    val lifecycleOwner = LocalLifecycleOwner.current
    val resumeStore = remember { ResumeStore(context) }
    val key = videoUri.toString()

    // ---------- Player ----------
    val exoPlayer = remember(key) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            seekTo(resumeStore.get(key)) // আগের জায়গা থেকে শুরু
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
    var speedIndex by remember { mutableIntStateOf(1) }
    var resizeIndex by remember { mutableIntStateOf(0) }
    var indicator by remember { mutableStateOf<String?>(null) }

    // ---------- Brightness & volume ----------
    var brightness by remember {
        mutableFloatStateOf((window?.attributes?.screenBrightness ?: -1f).takeIf { it >= 0f } ?: 0.5f)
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
        exoPlayer.seekTo(target)
        poke()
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
        }
        exoPlayer.addListener(listener)
        onDispose {
            resumeStore.save(key, exoPlayer.currentPosition, exoPlayer.duration)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // অ্যাপ ব্যাকগ্রাউন্ডে গেলে পজ ও পজিশন সেভ
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
                resumeStore.save(key, exoPlayer.currentPosition, exoPlayer.duration)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Seek bar আপডেট
    LaunchedEffect(exoPlayer) {
        while (true) {
            if (!seeking) position = exoPlayer.currentPosition
            duration = exoPlayer.duration.coerceAtLeast(0L)
            delay(250)
        }
    }

    // ৩ সেকেন্ড পর কন্ট্রোল নিজে থেকে লুকানো (চালু থাকলে)
    LaunchedEffect(controlsVisible, isPlaying, interactionTick) {
        if (controlsVisible && isPlaying) {
            delay(CONTROLS_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    // Indicator (Brightness/Volume/Seek) কিছুক্ষণ পর মুছে যাবে
    LaunchedEffect(indicator) {
        if (indicator != null) {
            delay(900)
            indicator = null
        }
    }

    // Fullscreen + landscape; স্ক্রিন ছাড়লে আগের অবস্থায় ফেরত
    DisposableEffect(Unit) {
        val originalOrientation = activity?.requestedOrientation
        val insetsController = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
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

    BackHandler(onBack = onBack)

    // ---------- UI ----------
    Box(Modifier.fillMaxSize().background(Color.Black)) {

        // ভিডিও
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    player = exoPlayer
                }
            },
            update = { view -> view.resizeMode = RESIZE_MODES[resizeIndex].first }
        )

        // Gesture layer: বাঁ পাশ = brightness + double tap back, ডান পাশ = volume + double tap forward
        Row(Modifier.fillMaxSize()) {
            GestureZone(
                locked = locked,
                onTap = { if (controlsVisible) controlsVisible = false else poke() },
                onDoubleTap = {
                    seekBy(-SEEK_STEP_MS)
                    indicator = "-10s"
                },
                onVerticalDrag = { fraction -> applyBrightness(fraction) }
            )
            GestureZone(
                locked = locked,
                onTap = { if (controlsVisible) controlsVisible = false else poke() },
                onDoubleTap = {
                    seekBy(SEEK_STEP_MS)
                    indicator = "+10s"
                },
                onVerticalDrag = { fraction -> applyVolume(fraction) }
            )
        }

        // Gesture indicator (Brightness 40%, Volume 70% ইত্যাদি)
        indicator?.let { text ->
            Text(
                text = text,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // Controls overlay
        AnimatedVisibility(
            visible = controlsVisible && !locked,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ControlsOverlay(
                title = title,
                isPlaying = isPlaying,
                position = position,
                duration = duration,
                speedLabel = "${SPEEDS[speedIndex]}x",
                resizeLabel = RESIZE_MODES[resizeIndex].second,
                onBack = onBack,
                onPlayPause = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    poke()
                },
                onSeekBack = { seekBy(-SEEK_STEP_MS) },
                onSeekForward = { seekBy(SEEK_STEP_MS) },
                onSeek = { value ->
                    seeking = true
                    position = value.toLong()
                    poke()
                },
                onSeekFinished = {
                    exoPlayer.seekTo(position)
                    seeking = false
                    poke()
                },
                onSpeedClick = {
                    speedIndex = (speedIndex + 1) % SPEEDS.size
                    exoPlayer.setPlaybackSpeed(SPEEDS[speedIndex])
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

        // Lock অবস্থায় শুধু unlock বাটন দেখাবে
        AnimatedVisibility(
            visible = controlsVisible && locked,
            modifier = Modifier.align(Alignment.CenterStart).padding(16.dp),
            enter = fadeIn(),
            exit = fadeOut()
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

/**
 * স্ক্রিনের অর্ধেক অংশের touch হ্যান্ডলার।
 * Tap = কন্ট্রোল দেখানো/লুকানো, Double tap = seek, Vertical drag = brightness/volume।
 */
@Composable
private fun RowScope.GestureZone(
    locked: Boolean,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onVerticalDrag: (Float) -> Unit
) {
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { if (!locked) onDoubleTap() }
                )
            }
            .pointerInput(locked) {
                if (!locked) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            // উপরে টানলে বাড়বে, নিচে টানলে কমবে
                            onVerticalDrag(-dragAmount / size.height)
                        }
                    )
                }
            }
    )
}

@Composable
private fun ControlsOverlay(
    title: String,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    speedLabel: String,
    resizeLabel: String,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onSpeedClick: () -> Unit,
    onResizeClick: () -> Unit,
    onLockClick: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {

        // Top bar
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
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

        // Center controls
        Row(
            Modifier.align(Alignment.Center),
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
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(64.dp)
                )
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

        // Bottom seek bar
        val safeMax = maxOf(duration, 1L)
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(formatTime(position), color = Color.White)
            Slider(
                value = position.coerceIn(0L, safeMax).toFloat(),
                onValueChange = onSeek,
                onValueChangeFinished = onSeekFinished,
                valueRange = 0f..safeMax.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            Text(formatTime(duration), color = Color.White)
        }
    }
}
