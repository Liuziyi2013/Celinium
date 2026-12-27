package com.celinium.app

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as Line
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
internal val wristSurface: Color @Composable get() = if (palette.dark) Color(0xff232128) else palette.surface
internal val wristBg: Color @Composable get() = if (palette.dark) Color.Black else palette.bg
internal val wristPrimary: Color @Composable get() = if (palette.dark) Color(0xffc6b5ff) else palette.primary
internal val touchSize: Int @Composable get() = maxOf(42,4500/LocalDisplay.current.percent)

@Composable internal fun WristButton(
    text: String, icon: String? = null, modifier: Modifier = Modifier.fillMaxWidth(),
    bg: Color = wristSurface, fg: Color = palette.ink, subtitle: String? = null,
    enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val radius by animateFloatAsState(if (pressed) 12f else 36f,tween(if (LocalMotion.current) 190 else 0,easing=curve),label="手表按钮")
    val compact = screen.width < 162
    Row(modifier.heightIn(min=touchSize.dp).clip(RoundedCornerShape(radius.dp)).background(bg)
        .semantics { if (selected) this.selected = true }
        .clickable(interaction,ripple(color=fg),enabled,role=Role.Button,onClick=onClick)
        .padding(horizontal=if (compact) 6.dp else 10.dp,vertical=5.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
        val color = if (enabled) fg else fg.copy(.44f)
        if (icon != null && (!compact || text.length<=3)) Glyph(icon,color,17,selected)
        Column(Modifier.weight(1f,fill=false),horizontalAlignment=Alignment.CenterHorizontally) {
            Label(text,14,if (selected) 750 else 610,color,lines=2,align=TextAlign.Center,height=1.16f)
            if (subtitle != null) Label(subtitle,11,480,color.copy(alpha=.86f),lines=2,align=TextAlign.Center,height=1.2f)
        }
    }
}

@Composable internal fun WristPrimary(text: String,icon: String? = null,enabled: Boolean=true,onClick: () -> Unit) =
    WristButton(text,icon,bg=wristPrimary,fg=palette.onPrimary,enabled=enabled,onClick=onClick)

@Composable internal fun WristIcon(icon: String,label: String,modifier: Modifier=Modifier,
    bg: Color=wristSurface,fg: Color=wristPrimary,enabled: Boolean=true,onClick: () -> Unit) {
    Box(modifier.size(touchSize.dp).clip(CircleShape).background(bg).semantics { contentDescription=label }
        .clickable(enabled=enabled,role=Role.Button,onClick=onClick),contentAlignment=Alignment.Center) {
        Glyph(icon,if (enabled) fg else fg.copy(.35f),20)
    }
}

@Composable internal fun WristTitle(title: String) {
    Label(title,if (screen.width<160) 16 else 18,710,modifier=Modifier.fillMaxWidth().semantics { heading() },
        align=TextAlign.Center,lines=2,height=1.14f,spacing=-.025f)
}
@Composable internal fun WristNote(text: String, color: Color=palette.muted) =
    Label(text,12,480,color,Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=2.dp),align=TextAlign.Center)

/** A rotary crown and a finger scroll the same list. Leave space at the poles of a circular face. */
@Composable internal fun WristList(title: String?=null,back: (() -> Unit)?=null,content: LazyListScope.() -> Unit) {
    val scroll = rememberLazyListState()
    val coroutine = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val round = isRound
    val side = if (round) screen.width*.105f else screen.width*.04f
    val top = if (round) screen.height*.135f else 7f
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().onRotaryScrollEvent {
            coroutine.launch { scroll.scrollBy(it.verticalScrollPixels) }; true
        }.focusRequester(focus).focusable(), state=scroll,
            contentPadding=PaddingValues(start=side.dp,end=side.dp,top=top.dp,bottom=if(round) (screen.height*.20f).dp else 12.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            if (title != null) item { WristTitle(title) }
            content()
            if (back != null) item { WristButton("返回","left",bg=palette.tonal,fg=palette.onTonal,onClick=back) }
        }
        val tint = wristPrimary
        Canvas(Modifier.fillMaxSize()) {
            val info = scroll.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@Canvas
            if (!scroll.canScrollForward && !scroll.canScrollBackward) return@Canvas
            val left = scroll.firstVisibleItemIndex + scroll.firstVisibleItemScrollOffset.toFloat() / (info.visibleItemsInfo.first().size+info.mainAxisItemSpacing).coerceAtLeast(1)
            val right = (info.totalItemsCount-1-last.index) + ((last.offset+last.size+info.afterContentPadding-info.viewportEndOffset).coerceAtLeast(0).toFloat() / last.size.coerceAtLeast(1))
            val f = if (!scroll.canScrollForward) 1f else left/(left+right).coerceAtLeast(.01f)
            val stroke = 2.5.dp.toPx()
            if (round) {
                val start = Offset(stroke,stroke); val box = Size(size.width-2*stroke,size.height-2*stroke)
                drawArc(tint.copy(.25f),-23f,46f,false,start,box,style=Line(stroke,cap=StrokeCap.Round))
                drawArc(tint,-23f+32f*f,14f,false,start,box,style=Line(stroke,cap=StrokeCap.Round))
            } else {
                val y = size.height*(.25f+.35f*f)
                drawLine(tint,Offset(size.width-stroke,y),Offset(size.width-stroke,y+size.height*.15f),stroke,StrokeCap.Round)
            }
        }
    }
}

@Composable internal fun WristStepper(title: String,value: String,less: String,more: String,canLess: Boolean,canMore: Boolean,
    change: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        WristTitle(title)
        Label(value,24,780,wristPrimary,lines=1,height=1.1f)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            WristIcon("minus",less,enabled=canLess) { change(-1) }
            WristIcon("plus",more,bg=wristPrimary,fg=palette.onPrimary,enabled=canMore) { change(1) }
        }
    }
}
