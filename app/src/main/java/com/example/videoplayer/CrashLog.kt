package com.example.videoplayer

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * ক্র্যাশ হলে শেষ ত্রুটির বিবরণ ফোনেই ফাইলে সংরক্ষণ করে।
 * পরের বার অ্যাপ খুললে Settings-এ দেখা যাবে, যাতে PC ছাড়াই কারণ জানা যায়।
 */
object CrashLog {

    private const val FILE_NAME = "last_crash.txt"

    /** MainActivity শুরুতে একবার ডাকবে। */
    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                File(appContext.filesDir, FILE_NAME).writeText(writer.toString())
            } catch (_: Throwable) {
                // ফাইল লেখা না গেলেও আসল ক্র্যাশ আটকানো যাবে না
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** শেষ ক্র্যাশের লেখা; কোনো ক্র্যাশ না হলে null। */
    fun read(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }
}
