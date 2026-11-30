package com.example.videoplayer.data

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long
)

/** Rename/Delete-এর ফলাফল। */
sealed interface OpResult {
    /** কাজ শেষ। */
    object Done : OpResult

    /** সিস্টেমের অনুমতি-ডায়ালগ লাগবে। retryAfter = অনুমতির পরে একই কাজ আবার চালাতে হবে। */
    class NeedsPermission(val sender: IntentSender, val retryAfter: Boolean) : OpResult

    class Failed(val message: String) : OpResult
}

object VideoRepository {

    // সর্বশেষ পড়া তালিকা: Activity নতুন করে তৈরি হলে খালি স্ক্রিন না দেখিয়ে সাথে সাথে দেখানো যায়
    @Volatile
    private var cached: List<VideoItem>? = null

    fun cachedVideos(): List<VideoItem> = cached ?: emptyList()

    fun clearCache() {
        cached = null
    }

    /**
     * ফোনের সব লোকাল ভিডিও MediaStore থেকে পড়ে (ব্যাকগ্রাউন্ড থ্রেডে ডাকতে হবে)।
     * checkActive মাঝে মাঝে ডাকা হয়; সেখানে ensureActive() দিলে পুরনো পড়া বাতিল হয়।
     * path এখানে পড়া হয় না (প্রতি সারিতে লম্বা string); Details খুললে pathOf() দিয়ে আনা হয়।
     */
    @Suppress("DEPRECATION")
    fun loadVideos(context: Context, checkActive: () -> Unit = {}): List<VideoItem> {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED
        )
        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"
        val result = ArrayList<VideoItem>()
        // একই ফোল্ডারের নাম বারবার আলাদা String না বানিয়ে একটিই ব্যবহার
        val folderPool = HashMap<String, String>()

        context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val folderCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

            result.ensureCapacity(cursor.count)
            var n = 0
            while (cursor.moveToNext()) {
                if ((n++ and 511) == 511) checkActive()
                val id = cursor.getLong(idCol)
                val folderName = cursor.getString(folderCol) ?: "Other"
                result += VideoItem(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = cursor.getString(nameCol) ?: "Unknown",
                    folder = folderPool.getOrPut(folderName) { folderName },
                    durationMs = cursor.getLong(durationCol),
                    sizeBytes = cursor.getLong(sizeCol),
                    width = cursor.getInt(widthCol),
                    height = cursor.getInt(heightCol),
                    dateAddedSec = cursor.getLong(dateCol)
                )
            }
        }
        cached = result
        return result
    }

    /** একটি ভিডিওর ফাইল path (Details-এর জন্য)। না পেলে খালি string। ব্যাকগ্রাউন্ড থ্রেডে ডাকতে হবে। */
    @Suppress("DEPRECATION")
    fun pathOf(context: Context, uri: Uri): String = try {
        context.contentResolver.query(
            uri, arrayOf(MediaStore.Video.Media.DATA), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" } ?: ""
    } catch (e: Exception) {
        ""
    }

    /** ভিডিওর নাম বদলায় (এক্সটেনশনসহ পুরো নাম দিতে হবে)। */
    fun rename(context: Context, item: VideoItem, newName: String): OpResult {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
        }
        return try {
            val rows = context.contentResolver.update(item.uri, values, null, null)
            if (rows > 0) OpResult.Done else OpResult.Failed("Rename failed")
        } catch (e: SecurityException) {
            val sender = userActionSender(context, item.uri, e, delete = false)
            if (sender != null) {
                OpResult.NeedsPermission(sender, retryAfter = true)
            } else {
                OpResult.Failed("Permission denied")
            }
        } catch (e: Exception) {
            OpResult.Failed(e.message ?: "Rename failed")
        }
    }

    /** ভিডিও ফাইল মুছে ফেলে। */
    fun delete(context: Context, item: VideoItem): OpResult {
        return try {
            val rows = context.contentResolver.delete(item.uri, null, null)
            if (rows > 0) OpResult.Done else OpResult.Failed("Delete failed")
        } catch (e: SecurityException) {
            val sender = userActionSender(context, item.uri, e, delete = true)
            if (sender != null) {
                // Android 11+: সিস্টেম নিজেই মুছে দেয়; Android 10: অনুমতির পরে আবার চালাতে হয়
                OpResult.NeedsPermission(sender, retryAfter = Build.VERSION.SDK_INT < 30)
            } else {
                OpResult.Failed("Permission denied")
            }
        } catch (e: Exception) {
            OpResult.Failed(e.message ?: "Delete failed")
        }
    }

    /** অন্য অ্যাপের ফাইলে বদল/মোছার জন্য ব্যবহারকারীর কাছে সিস্টেম-ডায়ালগ খোলার IntentSender। */
    private fun userActionSender(
        context: Context,
        uri: Uri,
        e: SecurityException,
        delete: Boolean
    ): IntentSender? {
        val resolver = context.contentResolver
        return when {
            Build.VERSION.SDK_INT >= 30 -> {
                val pending = if (delete) {
                    MediaStore.createDeleteRequest(resolver, listOf(uri))
                } else {
                    MediaStore.createWriteRequest(resolver, listOf(uri))
                }
                pending.intentSender
            }
            Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException ->
                e.userAction.actionIntent.intentSender
            else -> null
        }
    }
}
