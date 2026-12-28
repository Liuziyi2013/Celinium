package com.celinium.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable internal fun ImportAction(m: StudyModel, large: Boolean = false, icon: Boolean = !large) {
    val s = screen
    Action(if (m.importing) "导入中…" else "导入题图", if (icon) "plus" else null,
        modifier=if (large && !s.phone) Modifier.widthIn(min=224.dp) else Modifier,enabled=!m.importing,
        tall=if (large) (if (s.phone) 72 else 80) else 56,
        size=if (large) (if (s.phone) 21 else 24) else if (s.phone) 15 else 16,
        pad=when { large && s.phone -> (s.width*.07f).roundToInt().coerceIn(22,42); large -> 48; s.tiny -> 10; s.width <= 1050 -> 16; else -> 24 },
        onClick=LocalInputs.current.files)
}

@Composable internal fun Home(m: StudyModel) {
    val s = screen
    val c = palette
    val input = LocalInputs.current
    val playing = LocalMotion.current
    val summary = m.stats
    val active = m.current != null
    val round = m.round
    val message = when {
        active -> "本轮还有 ${round!!.queue.size} 张错题待复习。先自己解一遍，再揭晓答案。"
        summary.due > 0 -> "今天还有 ${summary.due} 张题图到期。每轮最多复习 ${m.prefs.limit} 张。"
        summary.next != null -> "今天的复习已完成。下次复习在 ${summary.next.longDate()}。"
        else -> "拍下错题，遮住答案，再独立做一遍。每次评分后，自动安排下次复习。"
    }
    val copy: @Composable (Modifier) -> Unit = { mod ->
        val pad = when { s.width <= 375 -> 24; s.phone -> 32; s.width <= 1050 -> 44; else -> 56 }
        val titleSize = when { s.phone -> (s.width*.12f).roundToInt().coerceIn(45,65); s.width <= 1050 -> 72; s.wide -> 96; else -> 88 }
        val bodySize = when { s.phone -> 16; s.width <= 1050 -> 20; else -> 22 }
        Column(mod.clip(corner).background(c.surface).padding(pad.dp),verticalArrangement=Arrangement.Center) {
            Heading("Celinium",titleSize,500)
            Spacer(Modifier.height(16.dp))
            Label(message,bodySize,modifier=Modifier.widthIn(max=if (s.wide) 484.dp else 1600.dp),height=if (s.width <= 1050) 1.5f else 1.36f)
            Spacer(Modifier.height(if (s.phone) 24.dp else 26.dp))
            FlowRow(horizontalArrangement=gap,verticalArrangement=gap,itemVerticalAlignment=Alignment.CenterVertically) {
                if (active || summary.due > 0) {
                    val resume = active && (round!!.done.isNotEmpty() || m.revealed)
                    Action(if (resume) "继续复习" else "开始复习",modifier=if (s.phone) Modifier else Modifier.widthIn(min=224.dp),
                        size=if (s.phone) 21 else 24,tall=if (s.phone) 72 else 80,
                        pad=if (s.phone) (s.width*.07f).roundToInt().coerceIn(22,42) else 48,onClick=m::resumeRound)
                } else ImportAction(m,true)
                val sample = summary.total == 0
                val add = active || summary.due > 0
                Action(if (add) "导入题图" else if (sample) "试试示例" else "查看题库",
                    when {s.width <= 375 -> null; add -> "plus"; else -> "forward"},Kind.TEXT,
                    enabled=!m.importing,trailing=true,size=if (s.phone) 16 else 18,pad=if (s.phone) 10 else 22) {
                    when { add -> input.files(); sample -> m.importUris(emptyList(),sample=true); else -> m.go(Page.LIBRARY) }
                }
            }
        }
    }
    val art: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.clip(RoundedCornerShape(if (s.wide) 24.dp else 16.dp))) {
            Film(s.wide || s.phone,playing)
            val reduced = LocalReduced.current
            Box(Modifier.align(Alignment.BottomEnd).size(56.dp),contentAlignment=Alignment.Center) {
                Box(Modifier.size(40.dp).background(c.accent,pill))
                Action(icon=if (playing) "pause" else "play",kind=Kind.ICON,desc=if (reduced) "系统已开启减少动态效果" else if (playing) "暂停动效" else "开启动效",
                    enabled=!reduced,tint=c.onAccent,iconSize=17) { m.configure { it.copy(motion=!it.motion) } }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
        if (s.wide) Row(Modifier.fillMaxWidth().heightIn(min=544.dp).height(IntrinsicSize.Min),horizontalArrangement=gap) {
            copy(Modifier.weight(1f).fillMaxHeight()); art(Modifier.weight(1f).fillMaxHeight())
        } else {
            copy(Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); art(Modifier.fillMaxWidth().aspectRatio(2f))
        }
        Spacer(Modifier.height(when { s.phone -> 56.dp; s.width <= 1050 -> 64.dp; else -> 112.dp }))
        Column(Modifier.widthIn(max=1376.dp).fillMaxWidth().padding(horizontal=when { s.width <= 850 -> 0.dp; s.width <= 1050 -> 24.dp; else -> 80.dp })) {
            IntakeHeading()
            val cols = when { s.width <= 550 -> 1; s.width <= 850 -> 2; else -> 3 }
            val entries = listOf(
                Triple("files","选择图片","从相册或文件多选图片，也可以分享至 Celinium。"),
                Triple("paste","粘贴截图","复制一张题图，回到应用粘贴截图。"),
                Triple("inbox","打开收件箱","选择本机文件夹，自动收录收到的题图。")
            )
            Column(verticalArrangement=gap) {
                entries.chunked(cols).forEach { chunk ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=gap) {
                        chunk.forEach { (id,title,desc) ->
                            MorphCard(Modifier.weight(1f).fillMaxHeight(),onClick={
                                when (id) {"files" -> input.files(); "paste" -> input.paste(); else -> m.sheet=Sheet.INBOX }
                            }) { shape ->
                                Illustration(id,Modifier.fillMaxWidth().aspectRatio(2f).clip(shape))
                                Column(Modifier.padding(if (!s.phone && s.width <= 1050) 18.dp else 24.dp),verticalArrangement=gap) {
                                    Label(title,if (!s.phone && s.width <= 1050) 21 else 24,520)
                                    Label(desc,16,400,c.muted,height=1.5f)
                                }
                            }
                        }
                        repeat(cols-chunk.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=40.dp,bottom=56.dp,start=8.dp,end=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
                Glyph("lock",c.muted,18); Label("资料默认保存在本机，可在设置中开启同步",14,400,c.muted,align=TextAlign.Center)
            }
        }
    }
}
@Composable private fun IntakeHeading() {
    val transition = if (LocalMotion.current) rememberInfiniteTransition(label="收录标题") else null
    val animated = transition?.animateFloat(515f,610f,infiniteRepeatable(tween(3000,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="标题字重")
    val weight = remember(animated) { derivedStateOf { animated?.value?.let { (it/5).roundToInt()*5 } ?: 515 } }
    Label("收录错题",when { screen.phone -> 36; screen.wide -> 57; else -> 48 },weight.value,
        modifier=Modifier.padding(24.dp).semantics { heading() },spacing=-.03f,height=1.22f)
}

@Composable internal fun PageHeader(m: StudyModel) {
    val s = screen
    val library = m.page == Page.LIBRARY
    val (title,description,id) = when (m.page) {
        Page.STATS -> Triple("学习统计",m.today.longDate(),"stats")
        Page.SETTINGS -> Triple("设置","调整每轮题量、外观和动效。","settings")
        else -> Triple("我的题库","按文件名查找原题和手写过程。","library")
    }
    val minHeight = if (s.phone) 0 else if (s.height <= 620) 138 else (s.width*.157f).roundToInt().coerceIn(170,238)
    Row(Modifier.fillMaxWidth().heightIn(min=minHeight.dp).height(IntrinsicSize.Min),horizontalArrangement=gap) {
        Row(Modifier.weight(if (s.width <= 1000) 1.6f else 1.22f).fillMaxHeight().clip(corner).background(palette.surface)
            .padding(horizontal=if (s.tiny) 16.dp else s.headerPadding.dp,vertical=24.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
            Column(Modifier.weight(1f)) {
                Heading(title,if (s.tiny && library) 28 else s.titleSize)
                if (!library || !s.phone) {
                    Spacer(Modifier.height(if (s.phone) 8.dp else 12.dp))
                    Label(description,if (s.phone) 15 else if (s.width <= 1000) 16 else 18,height=1.5f)
                }
            }
            if (library) ImportAction(m,icon=!s.tiny)
        }
        if (!s.phone) Illustration(id,Modifier.weight(1f).fillMaxHeight().clip(corner))
    }
}
