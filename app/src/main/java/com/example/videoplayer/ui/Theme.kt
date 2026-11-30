package com.example.videoplayer.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** থিম মোড: সিস্টেম, হালকা, ডার্ক, AMOLED ডার্ক। */
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED Dark")
}

/** থিম স্টাইল: সাধারণ, মাঝামাঝি (Balance), স্বচ্ছ কাচের মতো (Liquid Glass)। */
enum class ThemeStyle(val label: String) {
    NORMAL("Normal"),
    BALANCE("Balance"),
    GLASS("Liquid Glass")
}

/** ব্যবহারকারীর সব থিম পছন্দ এক জায়গায়। accentArgb হলো নিজের বাছাই করা রং (ARGB)। */
data class ThemeSettings(
    val mode: ThemeMode,
    val style: ThemeStyle,
    val accentArgb: Int
)

/** একদম নতুন ইনস্টলের ডিফল্ট: AMOLED Dark, Accent #00FFF4, Liquid Glass। */
val FIRST_RUN_THEME = ThemeSettings(
    mode = ThemeMode.AMOLED,
    style = ThemeStyle.GLASS,
    accentArgb = 0xFF00FFF4.toInt()
)

/** স্টাইল অনুযায়ী কোণের গোলাইয়ের মাপ ও উপরের বারের স্বচ্ছতা। */
data class AppStyle(
    val cornerDp: Int,
    val barAlpha: Float,
    val glass: Boolean
)

val LocalAppStyle = compositionLocalOf { appStyleFor(ThemeStyle.NORMAL) }

fun appStyleFor(style: ThemeStyle): AppStyle = when (style) {
    ThemeStyle.NORMAL -> AppStyle(cornerDp = 6, barAlpha = 1f, glass = false)
    ThemeStyle.BALANCE -> AppStyle(cornerDp = 12, barAlpha = 0.92f, glass = false)
    ThemeStyle.GLASS -> AppStyle(cornerDp = 16, barAlpha = 0.55f, glass = true)
}

/** থিম পছন্দ থেকে Material ColorScheme বানায়। */
fun buildColorScheme(settings: ThemeSettings, systemDark: Boolean): ColorScheme {
    val dark = when (settings.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    val accent = Color(settings.accentArgb)
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White
    val accentText = if (dark) Color.White else Color.Black
    val base = if (dark) darkColorScheme() else lightColorScheme()

    var scheme = base.copy(
        primary = accent,
        onPrimary = onAccent,
        secondaryContainer = accent.copy(alpha = 0.3f),
        onSecondaryContainer = accentText
    )

    if (settings.mode == ThemeMode.AMOLED) {
        scheme = scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color(0xFF1C1C1C)
        )
    }
    return scheme
}

/** থিম/রং বদলালে হঠাৎ না বদলে ধীরে ধীরে মিশে যায়। */
@Composable
fun animateColorScheme(target: ColorScheme): ColorScheme {
    @Composable
    fun anim(color: Color): Color =
        animateColorAsState(targetValue = color, animationSpec = smoothTween(300), label = "scheme").value

    return target.copy(
        primary = anim(target.primary),
        onPrimary = anim(target.onPrimary),
        primaryContainer = anim(target.primaryContainer),
        onPrimaryContainer = anim(target.onPrimaryContainer),
        secondaryContainer = anim(target.secondaryContainer),
        onSecondaryContainer = anim(target.onSecondaryContainer),
        background = anim(target.background),
        onBackground = anim(target.onBackground),
        surface = anim(target.surface),
        onSurface = anim(target.onSurface),
        surfaceVariant = anim(target.surfaceVariant),
        onSurfaceVariant = anim(target.onSurfaceVariant),
        outline = anim(target.outline)
    )
}

/** থিম পছন্দ ফোনে সংরক্ষণ ও ফেরত পড়ে। */
class ThemeStore(context: Context) {

    private val prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    fun load(): ThemeSettings = ThemeSettings(
        mode = ThemeMode.entries.getOrElse(prefs.getInt("mode", 0)) { ThemeMode.SYSTEM },
        style = ThemeStyle.entries.getOrElse(prefs.getInt("style", 0)) { ThemeStyle.NORMAL },
        accentArgb = prefs.getInt("accent", DEFAULT_ACCENT)
    )

    /** আগে কখনো থিম সেভ করা হয়েছে কি না (নতুন ইনস্টলে false)। */
    fun hasSaved(): Boolean = prefs.contains("mode")

    fun save(settings: ThemeSettings) {
        prefs.edit()
            .putInt("mode", settings.mode.ordinal)
            .putInt("style", settings.style.ordinal)
            .putInt("accent", settings.accentArgb)
            .apply()
    }

    companion object {
        val DEFAULT_ACCENT: Int = 0xFF6750A4.toInt()
    }
}
