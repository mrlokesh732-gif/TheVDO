package com.example.videoplayer.data

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * ভিডিও portrait (true) না landscape (false), তা আগে থেকে মেপে ফোনে রাখে।
 * ফোল্ডারে ঢুকলেই সব ভিডিও ব্যাকগ্রাউন্ডে মাপা হয়, তাই player খোলার সময় অপেক্ষা করতে হয় না।
 * rotation ধরা হয় (ফোনে তোলা portrait ভিডিও সাধারণত 90° ঘোরানো থাকে)।
 */
class VideoShapeCache(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("video_shape", Context.MODE_PRIVATE)
    private val memory = ConcurrentHashMap<String, Boolean>()

    // এই চালুর সময়ে মাপা যায়নি এমন ভিডিও (নষ্ট ফাইল): বারবার চেষ্টা হয় না; ডিস্কে সেভ হয় না
    private val unmeasurable = ConcurrentHashMap.newKeySet<String>()

    // এখন মাপা চলছে এমন ভিডিও: একই ভিডিও দুই prefetch-এ একসাথে মাপা হয় না
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    // ফাইল বদলালে (সাইজ আলাদা হলে) আবার মাপা হয়
    private fun keyOf(item: VideoItem) = "${item.id}_${item.sizeBytes}"

    /** জানা থাকলে true = portrait, false = landscape; না জানা থাকলে null। */
    fun get(item: VideoItem): Boolean? {
        val key = keyOf(item)
        memory[key]?.let { return it }
        return when (prefs.getString(key, null)) {
            "p" -> true.also { memory[key] = true }
            "l" -> false.also { memory[key] = false }
            else -> null
        }
    }

    /** একটি ভিডিও এখনই মাপে (ব্লকিং; IO থ্রেডে ডাকতে হবে) এবং সংরক্ষণ করে। */
    fun measure(item: VideoItem): Boolean? {
        val result = measureNow(item) ?: return null
        memory[keyOf(item)] = result
        prefs.edit().putString(keyOf(item), if (result) "p" else "l").apply()
        return result
    }

    /** তালিকার না-মাপা ভিডিওগুলো একসাথে কয়েকটি করে মাপে। */
    suspend fun prefetch(items: List<VideoItem>) {
        val missing = items.filter { item ->
            val key = keyOf(item)
            get(item) == null && key !in unmeasurable && inFlight.add(key)
        }
        if (missing.isEmpty()) return

        val done = java.util.concurrent.ConcurrentLinkedQueue<Pair<VideoItem, Boolean>>()
        try {
            coroutineScope {
                // ব্যাকগ্রাউন্ড কাজ, তাড়া নেই: একসাথে ২টি (ব্যাটারি ও গরম কম)
                val limit = Semaphore(2)
                missing.map { item ->
                    async(Dispatchers.IO) {
                        limit.withPermit {
                            val portrait = measureNow(item)
                            if (portrait != null) {
                                memory[keyOf(item)] = portrait
                                done.add(item to portrait)
                            } else {
                                unmeasurable.add(keyOf(item))
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            // শেষ হোক বা বাতিল: যা মাপা হয়েছে একবারে সেভ, আর in-flight তালিকা পরিষ্কার
            if (done.isNotEmpty()) {
                val editor = prefs.edit()
                done.forEach { (item, portrait) ->
                    editor.putString(keyOf(item), if (portrait) "p" else "l")
                }
                editor.apply()
            }
            missing.forEach { inFlight.remove(keyOf(it)) }
        }
    }

    private fun measureNow(item: VideoItem): Boolean? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, item.uri)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (w <= 0 || h <= 0) {
                null
            } else {
                val swapped = rotation == 90 || rotation == 270
                val shownWidth = if (swapped) h else w
                val shownHeight = if (swapped) w else h
                shownWidth <= shownHeight
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // উপেক্ষা
            }
        }
    }
}
