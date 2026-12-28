package com.celinium.app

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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable internal fun PlatformTheme(c: Palette, content: @Composable () -> Unit) {
    val scheme = remember(c) {
        (if (c.dark) darkColorScheme() else lightColorScheme()).copy(
            primary=c.primary,onPrimary=c.onPrimary,primaryContainer=c.tonal,onPrimaryContainer=c.onTonal,
            surface=c.surface,onSurface=c.ink,background=c.bg,onBackground=c.ink,outline=c.outline,
            surfaceVariant=c.high,onSurfaceVariant=c.muted,error=c.danger,errorContainer=c.dangerBg,
            secondaryContainer=c.tonal,onSecondaryContainer=c.onTonal,scrim=c.scrim
        )
    }
    CompositionLocalProvider(LocalContentColor provides c.ink) {
        MaterialTheme(colorScheme = scheme) {
            ProvideTextStyle(TextStyle(fontFamily=chord(400),fontSize=16.sp,color=c.ink),content)
        }
    }
}

@Composable internal fun FrameProgress() {
    CircularProgressIndicator(Modifier.size(28.dp),color=palette.primary,strokeWidth=3.dp)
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
