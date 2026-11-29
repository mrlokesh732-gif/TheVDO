package com.example.videoplayer.ui

import android.content.Context
import androidx.compose.runtime.compositionLocalOf

/**
 * অ্যাপ প্রথমবার চালুর সময় (সেকেন্ডে)। এর আগে যোগ হওয়া ভিডিওতে NEW দেখানো হবে না।
 * MainActivity এই মান দিয়ে কম্পোজিশন সাজায়; মান না দিলে কোনো ভিডিও NEW হবে না।
 */
val LocalFirstInstallSec = compositionLocalOf { Long.MAX_VALUE }

/** প্রথমবার ডাকলে এখনকার সময় সংরক্ষণ করে, পরের বার সেটাই ফেরত দেয়। */
fun loadFirstInstallSec(context: Context): Long {
    val prefs = context.getSharedPreferences("app_meta", Context.MODE_PRIVATE)
    val saved = prefs.getLong("first_launch_sec", -1L)
    if (saved > 0) return saved
    val now = System.currentTimeMillis() / 1000
    prefs.edit().putLong("first_launch_sec", now).apply()
    return now
}
