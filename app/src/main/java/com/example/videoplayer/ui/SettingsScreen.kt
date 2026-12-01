package com.example.videoplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import com.example.videoplayer.data.BatterySaverSettings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.example.videoplayer.CrashLog
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Settings স্ক্রিন: থিম মোড, নিজের রং, থিম স্টাইল। */
@Composable
fun SettingsScreen(
    settings: ThemeSettings,
    onChange: (ThemeSettings) -> Unit,
    battery: BatterySaverSettings,
    autoSaverActive: Boolean,
    onBatteryChange: (BatterySaverSettings) -> Unit,
    onRestoreNormal: () -> Unit,
    onBack: () -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }

    // আগের ক্র্যাশের রিপোর্ট থাকলে দেখানো হবে
    val context = LocalContext.current
    var crashReport by remember { mutableStateOf(CrashLog.read(context)) }
    var showCrash by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge
            )
        }

        Column(Modifier.padding(horizontal = 20.dp)) {
            SectionTitle("Theme Color")
            ChoiceRow(
                options = ThemeMode.entries,
                perRow = 2,
                label = { it.label },
                selected = settings.mode,
                onSelect = { onChange(settings.copy(mode = it)) }
            )

            SectionTitle("Accent color")
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(settings.accentArgb))
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = hexOf(Color(settings.accentArgb)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                Button(onClick = { showPicker = true }) {
                    Text("Choose")
                }
            }

            SectionTitle("Theme Style")
            ChoiceRow(
                options = ThemeStyle.entries,
                perRow = 3,
                label = { it.label },
                selected = settings.style,
                onSelect = { onChange(settings.copy(style = it)) }
            )

            SectionTitle("Battery Saver")
            SwitchRow(
                title = "Battery Saver",
                description = "Fewer animations and less background work. Video quality and playback are not changed.",
                checked = battery.enabled,
                onCheckedChange = { onBatteryChange(battery.copy(enabled = it)) }
            )
            Text(
                text = when {
                    battery.enabled -> "Status: On"
                    autoSaverActive -> "Status: On (low battery)"
                    else -> "Status: Normal mode"
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            SwitchRow(
                title = "Automatic Battery Saver",
                description = "Turn on by itself when the battery is low.",
                checked = battery.auto,
                onCheckedChange = { onBatteryChange(battery.copy(auto = it)) }
            )
            if (battery.auto) {
                var sliderValue by remember(battery.threshold) {
                    mutableFloatStateOf(battery.threshold.toFloat())
                }
                Text(
                    text = "Turn on at ${sliderValue.toInt()}% battery",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it },
                    onValueChangeFinished = {
                        onBatteryChange(battery.copy(threshold = sliderValue.toInt()))
                    },
                    valueRange = BatterySaverSettings.MIN_THRESHOLD.toFloat()..
                        BatterySaverSettings.MAX_THRESHOLD.toFloat(),
                    steps = (BatterySaverSettings.MAX_THRESHOLD - BatterySaverSettings.MIN_THRESHOLD) / 5 - 1
                )
                SwitchRow(
                    title = "Restore normal mode automatically",
                    description = "Turn Battery Saver off when the battery recovers or the phone is charging.",
                    checked = battery.autoRestore,
                    onCheckedChange = { onBatteryChange(battery.copy(autoRestore = it)) }
                )
            }
            if (autoSaverActive && !battery.enabled) {
                Button(
                    onClick = onRestoreNormal,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text("Restore normal mode")
                }
            }

            crashReport?.let {
                SectionTitle("Last crash")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "The app crashed last time. Tap View to see why.",
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { showCrash = true }) {
                        Text("View")
                    }
                }
            }
        }
    }

    if (showCrash && crashReport != null) {
        AlertDialog(
            onDismissRequest = { showCrash = false },
            title = { Text("Crash report") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = crashReport.orEmpty(),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    CrashLog.clear(context)
                    crashReport = null
                    showCrash = false
                }) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCrash = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showPicker) {
        ColorPickerDialog(
            initial = Color(settings.accentArgb),
            onConfirm = { picked ->
                onChange(settings.copy(accentArgb = picked.toArgb()))
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
    )
}

@Composable
internal fun <T> ChoiceRow(
    options: List<T>,
    perRow: Int,
    label: (T) -> String,
    selected: T,
    onSelect: (T) -> Unit
) {
    options.chunked(perRow).forEach { rowItems ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rowItems.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = {
                        Text(
                            text = label(option),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(perRow - rowItems.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ---------- Color picker ----------

@Composable
internal fun ColorPickerDialog(
    initial: Color,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit
) {
    val startHsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var saturation by remember { mutableFloatStateOf(startHsv[1]) }
    var brightness by remember { mutableFloatStateOf(startHsv[2]) }

    val picked = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick accent color") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HueWheel(hue = hue, onHue = { hue = it })
                Spacer(Modifier.height(12.dp))

                // বর্তমান রঙের নমুনা ও হেক্স কোড; নিচের বাটনটি বাছাই করা রঙে দেখাবে
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(picked)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = hexOf(picked),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = {},
                        colors = ButtonDefaults.buttonColors(
                            containerColor = picked,
                            contentColor = if (picked.luminance() > 0.5f) Color.Black else Color.White
                        )
                    ) {
                        Text("Sample")
                    }
                }
                Spacer(Modifier.height(12.dp))

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Saturation", modifier = Modifier.width(90.dp))
                    Slider(
                        value = saturation,
                        onValueChange = { saturation = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Brightness", modifier = Modifier.width(90.dp))
                    Slider(
                        value = brightness,
                        onValueChange = { brightness = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/** রঙের চাকা: রিং-এ টেনে বা ছুঁয়ে hue (রঙের অবস্থান) বাছাই। */
@Composable
private fun HueWheel(hue: Float, onHue: (Float) -> Unit) {
    val hueColors = remember {
        List(13) { i -> Color(android.graphics.Color.HSVToColor(floatArrayOf(i * 30f, 1f, 1f))) }
    }

    Canvas(
        Modifier
            .size(250.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        onHue(hueAt(pos, size.width.toFloat(), size.height.toFloat()))
                    },
                    onDrag = { change, _ ->
                        onHue(hueAt(change.position, size.width.toFloat(), size.height.toFloat()))
                    }
                )
            }
    ) {
        val strokeWidth = 36.dp.toPx()
        val radius = (size.minDimension - strokeWidth) / 2f

        drawCircle(
            brush = Brush.sweepGradient(hueColors),
            radius = radius,
            style = Stroke(width = strokeWidth)
        )

        // বর্তমান রঙের জায়গায় একটি সাদা বৃত্ত
        val angle = Math.toRadians(hue.toDouble())
        val dot = Offset(
            x = center.x + radius * cos(angle).toFloat(),
            y = center.y + radius * sin(angle).toFloat()
        )
        drawCircle(
            color = Color.White,
            radius = strokeWidth / 2.2f,
            center = dot,
            style = Stroke(width = 4f)
        )
    }
}

/** রঙকে #RRGGBB আকারে লেখে। */
internal fun hexOf(color: Color): String =
    "#%06X".format(color.toArgb() and 0xFFFFFF)

/** কেন্দ্রের সাপেক্ষে একটি বিন্দুর কোণ থেকে hue (0–360) বের করে। */
private fun hueAt(point: Offset, width: Float, height: Float): Float {
    val degrees = Math.toDegrees(
        atan2((point.y - height / 2f).toDouble(), (point.x - width / 2f).toDouble())
    ).toFloat()
    return (degrees + 360f) % 360f
}
