package com.example.videoplayer.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

/** অ্যাপের সব animation-এ একই নরম easing (শুরু ও শেষে ধীর), যাতে একই রকম smooth লাগে। */
fun <T> smoothTween(durationMs: Int = 300, delayMs: Int = 0): TweenSpec<T> =
    tween(durationMillis = durationMs, delayMillis = delayMs, easing = FastOutSlowInEasing)
