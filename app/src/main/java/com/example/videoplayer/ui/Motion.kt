package com.example.videoplayer.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import com.example.videoplayer.data.PowerMode

/**
 * অ্যাপের সব animation-এ একই নরম easing (শুরু ও শেষে ধীর), যাতে একই রকম smooth লাগে।
 * Battery Saver চালু থাকলে সময় ০: animation ছাড়াই সাথে সাথে বদলায় (কম রেন্ডারিং)।
 */
fun <T> smoothTween(durationMs: Int = 300, delayMs: Int = 0): TweenSpec<T> =
    if (PowerMode.saver) {
        tween(durationMillis = 0)
    } else {
        tween(durationMillis = durationMs, delayMillis = delayMs, easing = FastOutSlowInEasing)
    }
