package com.celinium.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class WristPanel { MAIN, SCALE, SHAPE, LIMIT, FILES, LICENSE, TRANSFER, SYNC }

@Composable internal fun Celinium(m: StudyModel, dragging: Boolean) {
    val context = LocalContext.current
    val display = remember { WristDisplay(context) }
    WristApp(m,display,dragging)
}

@Composable internal fun WristApp(m: StudyModel, display: WristDisplay, dragging: Boolean = false) {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        if (window != null) WindowCompat.getInsetsController(window,window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
    val round = display.isRound(LocalConfiguration.current.isScreenRound)
    val base = LocalDensity.current
    val density = Density(base.density*display.percent/100f,base.fontScale)
    val art = m.artwork
    if (!m.ready || art == null) {
        Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center) {
            if (m.failure == null) CircularProgressIndicator(color=Color(0xffc6b5ff))
            else Column(Modifier.fillMaxWidth(.7f).verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
                Label(m.failure.orEmpty(),12,color=Color.White,align=TextAlign.Center)
                Action("再试一次",onClick=m::open)
            }
        }
        return
    }
    val prefs = if (m.prefs.theme == Appearance.SYSTEM) m.prefs.copy(theme=Appearance.DARK) else m.prefs
    CompositionLocalProvider(LocalDensity provides density,LocalRound provides round,LocalDisplay provides display) {
        CeliniumTheme(prefs,art) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center) {
                val side = minOf(maxWidth,maxHeight)
                val w = if (round) side else maxWidth
                val h = if (round) side else maxHeight
                CompositionLocalProvider(LocalWindow provides WindowSize(w.value.toInt(),h.value.toInt())) {
                    Box(Modifier.size(w,h).then(if (round) Modifier.clip(CircleShape) else Modifier).background(wristBg)) {
                        WristContent(m,dragging)
                    }
                }
            }
        }
    }
}

@Composable private fun WristContent(m: StudyModel, dragging: Boolean) {
    var panel by rememberSaveable(m.page) { mutableStateOf(WristPanel.MAIN) }
    val back: () -> Unit = {
        when {
            m.overlay || m.editor != null -> m.back()
            panel == WristPanel.TRANSFER -> panel = WristPanel.FILES
            panel != WristPanel.MAIN -> panel = WristPanel.MAIN
            else -> m.back()
        }
    }
    val canBack = m.canBack || panel != WristPanel.MAIN
    BackHandler(canBack,back)
    val currentBack by rememberUpdatedState(back)
    val gesture = if (canBack && m.editor == null && m.zoom == null) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val start = awaitFirstDown(requireUnconsumed=false)
            if (start.position.x > size.width*.18f) return@awaitEachGesture
            do {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == start.id } ?: break
                val delta = change.position-start.position
                if (abs(delta.y)>size.height*.19f) break
                if (delta.x > size.width*.30f) { change.consume(); currentBack(); break }
            } while (change.pressed)
        }
    } else Modifier
    val n = m.notice
    LaunchedEffect(n) {
        if (n != null) {
            delay(if (n.undo != null) 11000 else 3400)
            if (m.notice === n) m.notice = null
        }
    }
    val confirm = m.confirm
    val preview = m.preview
    val zoom = m.zoom
    val edit = m.editor
    val current = m.current
    Box(Modifier.fillMaxSize().then(gesture)) {
        key(panel,m.page,confirm,preview,zoom,edit,m.draftToRestore,current?.key) {
            when {
                confirm != null -> WristList(confirm.title) {
                    item { WristNote(confirm.body) }
                    item { WristPrimary("取消",onClick=back) }
                    item { WristButton(confirm.accept,bg=palette.dangerBg,fg=palette.danger) { m.confirm=null; confirm.action() } }
                }
                m.draftToRestore != null -> WristList("恢复上次草稿？") {
                    item { WristPrimary("继续编辑") { m.recover(true) } }
                    item { WristButton("放弃草稿") { m.recover(false) } }
                }
                zoom != null -> WristZoom(m,zoom,back)
                edit != null -> WristEditor(m,edit)
                preview != null -> WristPreview(m,preview,back)
                panel != WristPanel.MAIN -> WristDetails(m,panel,back) { panel=it }
                m.page == Page.HOME -> WristHome(m) { panel=it }
                m.page == Page.LIBRARY -> WristLibrary(m,back)
                m.page == Page.SETTINGS -> WristSettings(m,back) { panel=it }
                m.page == Page.STATS -> WristStats(m,back)
                current == null -> WristFinished(m,back)
                else -> WristReview(m,current,m.round!!,back)
            }
        }
        val text = when {
            dragging -> "松开以导入题图"
            m.importing -> "正在导入…"
            n?.undo == null -> n?.message
            else -> null
        }
        if (text != null && !m.overlay) Box(Modifier.align(Alignment.TopCenter).padding(top=if (isRound) (screen.height*.13f).dp else 3.dp)
            .fillMaxWidth(if (isRound) .72f else .92f).clip(pill).background(palette.inverse)
            .semantics { liveRegion=LiveRegionMode.Polite }.padding(vertical=5.dp,horizontal=8.dp)) {
            Label(text,11,570,palette.onInverse,Modifier.fillMaxWidth(),lines=3,align=TextAlign.Center)
        }
    }
}

@Composable private fun WristHome(m: StudyModel, open: (WristPanel) -> Unit) {
    val empty = m.stats.total == 0
    val context = LocalContext.current
    val clock by produceState("",context) {
        val format = android.text.format.DateFormat.getTimeFormat(context)
        while (true) { value = format.format(java.util.Date()); delay(60000 - System.currentTimeMillis()%60000) }
    }
    WristList {
        item {
            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Label(clock,12,590,palette.muted,height=1.05f)
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Badge("star",if (screen.width<166) 22 else 28,palette.accent,palette.onAccent)
                    Label("Celinium",if (screen.width<166) 18 else 22,720,wristPrimary,spacing=-.045f,lines=1)
                }
                Label(if (empty) "错题盲盒" else "今日到期 "+m.stats.due+" 张",12,520,palette.muted)
            }
        }
        item {
            if (empty) WristPrimary("试试示例","star",!m.importing) { m.importUris(emptyList(),sample=true) }
            else WristPrimary(if (m.current!=null) "继续复习" else if (m.stats.due>0) "开始复习" else "今日已完成","book") {
                if (m.stats.due>0) m.resumeRound() else m.go(Page.REVIEW)
            }
        }
        item { WristButton("导入题图","plus",bg=palette.tonal,fg=palette.onTonal) { open(WristPanel.FILES) } }
        item { WristButton("题库","cards",subtitle="共 "+m.stats.total+" 张") { m.go(Page.LIBRARY) } }
        item { WristButton("统计","stats") { m.go(Page.STATS) } }
        item { WristButton("设置","settings") { m.go(Page.SETTINGS) } }
    }
}

@Composable private fun WristStats(m: StudyModel, back: () -> Unit) {
    val stats = m.stats
    val peak = stats.upcoming.maxOf { it.second }.coerceAtLeast(1)
    WristList("复习统计",back) {
        item { WristNote("共 "+stats.total+" 张 · 今日到期 "+stats.due) }
        item {
            Column(Modifier.fillMaxWidth().background(palette.purple,RoundedCornerShape(20.dp)).padding(10.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Label(stats.studied.toString(),26,780,palette.onPurple)
                Label("今日已复习",12,520,palette.onPurple)
            }
        }
        item { WristTitle("未来 7 天") }
        stats.upcoming.forEach { (date,n) -> item {
            Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                Label(date.monthValue.toString()+"/"+date.dayOfMonth,12,550)
                Box(Modifier.weight(1f).height(7.dp).clip(pill).background(palette.high)) {
                    Box(Modifier.fillMaxWidth(n.toFloat()/peak).fillMaxHeight().background(wristPrimary))
                }
                Label(n.toString(),12,620)
            }
        } }
        if (stats.hardest.isNotEmpty()) item { WristTitle("常忘题") }
        stats.hardest.forEach { card -> item { WristButton(card.label,subtitle="忘过 "+card.progress.lapses+" 次") { m.preview=Preview(card) } } }
    }
}
