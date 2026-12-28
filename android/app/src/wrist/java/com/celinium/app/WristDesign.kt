package com.celinium.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.*
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlin.math.min

internal enum class Dial(val title: String) { AUTO("自动识别"), ROUND("圆形表"), SQUARE("方形表") }

/** Physical display preferences stay on this particular watch, even when moving a library. */
internal class WristDisplay(context: Context, name: String = "display") {
    private val file = context.getSharedPreferences(name,Context.MODE_PRIVATE)
    var percent by mutableIntStateOf(file.getInt("scale",100).coerceIn(75,150))
        private set
    var dial by mutableStateOf(Dial.entries.firstOrNull { it.name == file.getString("dial",null) } ?: Dial.AUTO)
        private set
    fun scale(value: Int) {
        percent = value.coerceIn(75,150)
        file.edit().putInt("scale",percent).apply()
    }
    fun choose(value: Dial) {
        dial = value
        file.edit().putString("dial",value.name).apply()
    }
    fun isRound(system: Boolean) = dial == Dial.ROUND || dial == Dial.AUTO && system
}

internal val LocalRound = staticCompositionLocalOf { false }
internal val LocalDisplay = staticCompositionLocalOf<WristDisplay> { error("Missing watch display") }
internal val isRound: Boolean @Composable get() = LocalRound.current
internal val faceWidth: Int @Composable get() = min(screen.width,screen.height)
internal val touchSize: Int @Composable get() = maxOf(44,4800/LocalDisplay.current.percent)

@Composable internal fun TransformingLazyColumnItemScope.WristButton(
    text: String, icon: String? = null, bg: Color = wristSurface, fg: Color = palette.ink,
    subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit
) {
    val compact = screen.width < 162
    val spec = rememberTransformationSpec()
    val showIcon = icon != null && (!compact || text.length <= 3)
    Button(
        onClick=onClick, enabled=enabled,
        modifier=Modifier.fillMaxWidth().heightIn(min=touchSize.dp).transformedHeight(this,spec),
        transformation=SurfaceTransformation(spec),
        colors=ButtonDefaults.buttonColors(containerColor=bg,contentColor=fg,
            secondaryContentColor=fg.copy(alpha=.82f),iconColor=if (bg==wristSurface && fg==palette.ink) wristPrimary else fg),
        contentPadding=PaddingValues(horizontal=if (compact) 9.dp else 14.dp,vertical=6.dp),
        icon=if (showIcon) {{ Glyph(icon!!,LocalContentColor.current,19) }} else null,
        secondaryLabel=if (subtitle==null) null else {{
            Label(subtitle,12,470,LocalContentColor.current,lines=2,height=1.15f)
        }},
        label={ Label(text,14,640,LocalContentColor.current,lines=2,height=1.2f) }
    )
}

@Composable internal fun TransformingLazyColumnItemScope.WristPrimary(
    text: String, icon: String? = null, enabled: Boolean=true, onClick: () -> Unit
) = WristButton(text,icon,bg=wristPrimary,fg=palette.onPrimary,enabled=enabled,onClick=onClick)

@Composable internal fun TransformingLazyColumnItemScope.WristSwitch(
    text: String, checked: Boolean, enabled: Boolean=true, change: (Boolean) -> Unit
) {
    val spec = rememberTransformationSpec()
    SwitchButton(checked=checked,onCheckedChange=change,enabled=enabled,
        modifier=Modifier.fillMaxWidth().heightIn(min=touchSize.dp).transformedHeight(this,spec),
        transformation=SurfaceTransformation(spec),
        contentPadding=PaddingValues(horizontal=if (screen.width<162) 8.dp else 13.dp,vertical=7.dp)) {
        Label(text,13,590,LocalContentColor.current,height=1.2f)
    }
}

@Composable internal fun WristIcon(icon: String,label: String,modifier: Modifier=Modifier,
    bg: Color=wristSurface,fg: Color=wristPrimary,enabled: Boolean=true,onClick: () -> Unit) {
    IconButton(onClick=onClick,enabled=enabled,
        modifier=modifier.size(touchSize.dp).semantics { contentDescription=label },
        colors=IconButtonDefaults.iconButtonColors(containerColor=bg,contentColor=fg),
        shapes=if (LocalMotion.current) IconButtonDefaults.animatedShapes() else IconButtonDefaults.shapes()) {
        Glyph(icon,LocalContentColor.current,20)
    }
}

@Composable internal fun WristTitle(title: String) {
    Label(title,if (screen.width<160) 16 else 18,710,modifier=Modifier.fillMaxWidth().semantics { heading() },
        align=TextAlign.Center,lines=2,height=1.14f,spacing=-.025f)
}

@Composable internal fun WristNote(text: String, color: Color=palette.muted) =
    Label(text,12,480,color,Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=2.dp),align=TextAlign.Center)

@Composable private fun WristClock() {
    if (isRound) {
        val style = TimeTextDefaults.timeTextStyle(color=palette.muted)
        TimeText { time -> timeTextCurvedText(time,style) }
    } else {
        val source = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat())
        Label(source.currentTime(),12,590,palette.muted,Modifier.fillMaxWidth().padding(top=3.dp),align=TextAlign.Center)
    }
}

/** Wear's ScrollIndicator draws an arc. Keep a straight track on rectangular watches. */
@Composable private fun SquareIndicator(state: TransformingLazyColumnState) {
    val tint = wristPrimary
    Canvas(Modifier.fillMaxSize()) {
        if (!state.canScrollForward && !state.canScrollBackward) return@Canvas
        val info = state.layoutInfo
        val first = info.visibleItems.firstOrNull() ?: return@Canvas
        val last = info.visibleItems.last()
        val before = first.index + (info.beforeContentPadding-first.offset).coerceAtLeast(0).toFloat()/first.transformedHeight.coerceAtLeast(1)
        val after = info.totalItemsCount-last.index-1 +
            (last.offset+last.transformedHeight+info.afterContentPadding-size.height).coerceAtLeast(0f)/last.transformedHeight.coerceAtLeast(1)
        val fraction = when {
            !state.canScrollBackward -> 0f
            !state.canScrollForward -> 1f
            else -> before/(before+after).coerceAtLeast(.01f)
        }
        val x = size.width-3.dp.toPx()
        val y = size.height*(.25f+.35f*fraction)
        drawLine(tint,Offset(x,y),Offset(x,y+size.height*.15f),2.5.dp.toPx(),StrokeCap.Round)
    }
}

@Composable internal fun WristList(title: String?=null,back: (() -> Unit)?=null,clock: Boolean=false,
    content: TransformingLazyColumnScope.() -> Unit) {
    val scroll = rememberTransformingLazyColumnState()
    val round = isRound
    val side = if (round) screen.width*.095f else screen.width*.045f
    val top = if (round) screen.height*.13f else 6f
    val padding = PaddingValues(start=side.dp,end=side.dp,top=if (clock) maxOf(top.dp,25.dp) else top.dp,
        bottom=if (round) (screen.height*.19f).dp else 10.dp)
    ScreenScaffold(scrollState=scroll,contentPadding=padding,timeText={ if (clock) WristClock() },
        scrollIndicator={ if (round) ScrollIndicator(scroll) else SquareIndicator(scroll) }) { insets ->
        TransformingLazyColumn(Modifier.fillMaxSize(),state=scroll,contentPadding=insets,
            verticalArrangement=Arrangement.spacedBy(4.dp)) {
            if (title != null) item {
                ListHeader(Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=4.dp)) { WristTitle(title) }
            }
            content()
            if (back != null) item { WristButton("返回","left",bg=palette.tonal,fg=palette.onTonal,onClick=back) }
        }
    }
}

@Composable internal fun WristStepper(title: String,value: Int,suffix: String,range: IntProgression,
    less: String,more: String,change: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        WristTitle(title)
        Label("$value$suffix",24,780,wristPrimary,lines=1,height=1.1f)
        // Leave space for both 48 dp controls when scaling up on a small round screen.
        if (screen.width*(if (isRound) .81f else .91f) >= 118) {
            Slider(value=value,onValueChange=change,valueProgression=range,
                decreaseIcon={ SliderDefaults.DecreaseIcon(contentDescription=less) },
                increaseIcon={ SliderDefaults.IncreaseIcon(contentDescription=more) })
        } else {
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                WristIcon("minus",less,enabled=value>range.first) { change(value-range.step) }
                WristIcon("plus",more,bg=wristPrimary,fg=palette.onPrimary,enabled=value<range.last) { change(value+range.step) }
            }
        }
    }
}
