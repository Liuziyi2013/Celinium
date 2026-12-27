package com.celinium.app

import android.animation.ValueAnimator
import androidx.activity.compose.LocalActivity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val scheme = remember(c) {
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary=c.primary,onPrimary=c.onPrimary,primaryContainer=c.tonal,onPrimaryContainer=c.onTonal,
            surface=c.surface,onSurface=c.ink,background=c.bg,onBackground=c.ink,outline=c.outline,
            surfaceVariant=c.high,onSurfaceVariant=c.muted,error=c.danger,errorContainer=c.dangerBg,
            secondaryContainer=c.tonal,onSecondaryContainer=c.onTonal,scrim=c.scrim
        )
    }
    CompositionLocalProvider(LocalColors provides c, LocalArt provides art, LocalReduced provides reduce,
        LocalMotion provides (prefs.motion && !reduce), LocalContentColor provides c.ink) {
        MaterialTheme(colorScheme = scheme) {
            ProvideTextStyle(TextStyle(fontFamily=chord(400),fontSize=16.sp,color=c.ink),content)
        }
    }
}

@Composable internal fun Label(text: String, size: Int = 16, weight: Int = 400, color: Color = palette.ink,
    modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null,
    spacing: Float = 0f, height: Float = 1.35f) {
    Text(text,modifier,color=color,maxLines=lines,overflow=TextOverflow.Ellipsis,textAlign=align,
        style=TextStyle(fontFamily=chord(weight),fontSynthesis=FontSynthesis.None,fontWeight=FontWeight(weight),
            fontSize=size.sp,letterSpacing=(spacing*size).sp,lineHeight=(size*height).sp,
            lineHeightStyle=LineHeightStyle(LineHeightStyle.Alignment.Center,LineHeightStyle.Trim.None)))
}
@Composable internal fun Heading(title: String, size: Int = screen.titleSize, weight: Int = 520, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val value = remember(title, motion) { Animatable(if (motion) 180f else weight.toFloat()) }
    LaunchedEffect(value, weight) {
        if (motion) {
            value.animateTo((weight+100).coerceAtMost(900).toFloat(),tween(410,easing=curve))
            value.animateTo(weight.toFloat(),tween(330,easing=curve))
        }
    }
    val w = (value.value / 20).roundToInt() * 20
    Label(title,size,w,modifier=modifier.semantics { heading() },lines=1,spacing=-.045f,height=1.15f)
}
@Composable internal fun Subheading(text: String) = Label(text,screen.sectionSize,540,modifier=Modifier.semantics { heading() },spacing=-.03f,height=1.22f)

internal enum class Kind { FILL, TONAL, TEXT, OUTLINE, DELETE, WARNING, ICON }

@Composable internal fun Action(text: String = "", icon: String? = null, kind: Kind = Kind.FILL,
    modifier: Modifier = Modifier, enabled: Boolean = true, desc: String = text, trailing: Boolean = false,
    size: Int = if (screen.phone) 15 else 16, pad: Int = when {
        text.isEmpty() -> 0
        kind == Kind.TEXT || kind == Kind.WARNING -> if (screen.phone) 12 else 16
        else -> if (screen.phone) 18 else 24
    }, tall: Int = 56, iconSize: Int = if (text.isEmpty()) 24 else 21,
    weight: Int = 550, tint: Color? = null, surface: Color? = null, radius: Int = 100,
    onClick: () -> Unit) {
    val c = palette
    val fg = tint ?: when (kind) {
        Kind.FILL -> c.onPrimary
        Kind.TONAL -> c.onTonal
        Kind.DELETE -> c.bg
        Kind.WARNING -> c.danger
        Kind.ICON -> c.muted
        else -> c.primary
    }
    val bg = surface ?: when (kind) {
        Kind.FILL -> c.primary
        Kind.TONAL -> c.tonal
        Kind.DELETE -> c.danger
        else -> Color.Transparent
    }
    val interaction = remember { MutableInteractionSource() }
    val down by interaction.collectIsPressedAsState()
    val duration = if (LocalMotion.current) 230 else 0
    val rounding by animateFloatAsState(if (down) 14f else radius.toFloat().coerceAtMost(tall/2f),tween(duration,easing=curve),label="按钮圆角")
    val shape = RoundedCornerShape(rounding.dp)
    val background by animateColorAsState(bg,tween(duration),label="按钮颜色")
    Row(modifier.defaultMinSize(minWidth=56.dp,minHeight=tall.dp)
        .graphicsLayer { alpha = if (enabled) 1f else .45f; scaleX = if (down && duration > 0) .975f else 1f; scaleY = scaleX }
        .clip(shape).background(background)
        .then(if (kind == Kind.OUTLINE) Modifier.border(1.dp,c.outline,shape) else Modifier)
        .then(if (desc != text || text.isEmpty()) Modifier.semantics { contentDescription = desc } else Modifier)
        .clickable(interactionSource=interaction,indication=ripple(color=fg),role=Role.Button,enabled=enabled,onClick=onClick)
        .padding(horizontal=pad.dp),horizontalArrangement=Arrangement.spacedBy(if (screen.phone) 5.dp else 8.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically) {
        if (icon != null && !trailing) Glyph(icon,fg,iconSize)
        if (text.isNotEmpty()) Label(text,size,weight,fg,lines=1,height=1.28f)
        if (icon != null && trailing) Glyph(icon,fg,iconSize)
    }
}
@Composable internal fun IconAction(icon: String, desc: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, tint: Color = palette.muted, onClick: () -> Unit) =
    Action(icon=icon,desc=desc,kind=Kind.ICON,modifier=modifier.size(56.dp),enabled=enabled,tint=tint,onClick=onClick)

@Composable internal fun Segment(label: String, icon: String?, position: Int, count: Int,
    modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
    description: String = label, fg: Color = if (selected) palette.onPrimary else palette.onTonal,
    bg: Color = if (selected) palette.primary else palette.tonal, pad: Int = 12, font: Int = if (screen.phone) 15 else 16,
    rounded: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val duration = if (LocalMotion.current) 260 else 0
    val left by animateFloatAsState(if (down) 16f else if (rounded || selected || position == 0) 28f else 6f,tween(duration,easing=curve),label="分组左角")
    val right by animateFloatAsState(if (down) 16f else if (rounded || selected || position == count-1) 28f else 6f,tween(duration,easing=curve),label="分组右角")
    val background by animateColorAsState(bg,tween(duration),label="分组底色")
    Row(modifier.defaultMinSize(minWidth=56.dp,minHeight=56.dp).clip(RoundedCornerShape(left.dp,right.dp,right.dp,left.dp))
        .background(background).semantics { if (description != label || label.isEmpty()) contentDescription = description
            if (selected) this.selected = true }
        .clickable(interactionSource=source,indication=ripple(color=fg),role=Role.Button,enabled=enabled,onClick=onClick)
        .padding(horizontal=pad.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(if (screen.phone) 4.dp else 8.dp,Alignment.CenterHorizontally)) {
        val color = if (enabled) fg else fg.copy(alpha=.4f)
        if (icon != null) Glyph(icon,color,if (screen.phone && label.isNotEmpty()) 19 else 21)
        if (label.isNotEmpty()) Label(label,font,550,color,lines=1)
    }
}

@Composable internal fun Panel(modifier: Modifier = Modifier, pad: Int = screen.panelPadding,
    content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(corner).background(palette.surface).padding(pad.dp),content=content)
}
@Composable internal fun MorphCard(modifier: Modifier, onClick: () -> Unit, content: @Composable ColumnScope.(RoundedCornerShape) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val down by interactions.collectIsPressedAsState()
    val over by interactions.collectIsHoveredAsState()
    val focus by interactions.collectIsFocusedAsState()
    val ms = if (LocalMotion.current) 300 else 0
    val radius by animateFloatAsState(if (down) 16f else if (over || focus) 48f else 24f,tween(ms,easing=curve),label="卡片圆角")
    val bg by animateColorAsState(if (over || focus) palette.tonal else palette.surface,tween(ms),label="卡片颜色")
    val shape = RoundedCornerShape(radius.dp)
    Column(modifier.clip(shape).background(bg).clickable(interactionSource=interactions,indication=ripple(),role=Role.Button,onClick=onClick)) { content(shape) }
}
