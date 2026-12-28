package com.celinium.app

import android.animation.ValueAnimator
import androidx.activity.compose.LocalActivity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt

@Immutable internal class Palette(val dark: Boolean) {
    private fun tone(day: Long, night: Long) = Color(if (dark) night else day)
    val bg = tone(0xfffefbff,0xff141314)
    val surface = tone(0xfff8f1f6,0xff1c1b1d)
    val rail = tone(0xfff2ecee,0xff211f21)
    val high = tone(0xffece6ec,0xff2b292d)
    val highest = tone(0xffe7e0e8,0xff37343a)
    val ink = tone(0xff1c1b1d,0xffe6e1e3)
    val muted = tone(0xff4d4256,0xffcbc4cc)
    val outline = tone(0xff79747e,0xff979099)
    val divider = tone(0xffcdc4d0,0xff4e4954)
    val primary = tone(0xff6442d6,0xffa28aff)
    val onPrimary = tone(0xffffffff,0xff1d005f)
    val tonal = tone(0xffdcdaf5,0xff454458)
    val onTonal = tone(0xff21182b,0xffe2e0fb)
    val accent = tone(0xfff1d3f9,0xff553f5d)
    val onAccent = tone(0xff4d4256,0xffeaddf0)
    val purple = tone(0xffe7deff,0xff3d3068)
    val onPurple = tone(0xff352478,0xffe5dcff)
    val blue = tone(0xffd4e5ff,0xff1b3965)
    val onBlue = tone(0xff102d61,0xffd1e4ff)
    val pink = tone(0xffffd9ea,0xff5c203f)
    val onPink = tone(0xff61103e,0xffffd9eb)
    val danger = tone(0xffae2725,0xffffb4ab)
    val dangerBg = tone(0xffffdad6,0xff661714)
    val inverse = tone(0xff312f34,0xffebe3ed)
    val onInverse = tone(0xfffff7fc,0xff211f21)
    val inversePrimary = tone(0xffd3c0ff,0xff5027af)
    val scrim = tone(0x661a1024,0xa3000000)
}
@Immutable internal data class WindowSize(val width: Int, val height: Int) {
    val phone get() = width < 700
    val short get() = height <= 720
    val compact get() = width <= 420
    val tiny get() = width <= 350
    val wide get() = width >= 1300
    val headerPadding get() = if (width <= 1000) 24 else (width*.036f).roundToInt().coerceIn(28,56)
    val panelPadding get() = if (phone) 22 else (width*.026f).roundToInt().coerceIn(24,40)
    val titleSize get() = if (phone) (width*.08f).roundToInt().coerceIn(32,44) else (width*.05f).roundToInt().coerceIn(42,76)
    val sectionSize get() = if (width <= 1050) 26 else 30
}
internal val LocalColors = staticCompositionLocalOf { Palette(false) }
internal val LocalWindow = staticCompositionLocalOf { WindowSize(390,844) }
internal val LocalMotion = staticCompositionLocalOf { true }
internal val LocalReduced = staticCompositionLocalOf { false }
internal val palette: Palette @Composable get() = LocalColors.current
internal val screen: WindowSize @Composable get() = LocalWindow.current
internal val curve = CubicBezierEasing(.2f,0f,0f,1f)
internal val corner = RoundedCornerShape(24.dp)
internal val pill = RoundedCornerShape(100.dp)
internal val gap = Arrangement.spacedBy(8.dp)

private val fonts = mutableMapOf<Int,FontFamily>()
@OptIn(ExperimentalTextApi::class)
internal fun chord(weight: Int): FontFamily = fonts.getOrPut(weight) {
    FontFamily(Font(R.font.chordweave,weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight))))
}

@Composable internal fun CeliniumTheme(prefs: Preferences, art: Artwork, content: @Composable () -> Unit) {
    val dark = when (prefs.theme) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val c = remember(dark) { Palette(dark) }
    val activity = requireNotNull(LocalActivity.current)
    var reduce by remember { mutableStateOf(!ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(activity) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduce = !ValueAnimator.areAnimatorsEnabled() }
        }
        activity.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { activity.contentResolver.unregisterContentObserver(observer) }
    }
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalColors provides c, LocalArt provides art, LocalReduced provides reduce,
        LocalMotion provides (prefs.motion && !reduce)) {
        PlatformTheme(c,content)
    }
}
