package com.example.videoplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * প্রথমবার অ্যাপ খুললে একবারই দেখানো Setup popup।
 * Theme Color, Accent color ও Theme Style বাছাই করে Continue চাপলে অ্যাপ খোলে।
 * বাছাই সাথে সাথে পেছনের অ্যাপে দেখা যায়। Back বা বাইরে চাপলে popup বন্ধ হয় না।
 */
@Composable
fun WelcomeDialog(
    settings: ThemeSettings,
    onChange: (ThemeSettings) -> Unit,
    onContinue: () -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(20.dp)) {
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Setup",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Choose your look. You can change it later in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )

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
                        perRow = 2,
                        label = { it.label },
                        selected = settings.style,
                        onSelect = { onChange(settings.copy(style = it)) }
                    )
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue")
                }
            }
        }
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
