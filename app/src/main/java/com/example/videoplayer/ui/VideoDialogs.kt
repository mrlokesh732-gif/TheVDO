package com.example.videoplayer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.videoplayer.data.VideoItem
import com.example.videoplayer.data.VideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** নাম বদলানোর ডায়ালগ। এক্সটেনশন (.mp4 ইত্যাদি) আলাদা থাকে, বদলানো যায় না। */
@Composable
fun RenameDialog(
    item: VideoItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val dot = item.name.lastIndexOf('.')
    val ext = if (dot > 0) item.name.substring(dot) else ""
    val baseName = if (dot > 0) item.name.substring(0, dot) else item.name
    var text by remember { mutableStateOf(baseName) }

    val clean = text.trim()
    val valid = clean.isNotEmpty() && clean != baseName &&
        !clean.contains('/') && !clean.contains('\\')

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { Text(ext) }
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(clean + ext) }) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** মোছার আগে নিশ্চিত করার ডায়ালগ। */
@Composable
fun DeleteDialog(
    item: VideoItem,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete video?") },
        text = { Text("\"${item.name}\" will be deleted from your phone. This can't be undone.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** ভিডিওর বিবরণ: নাম, সাইজ, resolution, সময়, তারিখ, ফোল্ডার/path। */
@Composable
fun DetailsDialog(item: VideoItem, onDismiss: () -> Unit) {
    val dateText = SimpleDateFormat("d MMM yyyy, hh:mm a", Locale.ENGLISH)
        .format(Date(item.dateAddedSec * 1000))
    // path ডায়ালগ খুললে ব্যাকগ্রাউন্ডে আনা হয় (তালিকার প্রতি সারিতে রাখা হয় না)
    val context = LocalContext.current
    val path by produceState(initialValue = "", item.uri) {
        value = withContext(Dispatchers.IO) { VideoRepository.pathOf(context, item.uri) }
    }
    val resolution = if (item.width > 0 && item.height > 0) {
        "${item.width} × ${item.height}"
    } else {
        "Unknown"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailRow("Name", item.name)
                DetailRow("Size", formatSize(item.sizeBytes))
                DetailRow("Resolution", resolution)
                DetailRow("Duration", formatTime(item.durationMs))
                DetailRow("Date added", dateText)
                DetailRow("Folder", item.folder)
                if (path.isNotEmpty()) DetailRow("Path", path)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
