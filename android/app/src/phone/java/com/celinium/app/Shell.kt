package com.celinium.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun Celinium(m: StudyModel, dragging: Boolean) {
    val art = m.artwork
    if (!m.ready || art == null) {
        Column(Modifier.fillMaxSize().background(palette.bg).safeDrawingPadding().padding(24.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp, Alignment.CenterVertically),horizontalAlignment=Alignment.CenterHorizontally) {
            if (m.failure == null) {
                CircularProgressIndicator(color=palette.primary)
                Label("正在打开本地题库…")
            } else {
                Label("暂时打不开题库",26,580)
                Label(m.failure.orEmpty(),color=palette.muted,align=TextAlign.Center)
                Action("再试一次",onClick=m::open)
            }
        }
        return
    }
    CeliniumTheme(m.prefs,art) {
        BoxWithConstraints(Modifier.fillMaxSize().background(palette.bg).safeDrawingPadding().imePadding()) {
            val size = WindowSize(maxWidth.value.toInt(),maxHeight.value.toInt())
            CompositionLocalProvider(LocalWindow provides size) {
                BackHandler(enabled=m.canBack) { m.back() }
                val focus = LocalFocusManager.current
                val bottom = size.phone && !m.writing && !WindowInsets.isImeVisible
                val barHeight = when { !bottom -> 0; size.height < 490 -> 48; size.short -> 64; else -> 72 }
                LaunchedEffect(m.page,m.overlay) {
                    if (m.overlay || m.page != Page.LIBRARY) focus.clearFocus()
                }
                Row(Modifier.fillMaxSize().then(if (m.overlay) Modifier.clearAndSetSemantics { } else Modifier)) {
                    if (!size.phone) NavigationRail(m)
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (size.phone && !m.writing && !(m.studying && size.height < 610)) TopBar(m)
                        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp),contentAlignment=Alignment.TopCenter) {
                            val page = m.page
                            key(page, m.writing) {
                                val motion = LocalMotion.current
                                val shown = remember { Animatable(if (motion) 0f else 1f) }
                                LaunchedEffect(motion) {
                                    if (motion) shown.animateTo(1f,tween(290,easing=curve)) else shown.snapTo(1f)
                                }
                                Box(Modifier.widthIn(max=if (page == Page.HOME) 10000.dp else 1520.dp).fillMaxSize()
                                    .graphicsLayer { alpha = .48f+.52f*shown.value; translationY = 9.dp.toPx()*(1-shown.value) }) {
                                    when {
                                        m.writing -> Writer(m,m.editor!!)
                                        page == Page.HOME -> Home(m)
                                        page == Page.LIBRARY -> Catalogue(m)
                                        page == Page.STATS -> StatsPage(m)
                                        page == Page.SETTINGS -> SettingsPage(m)
                                        m.current != null -> Study(m,m.current!!,m.round!!)
                                        else -> Completed(m)
                                    }
                                }
                            }
                        }
                        if (bottom) BottomBar(m,barHeight)
                    }
                }
                Overlays(m)
                if (dragging) Box(Modifier.fillMaxSize().background(palette.scrim),contentAlignment=Alignment.Center) {
                    Column(Modifier.clip(RoundedCornerShape(42.dp)).background(palette.tonal).padding(42.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=gap) {
                        Glyph("inbox",palette.primary,54); Label("松开以导入题图",26,620,palette.onTonal)
                    }
                }
                if (m.confirm == null && m.draftToRestore == null && m.zoom == null && m.preview == null) m.notice?.let { notice ->
                    key(notice) {
                        LaunchedEffect(notice) {
                            delay(if (notice.undo == null) 4600 else 7000)
                            if (m.notice === notice) m.notice = null
                        }
                        val above = m.studying && !m.overlay && size.height >= 490
                        val lowerMargin = when { m.writing -> 100; m.overlay -> 94; m.studying && !above -> 78; size.phone -> 16; else -> 24 }
                        Box(Modifier.fillMaxSize().padding(start=if (size.phone) 12.dp else 100.dp,end=12.dp,
                            top=if (size.phone && size.height >= 610) 78.dp else 12.dp,bottom=(lowerMargin + if (m.overlay) 0 else barHeight).dp),
                            contentAlignment=if (above) Alignment.TopCenter else Alignment.BottomCenter) {
                            Row(Modifier.widthIn(max=550.dp).clip(RoundedCornerShape(18.dp)).background(palette.inverse)
                                .heightIn(min=56.dp).padding(start=20.dp,end=if (notice.undo != null) 6.dp else 20.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },verticalAlignment=Alignment.CenterVertically) {
                                Label(notice.message,if (size.phone) 14 else 15,480,palette.onInverse,
                                    Modifier.weight(1f,fill=false).padding(vertical=10.dp),lines=4)
                                if (notice.undo != null) Action("撤销",kind=Kind.TEXT,weight=680,tint=palette.inversePrimary,onClick=notice.undo)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun TopBar(m: StudyModel) {
    Row(Modifier.fillMaxWidth().height(if (screen.short) 56.dp else 64.dp),verticalAlignment=Alignment.CenterVertically) {
        Spacer(Modifier.width(20.dp))
        Label("Celinium",21,560,modifier=Modifier.clip(corner).clickable(role=Role.Button) { m.go(Page.HOME) }
            .padding(vertical=13.dp),spacing=-.04f)
        Spacer(Modifier.weight(1f))
        val c = palette
        IconAction(if (c.dark) "sun" else "moon", if (c.dark) "切换到浅色模式" else "切换到深色模式") {
            m.configure { it.copy(theme=if (c.dark) Appearance.LIGHT else Appearance.DARK) }
        }
        if (m.studying) IconAction("plus","导入题图",enabled=!m.importing,onClick=LocalInputs.current.files)
        IconAction("search","搜索题库") { m.go(Page.LIBRARY,true) }
    }
}

@Composable private fun BottomBar(m: StudyModel, height: Int) {
    Row(Modifier.fillMaxWidth().height(height.dp).background(palette.rail).selectableGroup()
        .padding(horizontal=4.dp), verticalAlignment=Alignment.CenterVertically) {
        for (page in Page.entries) Destination(m,page,Modifier.weight(1f).fillMaxHeight(),height == 48)
    }
}

@Composable private fun Destination(m: StudyModel, page: Page, modifier: Modifier, horizontal: Boolean = false) {
    val selected = page == m.page
    val c = palette
    val duration = if (LocalMotion.current) 300 else 0
    val fg by animateColorAsState(if (selected) c.onTonal else c.muted,tween(duration),label="导航图标")
    val progress by animateFloatAsState(if (selected) 1f else 0f,tween(duration,easing=curve),label="导航指示器")
    val target = modifier.clip(RoundedCornerShape(18.dp)).selectable(selected,role=Role.Tab) { m.go(page) }
    val glyph: @Composable () -> Unit = {
        Box(Modifier.width(if (horizontal) 40.dp else 56.dp).height(31.dp),contentAlignment=Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { scaleX = .42f+.58f*progress; alpha=progress }.background(c.tonal,pill))
            Glyph(page.icon,fg,23,selected)
            val due = m.stats.due
            if (page == Page.REVIEW && due > 0) {
                Label(if (due > 99) "99+" else due.toString(),10,680,c.bg,
                    Modifier.align(Alignment.TopEnd).offset(x=if (horizontal) 4.dp else 0.dp,y=(-3).dp)
                        .clip(pill).background(c.danger).widthIn(min=16.dp).padding(horizontal=4.dp,vertical=1.dp)
                        .clearAndSetSemantics { contentDescription = "$due 张待复习" },align=TextAlign.Center)
            }
        }
    }
    val label: @Composable () -> Unit = { Label(page.title,13,if (selected) 700 else 480,fg,lines=1) }
    if (horizontal) Row(target,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
        glyph(); label()
    } else Column(target,horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterVertically)) {
        glyph(); label()
    }
}

@Composable private fun NavigationRail(m: StudyModel) {
    val c = palette
    val short = screen.height <= 620
    Column(Modifier.width(88.dp).fillMaxHeight().background(c.rail).verticalScroll(rememberScrollState())
        .heightIn(min=screen.height.dp).padding(vertical=if (short) 8.dp else 18.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween) {
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Action(icon="search",desc="搜索题库",surface=c.accent,tint=c.onAccent,radius=16) { m.go(Page.LIBRARY,true) }
            Column(Modifier.selectableGroup().padding(vertical=if (short) 12.dp else 22.dp),
                verticalArrangement=Arrangement.spacedBy(if (short) 3.dp else 12.dp)) {
                for (page in Page.entries) Destination(m,page,Modifier.width(80.dp).height(60.dp))
            }
        }
        val reduced = LocalReduced.current
        val playing = LocalMotion.current
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            for (motion in listOf(true,false)) {
                val title = if (motion) (if (reduced) "系统已开启减少动态效果" else if (playing) "暂停动效" else "开启动效")
                    else if (c.dark) "切换到浅色模式" else "切换到深色模式"
                val icon = if (motion) (if (playing) "pause" else "play") else if (c.dark) "sun" else "moon"
                Box(Modifier.size(56.dp).padding(3.dp).clip(pill).border(1.dp,c.outline,pill)
                    .semantics { contentDescription=title; toggleableState = androidx.compose.ui.state.ToggleableState(if (motion) playing else c.dark) }
                    .clickable(role=Role.Switch,enabled=!motion || !reduced) {
                        if (motion) m.configure { it.copy(motion=!it.motion) }
                        else m.configure { it.copy(theme=if (c.dark) Appearance.LIGHT else Appearance.DARK) }
                    },contentAlignment=Alignment.Center) { Glyph(icon,c.muted,22) }
            }
        }
    }
}
