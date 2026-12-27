package com.celinium.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

@Composable private fun ReviewHeader(m: StudyModel, r: Round) {
    val phone = screen.phone
    val roomy = screen.width > 1000
    val pad = if (phone) 14 else if (roomy) 32 else 18
    val headerHeight = when {
        phone && screen.short -> 56
        phone -> 78
        roomy && !screen.short -> 128
        else -> 96
    }
    Row(Modifier.fillMaxWidth().height(headerHeight.dp),horizontalArrangement=gap) {
        Row(Modifier.weight(if (phone) 1f else 1.4f).fillMaxHeight().background(palette.surface,corner).padding(horizontal=pad.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Heading("今日复习",if (phone) 23 else if (roomy && !screen.short) 50 else 32)
                if (headerHeight > 56) Label(m.today.longDate(),if (phone) 12 else 15,lines=1)
            }
            if (!phone) {
                IconAction("paste","粘贴截图",enabled=!m.importing,onClick=LocalInputs.current.paste)
                if (roomy) ImportAction(m) else Action(icon="plus",desc="导入题图",enabled=!m.importing,onClick=LocalInputs.current.files)
            }
        }
        Row(Modifier.weight(1f).fillMaxHeight().background(palette.tonal,corner).padding(horizontal=pad.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(if (headerHeight == 56) 4.dp else 10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Label("本轮进度",if (phone) 12 else 15,560,palette.onTonal,Modifier.weight(1f),lines=1)
                    Label(r.done.size.toString(),if (phone) 19 else 26,650,palette.onTonal)
                    Label(" / "+r.total,if (phone) 14 else 18,520,palette.onTonal)
                }
                val fraction = r.done.size.toFloat()/r.total
                Box(Modifier.fillMaxWidth().height(6.dp).clip(pill).background(palette.primary.copy(.24f)).progressSemantics(fraction)) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(palette.primary))
                    Box(Modifier.align(Alignment.CenterEnd).size(6.dp).background(palette.primary,pill))
                }
            }
            if (roomy) { Spacer(Modifier.width(20.dp)); Badge("star",if (screen.short) 60 else 80,palette.primary,palette.onPrimary) }
        }
    }
}

@Composable private fun Identity(card: StudyCard, modifier: Modifier) {
    Column(modifier) {
        Label(card.label,if (screen.phone) 18 else 21,620,lines=1)
        val p = card.progress
        if (!screen.phone) Label("到期 "+p.due+" · 连续记住 "+p.reps+" 次 · 忘过 "+p.lapses+" 次",14,color=palette.muted,lines=1)
    }
}

@Composable private fun ReviewTools(m: StudyModel, card: StudyCard, r: Round) {
    val nav = r.queue.size > 1
    val compact = screen.width < 1000 || screen.height < 490
    val mask = if (card.masks.isEmpty()) "局部遮挡" else "调整遮挡"
    Row(horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        Segment(if (compact) "" else "重做","pen",0,2,description="手写重做") { m.edit(false) }
        Segment(if (compact) "" else mask,"mask",1,2,description=mask,bg=palette.highest) { m.edit(true) }
    }
    if (nav) Row(verticalAlignment=Alignment.CenterVertically) {
        IconAction("left","上一题",Modifier.size(48.dp)) { m.navigate(-1) }
        Label(""+(r.index+1)+" / "+r.queue.size,if (screen.tiny) 12 else 14,550,lines=1)
        IconAction("right","下一题",Modifier.size(48.dp)) { m.navigate(1) }
    }
}

@Composable internal fun ViewTabs(active: MediaView, preview: Boolean = false, modifier: Modifier = Modifier,
                                 change: (MediaView) -> Unit) {
    val items = MediaView.entries.take(if (preview) 2 else 3)
    Row(modifier.widthIn(max=580.dp).fillMaxWidth().background(palette.surface,pill).padding(4.dp),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { i,item ->
            val tight = screen.height < 490
            Segment(item.label,if (screen.phone || tight) null else item.icon,i,items.size,
                Modifier.weight(1f).then(if (tight) Modifier.height(48.dp) else Modifier),active==item,
                fg=palette.onTonal,bg=if (active==item) palette.tonal else Color.Transparent,pad=2,rounded=true) { change(item) }
        }
    }
}

@Composable private fun GradeButton(m: StudyModel, card: StudyCard, r: Round, grade: Grade, modifier: Modifier) {
    val i = grade.ordinal
    val interaction = remember { MutableInteractionSource() }
    val over by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val down by interaction.collectIsPressedAsState()
    val base = listOf(530,700,880)[i]
    val weight by animateIntAsState(if (over || focused || down) (base+120).coerceAtMost(900) else base,tween(if (LocalMotion.current) 200 else 0),label="评分字重")
    val bg = listOf(palette.pink,palette.tonal,palette.primary)[i]
    val fg = listOf(palette.onPink,palette.onTonal,palette.onPrimary)[i]
    val hint = if (grade != Grade.AGAIN) card.progress.rate(grade,m.today).interval.toString()+" 天后"
        else if (r.lastTry) "下轮再练" else "回队尾再练"
    val start = if (down) 16.dp else if (i==0) 40.dp else 6.dp
    val end = if (down) 16.dp else if (i==2) 40.dp else 6.dp
    Row(modifier.fillMaxHeight().clip(RoundedCornerShape(start,end,end,start)).background(bg)
        .clickable(interaction,LocalIndication.current,enabled=!m.busy,role=Role.Button) { m.grade(grade) },
        horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
        if (!screen.phone) Glyph(grade.icon,fg,26,true)
        Column(horizontalAlignment=if (screen.phone) Alignment.CenterHorizontally else Alignment.Start) {
            Label(grade.label,if (screen.phone) 20 else 24,weight/10*10,fg)
            Label(hint,if (screen.phone) 12 else 14,480,fg,lines=1)
        }
        if (screen.width > 1000) Label((i+1).toString(),14,600,fg,Modifier.background(fg.copy(.12f),RoundedCornerShape(6.dp)).padding(6.dp))
    }
}

@Composable internal fun Study(m: StudyModel, card: StudyCard, r: Round) {
    val small = screen.height < (if (screen.phone) 540 else 490)
    val phone = screen.phone
    val tabs = m.revealed && card.ink != null
    val inlineTabs = tabs && small && screen.width >= (if (r.queue.size > 1) 560 else 430)
    val cramped = phone && screen.short && tabs
    val splitTools = phone && !small && !cramped && r.queue.size > 1 && screen.width < 550
    Column(Modifier.fillMaxSize(),verticalArrangement=gap,horizontalAlignment=Alignment.CenterHorizontally) {
        if (!small && !(cramped && screen.height < 650)) ReviewHeader(m,r)
        Row(Modifier.fillMaxWidth().background(palette.surface,corner).padding(horizontal=if (phone || small) 10.dp else 20.dp,vertical=if (small || cramped) 0.dp else 8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
            if (splitTools) Column {
                Identity(card,Modifier.padding(horizontal=4.dp,vertical=4.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) { ReviewTools(m,card,r) }
            } else if (inlineTabs) {
                ReviewTools(m,card,r)
                ViewTabs(m.view, modifier=Modifier.weight(1f)) { m.view=it }
            } else if (phone && screen.width < 480 && r.queue.size > 1) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) { ReviewTools(m,card,r) }
            } else {
                Identity(card,Modifier.weight(1f)); ReviewTools(m,card,r)
            }
        }
        if (tabs && !inlineTabs) ViewTabs(m.view) { m.view=it }
        val stage = Modifier.fillMaxWidth().weight(1f).pointerInput(r) {
            if (r.queue.size > 1) {
                var distance = 0f
                detectHorizontalDragGestures(onDragStart={ distance=0f },onDragEnd={
                    if (abs(distance)>48.dp.toPx()) m.navigate(if (distance<0) 1 else -1)
                }) { change,dx -> change.consume(); distance+=dx }
            }
        }
        if (m.revealed && m.view==MediaView.COMPARE) {
            val half: @Composable (Boolean,Modifier) -> Unit = { process,mod ->
                Panel(mod,if (screen.short) 3 else 6) {
                    Frame(m,card,Modifier.fillMaxWidth().weight(1f),process,zoomable=true)
                    Label(if (process) "我的过程" else "原题",13,550,modifier=Modifier.align(Alignment.CenterHorizontally))
                }
            }
            if (phone && !screen.short) Column(stage,verticalArrangement=gap) { half(false,Modifier.weight(1f));half(true,Modifier.weight(1f)) }
            else Row(stage,horizontalArrangement=gap) { half(false,Modifier.weight(1f));half(true,Modifier.weight(1f)) }
        } else Frame(m,card,stage.clip(corner).background(palette.surface).padding(if (phone) 6.dp else 12.dp),
            process=m.revealed && m.view==MediaView.PROCESS,concealed=!m.revealed,zoomable=m.revealed)
        val height = if (small) 60 else if (screen.short || phone && !m.revealed) 64 else if (phone) 72 else 80
        if (m.revealed) Row(Modifier.fillMaxWidth().height(height.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Grade.entries.forEach { GradeButton(m,card,r,it,Modifier.weight(1f)) }
        } else Row(Modifier.fillMaxWidth().background(palette.surface,pill),verticalAlignment=Alignment.CenterVertically) {
            val local=card.masks.isNotEmpty()
            Spacer(Modifier.width(if (phone) 12.dp else 28.dp)); Glyph(if (local) "mask" else "hide",palette.muted,if (phone) 18 else 24)
            Label(if (local) "已遮住 "+card.masks.size+" 处答案" else "整张题图已模糊",if (phone) 13 else 16,480,palette.muted,Modifier.weight(1f).padding(horizontal=6.dp),lines=2)
            Action("看答案","eye",size=if (phone) 20 else 24,weight=680,tall=height,pad=if (phone) 24 else 62,onClick=m::reveal)
        }
    }
}

@Composable internal fun Writer(m: StudyModel, edit: Editor) {
    val phone = screen.phone
    val landscape = screen.height < 450 && screen.width >= 520
    val tight = screen.tiny || landscape
    val tools: @Composable () -> Unit = {
        val pen = edit.tool == Tool.PEN
        val pad = if (tight) 3 else if (phone) 6 else 18
        Segment("红笔",if (tight) null else "pen",0,2,selected=pen,pad=pad,bg=if (pen) palette.dangerBg else palette.high,
            fg=if (pen) palette.danger else palette.muted) { edit.tool=Tool.PEN }
        Segment("橡皮",if (tight) null else "eraser",1,2,selected=!pen,pad=pad) { edit.tool=Tool.ERASER }
        Action("撤销",if (phone || tight) null else "undo",Kind.TEXT,pad=pad,enabled=edit.dirty,onClick=m::undoEdit)
        Action("清空",if (phone || tight) null else "bin",Kind.WARNING,pad=pad,enabled=edit.dirty,onClick=m::clearEdit)
    }
    Column(Modifier.fillMaxSize(),verticalArrangement=gap) {
        Row(Modifier.fillMaxWidth().background(palette.surface,corner).padding(if (landscape) 4.dp else 8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
            Action("返回","left",Kind.TEXT,pad=6) { m.requestCloseEditor() }
            if (landscape) Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterHorizontally)) {
                tools()
            } else Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Label("手写重做",if (phone) 19 else 26,620,lines=1); Label(edit.card.label,13,color=palette.muted,lines=1)
            }
            Action(if (m.busy) "保存中…" else "保存过程",if (phone || landscape) null else "check",pad=12,enabled=!m.busy,onClick=m::saveEdit)
        }
        if (edit.card.ink!=null) Label("保存将更新已有过程，返回可保留原来的过程。",13,color=palette.muted,modifier=Modifier.align(Alignment.CenterHorizontally))
        Frame(m,edit.card,Modifier.weight(1f).fillMaxWidth().clip(corner).background(palette.surface).padding(6.dp),
            editor=edit,concealed=!edit.revealed && edit.card.masks.isNotEmpty())
        if (!landscape) Row(Modifier.fillMaxWidth().background(palette.surface,corner).padding(8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterHorizontally)) {
            if (screen.width>980) Label("在题图上书写，橡皮只擦除笔迹。",15,color=palette.muted,modifier=Modifier.weight(1f).padding(start=16.dp))
            tools()
        }
    }
}
