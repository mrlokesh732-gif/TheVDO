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

/** প্রথমবারের Setup popup আগে দেখানো হয়েছে কি না। */
fun isSetupDone(context: Context): Boolean =
    context.getSharedPreferences("app_meta", Context.MODE_PRIVATE).getBoolean("setup_done", false)

/** Continue চাপার পরে ডাকা হয়; এরপর popup আর দেখা যায় না। */
fun markSetupDone(context: Context) {
    context.getSharedPreferences("app_meta", Context.MODE_PRIVATE)
        .edit().putBoolean("setup_done", true).apply()
}
