package com.celinium.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
                LaunchedEffect(size.phone) { if (!size.phone) m.drawer = false }
                LaunchedEffect(m.page,m.drawer,m.overlay) {
                    if (m.drawer || m.overlay || m.page != Page.LIBRARY) focus.clearFocus()
                }
                Row(Modifier.fillMaxSize().then(if (m.drawer || m.overlay) Modifier.clearAndSetSemantics { } else Modifier)) {
                    if (!size.phone) Navigation(m,false)
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (size.phone) TopBar(m)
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
                    }
                }
                if (size.phone) {
                    val ms = if (LocalMotion.current) 300 else 0
                    AnimatedVisibility(m.drawer,enter=fadeIn(tween(ms)),exit=fadeOut(tween(ms))) {
                        Box(Modifier.fillMaxSize().background(palette.scrim).clickable(null,null,onClick={ m.drawer=false }))
                    }
                    AnimatedVisibility(m.drawer,enter=slideInHorizontally(tween(ms,easing=curve)) { -it },
                        exit=slideOutHorizontally(tween(ms,easing=curve)) { -it }) { Navigation(m,true) }
                }
                Overlays(m)
                if (dragging) Box(Modifier.fillMaxSize().background(palette.scrim),contentAlignment=Alignment.Center) {
                    Column(Modifier.clip(RoundedCornerShape(42.dp)).background(palette.tonal).padding(42.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=gap) {
                        Glyph("inbox",palette.primary,54); Label("松开以导入题图",26,620,palette.onTonal)
                    }
                }
                if (!m.drawer && m.confirm == null && m.draftToRestore == null && m.zoom == null && m.preview == null) m.notice?.let { notice ->
                    key(notice) {
                        LaunchedEffect(notice) {
                            delay(if (notice.undo == null) 4600 else 7000)
                            if (m.notice === notice) m.notice = null
                        }
                        val above = m.studying && !m.overlay && size.height >= 490
                        val lowerMargin = when { m.writing -> 100; m.overlay -> 94; m.studying && !above -> 78; size.phone -> 16; else -> 24 }
                        Box(Modifier.fillMaxSize().padding(start=if (size.phone) 12.dp else 100.dp,end=12.dp,
                            top=if (size.phone) 78.dp else 18.dp,bottom=lowerMargin.dp),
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
        IconAction("menu","打开导航") { m.drawer = true }
        Label("Celinium",21,560,modifier=Modifier.clip(corner).clickable(role=Role.Button) { m.go(Page.HOME) }
            .padding(vertical=13.dp),spacing=-.04f)
        Spacer(Modifier.weight(1f))
        if (m.studying) IconAction("plus","导入题图",enabled=!m.importing,onClick=LocalInputs.current.files)
        IconAction("search","搜索题库") { m.go(Page.LIBRARY,true) }
    }
}

@Composable private fun Navigation(m: StudyModel, drawer: Boolean) {
    val c = palette
    val size = screen
    val top = if (drawer || size.height <= 620) 8 else 18
    val pad = if (drawer) 16 else 0
    val width = if (drawer) minOf(336,size.width-56).coerceAtLeast(180) else 88
    val shape = RoundedCornerShape(topEnd=if (drawer) 28.dp else 0.dp,bottomEnd=if (drawer) 28.dp else 0.dp)
    Column(Modifier.width(width.dp).fillMaxHeight().clip(shape).background(c.rail)
        .verticalScroll(rememberScrollState()).heightIn(min=size.height.dp).padding(horizontal=pad.dp,vertical=top.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween) {
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            if (drawer) Row(Modifier.fillMaxWidth().padding(start=16.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Label("Celinium",24,580,modifier=Modifier.weight(1f),spacing=-.03f)
                IconAction("close","关闭导航") { m.drawer=false }
            }
            if (drawer) Row(Modifier.fillMaxWidth().height(56.dp).clip(pill).background(c.surface)
                .clickable(role=Role.Button) { m.go(Page.LIBRARY,true) }.padding(horizontal=18.dp),
                horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
                Glyph("search",c.muted); Label("搜索题库",16,550,c.muted)
            } else Action(icon="search",desc="搜索题库",surface=c.accent,tint=c.onAccent,radius=16) { m.go(Page.LIBRARY,true) }
            Column(Modifier.padding(vertical=if (drawer || size.height <= 620) 12.dp else 22.dp),
                verticalArrangement=Arrangement.spacedBy(if (drawer) 4.dp else if (size.height <= 620) 3.dp else 12.dp)) {
                Page.entries.filter { it != Page.REVIEW || m.data.cards.isNotEmpty() }.forEach { page ->
                    val selected = page == m.page
                    val fg = if (selected) c.onTonal else c.muted
                    val bg by animateColorAsState(if (selected) c.tonal else Color.Transparent,tween(if (LocalMotion.current) 270 else 0),label="导航状态")
                    val control = Modifier.semantics { this.selected = selected }.clickable(role=Role.Tab) { m.go(page) }
                    val glyph: @Composable () -> Unit = {
                        Box(Modifier.width(if (drawer) 24.dp else 56.dp).height(32.dp)
                            .background(if (drawer) Color.Transparent else bg,pill),contentAlignment=Alignment.Center) {
                            Glyph(page.icon,fg,24,selected)
                            if (page == Page.REVIEW && m.stats.due > 0) {
                                val due = m.stats.due
                                Label(if (due > 99) "99+" else due.toString(),11,650,c.bg,
                                    Modifier.align(Alignment.TopEnd).offset(x=if (drawer) 8.dp else (-4).dp,y=(-3).dp)
                                        .clip(pill).background(c.danger).widthIn(min=17.dp).padding(horizontal=4.dp,vertical=1.dp)
                                        .clearAndSetSemantics { contentDescription = "$due 张待复习" },align=TextAlign.Center)
                            }
                        }
                    }
                    if (drawer) Row(Modifier.fillMaxWidth().height(56.dp).clip(pill).background(bg).then(control).padding(horizontal=18.dp),
                        horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
                        glyph(); Label(page.title,16,if (selected) 680 else 480,fg)
                    } else Column(Modifier.width(80.dp).height(60.dp).clip(RoundedCornerShape(14.dp)).then(control).padding(2.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        glyph(); Label(page.title,13,if (selected) 680 else 480,fg)
                    }
                }
            }
        }
        val reduced = LocalReduced.current
        val playing = LocalMotion.current
        Column(Modifier.padding(bottom=if (drawer) 12.dp else 0.dp),verticalArrangement=Arrangement.spacedBy(if (drawer) 2.dp else 4.dp)) {
            for (motion in listOf(true,false)) {
                val title = if (motion) (if (reduced) "系统已开启减少动态效果" else if (playing) "暂停动效" else "开启动效")
                    else if (c.dark) "切换到浅色模式" else "切换到深色模式"
                val icon = if (motion) (if (playing) "pause" else "play") else if (c.dark) "sun" else "moon"
                val outer = if (drawer) {
                    val a = if (motion) 24.dp else 6.dp; val b = if (motion) 6.dp else 24.dp
                    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(a,a,b,b)).background(c.surface)
                } else Modifier.size(56.dp).padding(3.dp).clip(pill).border(1.dp,c.outline,pill)
                Row(outer.semantics { contentDescription=title; toggleableState = androidx.compose.ui.state.ToggleableState(if (motion) playing else c.dark) }
                    .clickable(role=Role.Switch,enabled=!motion || !reduced) {
                        if (motion) m.configure { it.copy(motion=!it.motion) }
                        else m.configure { it.copy(theme=if (c.dark) Appearance.LIGHT else Appearance.DARK) }
                    }.padding(horizontal=if (drawer) 18.dp else 0.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=if (drawer) Arrangement.spacedBy(16.dp) else Arrangement.Center) {
                    Glyph(icon,c.muted,22); if (drawer) Label(title,16,550,c.muted,lines=1)
                }
            }
        }
    }
}
