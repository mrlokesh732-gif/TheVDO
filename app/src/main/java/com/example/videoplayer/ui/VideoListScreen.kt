package com.example.videoplayer.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoplayer.data.PlayStatus
import com.example.videoplayer.data.PlaybackInfo
import com.example.videoplayer.data.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** একটি ফোল্ডারের সারসংক্ষেপ। unplayedCount = যেগুলো এখনো চালানো হয়নি (লাল সংখ্যা)। */
data class FolderSummary(
    val name: String,
    val count: Int,
    val totalBytes: Long,
    val totalDurationMs: Long,
    val newestDateSec: Long,
    val maxHeight: Int,
    val lastPlayedMs: Long,
    val unplayedCount: Int
)

private val ThumbBackground = Color(0xFF3A3F47)

// ---------- Folder ----------

@Composable
fun FolderListItem(
    folder: FolderSummary,
    highlight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FolderIcon(count = folder.unplayedCount, highlight = highlight)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = folder.name,
                color = folderTitleColor(highlight),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${folder.count} media files",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                InfoChip(formatSize(folder.totalBytes))
            }
        }
    }
}

@Composable
fun FolderGridCard(
    folder: FolderSummary,
    highlight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FolderIcon(count = folder.unplayedCount, highlight = highlight)
        Spacer(Modifier.height(6.dp))
        Text(
            text = folder.name,
            color = folderTitleColor(highlight),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = "${folder.count} media files",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** শেষ চালানো ভিডিওর ফোল্ডারের নাম/আইকন accent রঙে; রং ধীরে ধীরে বদলায়। */
@Composable
private fun folderTitleColor(highlight: Boolean): Color {
    val target = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    return animateColorAsState(target, smoothTween(300), label = "folderTitle").value
}

/** ফোল্ডার আইকন। count শূন্য হলে লাল সার্কেল দেখায় না। */
@Composable
private fun FolderIcon(count: Int, highlight: Boolean) {
    val iconTarget = if (highlight) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }
    val iconTint = animateColorAsState(iconTarget, smoothTween(300), label = "folderIcon").value

    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(60.dp)
        )
        // accent রঙ (primary) — ব্যাজের লেখা onPrimary রঙে, যাতে সব থিমে পড়া যায়
        AnimatedContent(
            targetState = count,
            modifier = Modifier.align(Alignment.TopEnd),
            transitionSpec = { fadeIn(smoothTween(200)) togetherWith fadeOut(smoothTween(150)) },
            label = "badge"
        ) { c ->
            if (c > 0) {
                Text(
                    text = c.toString(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

// ---------- Video ----------

/** শেষ চালানো ভিডিওর নাম accent রঙে, পুরো দেখা ভিডিওর নাম হালকা ধূসর। */
@Composable
private fun videoTitleColor(isLast: Boolean, watched: Boolean): Color {
    val target = when {
        isLast -> MaterialTheme.colorScheme.primary
        watched -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    return animateColorAsState(target, smoothTween(300), label = "videoTitle").value
}

@Composable
fun VideoListItem(
    item: VideoItem,
    info: PlaybackInfo,
    isLast: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumbnail(item = item, info = info, modifier = Modifier.size(width = 128.dp, height = 72.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = videoTitleColor(isLast, info.status == PlayStatus.WATCHED),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            VideoChips(item = item, compact = false)
        }
        VideoMoreMenu(
            onRename = onRename,
            onDetails = onDetails,
            onDelete = onDelete,
            buttonSize = 48.dp
        )
    }
}

@Composable
fun VideoGridCard(
    item: VideoItem,
    info: PlaybackInfo,
    isLast: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Thumbnail(
            item = item,
            info = info,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = item.name,
                color = videoTitleColor(isLast, info.status == PlayStatus.WATCHED),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            VideoMoreMenu(
                onRename = onRename,
                onDetails = onDetails,
                onDelete = onDelete,
                buttonSize = 32.dp
            )
        }
        Spacer(Modifier.height(4.dp))
        VideoChips(item = item, compact = true)
    }
}

/** ⋮ বাটন: চাপলে Rename, Details, Delete মেনু খোলে। */
@Composable
private fun VideoMoreMenu(
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    buttonSize: androidx.compose.ui.unit.Dp
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(buttonSize)) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "More options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    open = false
                    onRename()
                }
            )
            DropdownMenuItem(
                text = { Text("Details") },
                leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                onClick = {
                    open = false
                    onDetails()
                }
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}

@Composable
private fun VideoChips(item: VideoItem, compact: Boolean) {
    // টেক্সট প্রতি recomposition-এ নতুন করে না বানিয়ে মনে রাখা হয়
    val sizeText = remember(item.sizeBytes) { formatSize(item.sizeBytes) }
    val dateText = remember(item.dateAddedSec, compact) {
        if (compact) "" else formatShortDate(item.dateAddedSec)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.height > 0) InfoChip("${item.height}p")
        InfoChip(sizeText)
        if (!compact) InfoChip(dateText)
    }
}

@Composable
private fun Thumbnail(item: VideoItem, info: PlaybackInfo, modifier: Modifier) {
    val context = LocalContext.current
    val style = LocalAppStyle.current
    // NEW: অ্যাপ প্রথম চালুর পরে যোগ হওয়া এবং একবারও না চালানো ভিডিও
    val installSec = LocalFirstInstallSec.current
    val isNew = item.dateAddedSec > installSec &&
        info.lastPlayedMs == 0L &&
        info.status == PlayStatus.UNWATCHED

    val shape = remember(style.cornerDp) { RoundedCornerShape(style.cornerDp.dp) }
    val durationText = remember(item.durationMs) { formatTime(item.durationMs) }

    Box(
        modifier
            .clip(shape)
            .background(ThumbBackground)
    ) {
        ThumbImage(uri = item.uri, modifier = Modifier.fillMaxSize())

        if (isNew) {
            Text(
                text = "NEW",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        AnimatedVisibility(
            visible = info.status == PlayStatus.WATCHED,
            modifier = Modifier.align(Alignment.TopEnd),
            enter = fadeIn(smoothTween(250)) + scaleIn(smoothTween(250)),
            exit = fadeOut(smoothTween(150)) + scaleOut(smoothTween(150))
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Watched",
                tint = Color.White,
                modifier = Modifier
                    .padding(4.dp)
                    .size(18.dp)
            )
        }

        Text(
            text = durationText,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )

        if (info.status == PlayStatus.IN_PROGRESS && item.durationMs > 0) {
            val target = (info.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f)
            val fraction = animateFloatAsState(target, smoothTween(400), label = "progress")
            val barColor = MaterialTheme.colorScheme.primary
            // fraction শুধু draw ধাপে পড়া হয়, তাই animation-এ প্রতি ফ্রেমে recomposition হয় না
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .drawBehind {
                        drawRect(
                            color = barColor,
                            size = androidx.compose.ui.geometry.Size(size.width * fraction.value, size.height)
                        )
                    }
            )
        }
    }
}

// ---------- Shared small pieces ----------

@Composable
fun InfoChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            // থিম অনুযায়ী রঙ: হালকা থিমে হালকা ব্যাকগ্রাউন্ড, তাই লেখা পড়া যায়
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/** স্টোরেজ পারমিশন না থাকলে এই স্ক্রিন দেখানো হয়। */
@Composable
fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Permission is needed to find the videos on your phone.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequest) {
            Text("Grant permission")
        }
    }
}

// ---------- Helpers ----------

/**
 * থাম্বনেইল মেমোরিতে রাখা হয়। একবার লোড হলে ফোল্ডার আবার খুললে সাথে সাথে দেখায়।
 * সাইজ সীমা: ডিভাইসের মেমোরির প্রায় ১/৮ অংশ।
 */
private object ThumbCache {
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, value: ImageBitmap) {
        cache.put(key, value)
    }
}

/**
 * ভিডিওর প্রথম ফ্রেম থেকে ছোট থাম্বনেইল।
 * Android 10+ এ সিস্টেমের দ্রুত থাম্বনেইল ব্যবহার হয়; পুরোনোতে ফ্রেম তোলা হয়।
 */
private fun loadThumb(context: Context, uri: Uri): ImageBitmap? = try {
    val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
        context.contentResolver.loadThumbnail(uri, Size(320, 180), null)
    } else {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } finally {
            retriever.release()
        }
    }
    bitmap?.asImageBitmap()
} catch (e: Exception) {
    null
}

/** থাম্বনেইল পটভূমিতে লোড হয়; লোড না হওয়া পর্যন্ত Thumbnail-এর কালো পটভূমি দেখা যায়। */
@Composable
private fun ThumbImage(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val key = uri.toString()
    val bitmap by produceState<ImageBitmap?>(initialValue = ThumbCache.get(key), key1 = key) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadThumb(context, uri) }
            if (loaded != null) ThumbCache.put(key, loaded)
            value = loaded
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

// ফরম্যাটার একবারই তৈরি (আগে প্রতি সারিতে নতুন SimpleDateFormat বানানো হতো)
private val ShortDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

private fun formatShortDate(epochSec: Long): String =
    ShortDateFormatter.format(Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()))
