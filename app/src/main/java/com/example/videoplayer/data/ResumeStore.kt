package com.example.videoplayer.data

import android.content.Context

enum class PlayStatus { UNWATCHED, IN_PROGRESS, WATCHED }

/** একটি ভিডিওর দেখার অবস্থা: কতটুকু দেখা হয়েছে, শেষ করা হয়েছে কিনা, কখন শেষ চালানো হয়েছে। */
data class PlaybackInfo(
    val positionMs: Long,
    val watched: Boolean,
    val lastPlayedMs: Long
) {
    /** খোলা হলেই (lastPlayedMs > 0) এটি "চলছে" হিসেবে গণ্য হবে। */
    val status: PlayStatus
        get() = when {
            watched -> PlayStatus.WATCHED
            positionMs > 0 || lastPlayedMs > 0 -> PlayStatus.IN_PROGRESS
            else -> PlayStatus.UNWATCHED
        }
}

/**
 * প্রতিটি ভিডিওর শেষ দেখার জায়গা ও অবস্থা সেভ রাখে।
 * শেষের কাছাকাছি (৫ সেকেন্ডের মধ্যে) গেলে ভিডিও Watched হিসেবে চিহ্নিত হয়।
 */
class ResumeStore(context: Context) {

    private val prefs = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE)

    fun get(key: String): Long = prefs.getLong("pos_$key", 0L)

    fun info(key: String): PlaybackInfo = PlaybackInfo(
        positionMs = get(key),
        watched = prefs.getBoolean("done_$key", false),
        lastPlayedMs = prefs.getLong("last_$key", 0L)
    )

    /** ভিডিওতে ক্লিক করে প্লেয়ার খুললেই "দেখা হয়েছে" ধরা হয়; সময় না গেলেও। */
    fun markOpened(key: String) {
        prefs.edit().putLong("last_$key", System.currentTimeMillis()).apply()
    }

    /** ভিডিও পুরো দেখা শেষ (যেমন অটো-নেক্সটের সময়): Watched, পজিশন শূন্য। */
    fun markWatched(key: String) {
        prefs.edit()
            .putLong("pos_$key", 0L)
            .putBoolean("done_$key", true)
            .putLong("last_$key", System.currentTimeMillis())
            .apply()
    }

    /** ভিডিও মুছে ফেলা হলে তার সংরক্ষিত অবস্থা পরিষ্কার করে। */
    fun clear(key: String) {
        prefs.edit()
            .remove("pos_$key")
            .remove("done_$key")
            .remove("last_$key")
            .apply()
    }

    /**
     * touchLast = false হলে "শেষ চালানোর সময়" বদলায় না (চলার মাঝে নিয়মিত সেভের জন্য)।
     * যে মান আগের মতোই, তা আবার লেখা হয় না — ডিস্কে লেখা কমে, সংরক্ষিত তথ্য একই থাকে।
     */
    fun save(key: String, positionMs: Long, durationMs: Long, touchLast: Boolean = true) {
        val nearEnd = durationMs > 0 && positionMs > durationMs - END_THRESHOLD_MS
        val newPos = if (nearEnd || positionMs <= 0) 0L else positionMs
        val newDone = prefs.getBoolean("done_$key", false) || nearEnd

        val editor = prefs.edit()
        var changed = false
        if (prefs.getLong("pos_$key", 0L) != newPos) {
            editor.putLong("pos_$key", newPos)
            changed = true
        }
        if (prefs.getBoolean("done_$key", false) != newDone) {
            editor.putBoolean("done_$key", newDone)
            changed = true
        }
        if (touchLast && positionMs > 0) {
            editor.putLong("last_$key", System.currentTimeMillis())
            changed = true
        }
        if (changed) editor.apply()
    }

    private companion object {
        const val END_THRESHOLD_MS = 5_000L
    }
}
