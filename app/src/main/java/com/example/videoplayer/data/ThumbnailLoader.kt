package com.example.videoplayer.data

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * থাম্বনেইল লোডার (Coil ছাড়া)।
 *
 * - মেমোরি LRU ক্যাশ: বাইট-ভিত্তিক সীমা (heap-এর ১/১২, সর্বোচ্চ ৩২ MB)।
 * - একই ভিডিওর একসাথে একাধিক অনুরোধ হলে ডিকোড একবারই হয় (in-flight de-dup)।
 * - একসাথে সীমিত সংখ্যক ডিকোড (Semaphore); অপেক্ষারত অনুরোধ স্ক্রলে বাদ পড়লে ডিকোড শুরুই হয় না।
 * - কেউ আর অপেক্ষা না করলে চলমান ডিকোড CancellationSignal দিয়ে থামানো হয় (Android 10+)।
 * - নষ্ট/অনুপস্থিত ফাইল কিছুক্ষণ মনে রাখা হয়, বারবার চেষ্টা হয় না।
 * - OutOfMemoryError ধরা হয়: ক্যাশ ছোট করে null ফেরত দেয়, অ্যাপ ক্র্যাশ করে না।
 * - সব কাজ ব্যাকগ্রাউন্ডে; main thread-এ শুধু ক্যাশ থেকে পড়া হয়।
 */
object ThumbnailLoader {

    // দেখানোর সাইজ আগের মতোই (320×180); Crop করে দেখানো হয়
    private const val THUMB_W = 320
    private const val THUMB_H = 180
    private const val FAIL_TTL_MS = 5 * 60 * 1000L

    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    // ব্যর্থ ভিডিও: key -> ব্যর্থ হওয়ার সময়
    private val failed = LruCache<String, Long>(512)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(if (Build.VERSION.SDK_INT >= 29) 4 else 2)

    // Battery Saver চালু থাকলে একবারে একটিই ডিকোড
    private val saverPermits = Semaphore(1)

    private class Request(val job: Deferred<Bitmap?>, val signal: CancellationSignal) {
        var waiters = 0
    }

    private val lock = Any()
    private val inFlight = HashMap<String, Request>()
    private val callbacksRegistered = AtomicBoolean(false)

    private fun cacheBytes(): Int {
        val heap = Runtime.getRuntime().maxMemory()
        return minOf(heap / 12, 32L * 1024 * 1024).toInt().coerceAtLeast(4 * 1024 * 1024)
    }

    /** ক্যাশে থাকলে সাথে সাথে ফেরত দেয় (main thread-এ নিরাপদ, কোনো ডিকোড নেই)। */
    fun peek(uri: Uri): Bitmap? = cache.get(uri.toString())

    /**
     * থাম্বনেইল দেয়। ক্যাশে না থাকলে ব্যাকগ্রাউন্ডে ডিকোড করে।
     * কলার cancel হলে (সারি স্ক্রিন থেকে সরে গেলে) অপেক্ষা বাতিল হয়।
     * লোড না হলে null।
     */
    suspend fun load(context: Context, uri: Uri): Bitmap? {
        val key = uri.toString()
        cache.get(key)?.let { return it }
        if (recentlyFailed(key)) return null

        ensureCallbacks(context.applicationContext)

        val request = synchronized(lock) {
            val r = inFlight.getOrPut(key) { newRequest(context.applicationContext, uri, key) }
            r.waiters++
            r
        }
        try {
            return request.job.await()
        } finally {
            synchronized(lock) {
                request.waiters--
                // কেউ আর অপেক্ষা করছে না: অপ্রয়োজনীয় ডিকোড বন্ধ
                if (request.waiters == 0 && request.job.isActive) {
                    request.signal.cancel()
                    request.job.cancel()
                    if (inFlight[key] === request) inFlight.remove(key)
                }
            }
        }
    }

    private fun newRequest(appContext: Context, uri: Uri, key: String): Request {
        val signal = CancellationSignal()
        val job = scope.async(start = CoroutineStart.LAZY) {
            val gate = if (PowerMode.saver) saverPermits else permits
            gate.withPermit { decode(appContext, uri, key, signal) }
        }
        val request = Request(job, signal)
        job.invokeOnCompletion {
            synchronized(lock) {
                if (inFlight[key] === request) inFlight.remove(key)
            }
        }
        job.start()
        return request
    }

    private fun decode(context: Context, uri: Uri, key: String, signal: CancellationSignal): Bitmap? {
        if (signal.isCanceled) return null
        return try {
            val bitmap = if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(THUMB_W, THUMB_H), signal)
            } else {
                frameWithRetriever(context, uri, signal)
            }
            if (bitmap != null) {
                cache.put(key, bitmap)
            } else if (!signal.isCanceled) {
                markFailed(key)
            }
            bitmap
        } catch (e: OperationCanceledException) {
            null // বাতিল: ব্যর্থ ধরা হয় না
        } catch (e: OutOfMemoryError) {
            // মেমোরি কম: ক্যাশ অর্ধেক করে ছাড়া হয়; ব্যর্থ ধরা হয় না (পরে আবার চেষ্টা হবে)
            cache.trimToSize(cache.size() / 2)
            null
        } catch (e: Exception) {
            markFailed(key) // নষ্ট, মুছে ফেলা বা পড়া যায় না এমন ফাইল
            null
        }
    }

    /** Android 9 ও আগের জন্য: প্রথম ফ্রেম নিয়ে ছোট করা। retriever সবসময় release হয়। */
    private fun frameWithRetriever(context: Context, uri: Uri, signal: CancellationSignal): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (signal.isCanceled) return null

            if (Build.VERSION.SDK_INT >= 27) {
                // ঘোরানো ভিডিওর (90/270°) জন্য প্রস্থ-উচ্চতা অদলবদল
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val (fw, fh) = if (rot == 90 || rot == 270) h to w else w to h
                val fit = fitWithin(fw, fh)
                if (fit != null) {
                    return retriever.getScaledFrameAtTime(
                        0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, fit.first, fit.second
                    )
                }
            }

            val full = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val fit = fitWithin(full.width, full.height) ?: return full
            val scaled = Bitmap.createScaledBitmap(full, fit.first, fit.second, true)
            if (scaled !== full) full.recycle() // বড় ফ্রেমের মেমোরি সাথে সাথে ছাড়া
            return scaled
        } finally {
            retriever.release()
        }
    }

    /** (w,h) কে 320×180 বাক্সের ভিতরে অনুপাত ঠিক রেখে আনে; বড় করা হয় না। মাপ অজানা হলে null। */
    internal fun fitWithin(w: Int, h: Int): Pair<Int, Int>? {
        if (w <= 0 || h <= 0) return null
        val scale = minOf(THUMB_W.toFloat() / w, THUMB_H.toFloat() / h, 1f)
        return maxOf((w * scale).toInt(), 1) to maxOf((h * scale).toInt(), 1)
    }

    private fun recentlyFailed(key: String): Boolean {
        val at = failed.get(key) ?: return false
        if (System.currentTimeMillis() - at < FAIL_TTL_MS) return true
        failed.remove(key)
        return false
    }

    private fun markFailed(key: String) {
        failed.put(key, System.currentTimeMillis())
    }

    /** সিস্টেমে মেমোরি কমলে ক্যাশ ছোট করা হয়। */
    private fun ensureCallbacks(appContext: Context) {
        if (!callbacksRegistered.compareAndSet(false, true)) return
        appContext.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                when {
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> cache.evictAll()
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> cache.trimToSize(cache.maxSize() / 2)
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) {}

            override fun onLowMemory() {
                cache.evictAll()
            }
        })
    }
}
