package com.example.videoplayer.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * অ্যাপের নিজস্ব Battery Saver-এর পছন্দ (Android-এর সিস্টেম Battery Saver নয়)।
 * enabled = হাতে চালু; auto = ব্যাটারি threshold-এ নামলে নিজে চালু;
 * autoRestore = ব্যাটারি ফিরলে বা চার্জে দিলে নিজে বন্ধ।
 */
data class BatterySaverSettings(
    val enabled: Boolean = false,
    val auto: Boolean = false,
    val threshold: Int = DEFAULT_THRESHOLD,
    val autoRestore: Boolean = true
) {
    companion object {
        const val DEFAULT_THRESHOLD = 40
        const val MIN_THRESHOLD = 10
        const val MAX_THRESHOLD = 80
    }
}

class BatterySaverStore(context: Context) {

    private val prefs = context.getSharedPreferences("battery_saver", Context.MODE_PRIVATE)

    fun load(): BatterySaverSettings = BatterySaverSettings(
        enabled = prefs.getBoolean("enabled", false),
        auto = prefs.getBoolean("auto", false),
        threshold = prefs.getInt("threshold", BatterySaverSettings.DEFAULT_THRESHOLD)
            .coerceIn(BatterySaverSettings.MIN_THRESHOLD, BatterySaverSettings.MAX_THRESHOLD),
        autoRestore = prefs.getBoolean("auto_restore", true)
    )

    fun save(settings: BatterySaverSettings) {
        prefs.edit()
            .putBoolean("enabled", settings.enabled)
            .putBoolean("auto", settings.auto)
            .putInt("threshold", settings.threshold)
            .putBoolean("auto_restore", settings.autoRestore)
            .apply()
    }
}

/**
 * Battery Saver এখন কার্যকর কিনা (হাতে চালু বা অটো)।
 * Compose state, তাই animation ইত্যাদি পড়লে নিজে নতুন করে আঁকে; অন্য থ্রেড থেকেও পড়া যায়।
 */
object PowerMode {
    var saver by mutableStateOf(false)
}
