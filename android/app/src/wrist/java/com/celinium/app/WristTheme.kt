package com.celinium.app

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.*

// Honor both the Wear accessibility setting and the app's own motion preference.
private object StillMotion : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

@Composable internal fun PlatformTheme(c: Palette, content: @Composable () -> Unit) {
    val reduced = LocalReduced.current || LocalReduceMotion.current
    val motion = LocalMotion.current && !reduced
    val scheme = remember(c) {
        ColorScheme(
            background=if (c.dark) Color.Black else c.bg, onBackground=c.ink,
            primary=if (c.dark) Color(0xffc6b5ff) else c.primary, onPrimary=c.onPrimary,
            primaryDim=c.primary, primaryContainer=c.purple, onPrimaryContainer=c.onPurple,
            secondary=c.onTonal, onSecondary=c.tonal, secondaryDim=c.muted,
            secondaryContainer=c.tonal, onSecondaryContainer=c.onTonal,
            tertiary=c.onAccent, onTertiary=c.accent, tertiaryDim=c.muted,
            tertiaryContainer=c.accent, onTertiaryContainer=c.onAccent,
            surfaceContainerLow=c.rail, surfaceContainer=if (c.dark) Color(0xff232128) else c.high,
            surfaceContainerHigh=c.highest, onSurface=c.ink, onSurfaceVariant=c.muted,
            outline=c.outline, outlineVariant=c.divider, error=c.danger, onError=c.bg,
            errorDim=c.danger, errorContainer=c.dangerBg, onErrorContainer=c.danger
        )
    }
    val type = remember { Typography(defaultFontFamily=chord(500)) }
    val expressive = remember { MotionScheme.expressive() }
    CompositionLocalProvider(LocalReduced provides reduced, LocalMotion provides motion,
        LocalReduceMotion provides !motion, LocalContentColor provides c.ink) {
        MaterialTheme(colorScheme=scheme, typography=type,
            motionScheme=if (motion) expressive else StillMotion, content=content)
    }
}

internal val wristSurface: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
internal val wristPrimary: Color @Composable get() = MaterialTheme.colorScheme.primary

@Composable internal fun FrameProgress() {
    CircularProgressIndicator(Modifier.size(28.dp),strokeWidth=3.dp,
        colors=ProgressIndicatorDefaults.colors(indicatorColor=Color(0xff6442d6),trackColor=Color(0xffe7deff)))
}

@Composable internal fun Label(text: String, size: Int = 16, weight: Int = 400, color: Color = palette.ink,
    modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null,
    spacing: Float = 0f, height: Float = 1.35f) {
    Text(text,modifier,color=color,maxLines=lines,overflow=TextOverflow.Ellipsis,textAlign=align,
        style=MaterialTheme.typography.bodyMedium.copy(fontFamily=chord(weight),fontWeight=FontWeight(weight),
            fontSynthesis=FontSynthesis.None,fontSize=size.sp,letterSpacing=(spacing*size).sp,lineHeight=(size*height).sp))
}
