package com.celinium.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable internal fun WristLibrary(m: StudyModel,back: () -> Unit) {
    val cards = remember(m.data.cards) { m.data.cards.values.sortedByDescending { it.key } }
    val input = LocalInputs.current
    WristList("题库 · "+cards.size,back) {
        item { WristButton("导入题图","plus",bg=palette.tonal,fg=palette.onTonal,onClick=input.files) }
        if (cards.isEmpty()) item { WristNote("从相册分享图片，或导入已有备份。") }
        items(cards,key={ it.key }) { card ->
            val spec = rememberTransformationSpec()
            Card(onClick={ m.preview=Preview(card) },modifier=Modifier.fillMaxWidth().transformedHeight(this,spec),
                transformation=SurfaceTransformation(spec),contentPadding=PaddingValues(9.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    if (screen.width>=155) Thumbnail(m,card,Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f)) {
                        Label(card.label,13,630,lines=2,height=1.18f)
                        Label(if (card.progress.due<=m.today) "待复习" else card.progress.due.toString(),11,480,wristPrimary,lines=1)
                    }
                }
            }
        }
    }
}

@Composable internal fun WristPreview(m: StudyModel,preview: Preview,back: () -> Unit) {
    val card = preview.card
    WristList(card.label,back) {
        item { Frame(m,card,Modifier.fillMaxWidth().height((faceWidth*.48f).dp),process=preview.process,zoomable=true) }
        item { WristNote("到期 "+card.progress.due+"\n忘过 "+card.progress.lapses+" 次") }
        if (card.ink!=null) item { WristButton(if (preview.process) "原题" else "我的过程","compare") { m.preview=preview.copy(process=!preview.process) } }
        item { WristButton("删除题图","bin",fg=palette.danger) { m.remove(card) } }
    }
}

private fun TransformingLazyColumnScope.undo(m: StudyModel) {
    val undo = m.notice?.undo ?: return
    item { WristButton("撤销评分","undo",bg=palette.tonal,fg=palette.onTonal,onClick=undo) }
}

@Composable private fun WristGrades(m: StudyModel,card: StudyCard,round: Round) {
    val motion = LocalMotion.current
    val compact = screen.width<155
    ButtonGroup(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(0.dp),
        spacing=3.dp,expansionWidth=if (compact) 4.dp else 8.dp) {
        Grade.entries.forEach { grade ->
            val bg = when (grade) { Grade.AGAIN -> palette.pink; Grade.GOOD -> palette.tonal; Grade.EASY -> wristPrimary }
            val fg = when (grade) { Grade.AGAIN -> palette.onPink; Grade.GOOD -> palette.onTonal; Grade.EASY -> palette.onPrimary }
            val detail = if (grade==Grade.AGAIN) (if (round.lastTry) "下轮再练" else "回队尾")
                else card.progress.rate(grade,m.today).interval.toString()+" 天后"
            val interaction = remember { MutableInteractionSource() }
            val width = if (motion) Modifier.animateWidth(interaction) else Modifier
            TextButton(onClick={ m.grade(grade) },enabled=!m.busy,interactionSource=interaction,
                modifier=width.weight(1f).height(touchSize.dp).semantics { stateDescription=detail },
                shapes=if (motion) TextButtonDefaults.animatedShapes() else TextButtonDefaults.shapes(),
                colors=TextButtonDefaults.textButtonColors(containerColor=bg,contentColor=fg)) {
                Label(grade.label,if (compact) 12 else 14,550+grade.ordinal*140,LocalContentColor.current,lines=1)
            }
        }
    }
}

@Composable internal fun WristReview(m: StudyModel,card: StudyCard,round: Round,back: () -> Unit) {
    val process = m.revealed && m.view==MediaView.PROCESS
    val count = round.done.size+1
    key(m.revealed) {
        WristList {
            item {
                Row(Modifier.fillMaxWidth(.86f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally)) {
                    Glyph(if (process) "pen" else if (m.revealed) "eye" else "hide",wristPrimary,15)
                    Label("$count / "+round.total,12,640,wristPrimary,lines=1)
                    if (screen.width>=172) Label(card.label,11,500,palette.muted,Modifier.weight(1f,fill=false),lines=1)
                }
            }
            item {
                val enabled = m.revealed || card.masks.isNotEmpty()
                Frame(m,card,Modifier.fillMaxWidth().height((faceWidth*.40f).dp).clip(RoundedCornerShape(13.dp)).background(wristSurface)
                    .then(if (enabled) Modifier.clickable(role=Role.Button,onClickLabel="放大查看") { m.zoom=Preview(card,process) } else Modifier),
                    process=process,concealed=!m.revealed)
            }
            if (!m.revealed) {
                item { WristPrimary("看答案","eye",!m.busy,m::reveal) }
                undo(m)
                item { WristNote(if (card.masks.isEmpty()) "整张题图已模糊" else "已遮住 "+card.masks.size+" 处答案") }
            } else {
                item { WristGrades(m,card,round) }
                undo(m)
                if (card.ink != null) item { WristButton(if (process) "查看原题" else "我的过程","compare") {
                    m.view=if (process) MediaView.QUESTION else MediaView.PROCESS
                } }
                item { WristButton("放大查看","zoom") { m.zoom=Preview(card,process) } }
            }
            if (round.queue.size > 1) item {
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                    WristIcon("left","上一题") { m.navigate(-1) }
                    Label((round.index+1).toString()+"/"+round.queue.size,12,600)
                    WristIcon("right","下一题") { m.navigate(1) }
                }
            }
            item { WristButton(if (card.masks.isEmpty()) "局部遮挡" else "调整遮挡","mask") { m.edit(true) } }
            item { WristButton("手写重做","pen") { m.edit(false) } }
            item { WristButton("首页","home",onClick=back) }
        }
    }
}

@Composable internal fun WristFinished(m: StudyModel,back: () -> Unit) {
    WristList {
        item { FinishArt(Modifier.fillMaxWidth(.84f).height((faceWidth*.34f).dp).clip(RoundedCornerShape(23.dp))) }
        item { WristTitle(if (m.round?.finished==true) "这一轮，收工！" else "今日已完成") }
        item { WristNote("今天已复习 "+m.stats.studied+" 张") }
        undo(m)
        if (m.stats.due>0) item { WristPrimary("再练一轮","refresh",onClick=m::start) }
        else m.stats.next?.let { date -> item { WristNote("下次复习 "+date) } }
        item { WristButton("查看题库","cards") { m.go(Page.LIBRARY) } }
        item { WristButton("首页","home",onClick=back) }
    }
}

@Composable internal fun WristZoom(m: StudyModel,preview: Preview,back: () -> Unit) {
    val state = remember(preview) { Viewport(preview.card.ratio) }
    val focus = remember { FocusRequester() }
    val hidden = m.preview==null && !m.revealed
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent {
        state.transform(state.scale + it.verticalScrollPixels/120f); true
    }.focusRequester(focus).focusable(),contentAlignment=Alignment.Center) {
        Box(Modifier.fillMaxSize(if (isRound) .77f else 1f).clipToBounds().onSizeChanged(state::resize)
            .pointerInput(state) {
                detectTapGestures(onDoubleTap = { at ->
                    state.transform(if (state.scale>1f) 1f else 2.5f,at-Offset(size.width*.5f,size.height*.5f))
                })
            }.pointerInput(state) {
                detectTransformGestures { focusPoint,pan,factor,_ ->
                    state.transform(state.scale*factor,focusPoint-Offset(size.width*.5f,size.height*.5f),pan)
                }
            }) {
            Frame(m,preview.card,Modifier.fillMaxSize().graphicsLayer {
                scaleX=state.scale; scaleY=state.scale; translationX=state.pan.x; translationY=state.pan.y
            },process=preview.process && !hidden,concealed=hidden)
        }
        WristIcon("close","关闭大图",Modifier.align(if (isRound) Alignment.TopCenter else Alignment.TopEnd).size(38.dp),wristSurface.copy(.85f),onClick=back)
        Label((state.scale*100).roundToInt().toString()+"%",12,620,modifier=Modifier.align(Alignment.BottomCenter)
            .padding(bottom=6.dp).background(wristSurface,pill).clickable { state.transform(1f) }.padding(horizontal=8.dp,vertical=4.dp))
    }
}

@Composable internal fun WristEditor(m: StudyModel,edit: Editor) {
    var tools by remember { mutableStateOf(false) }
    if (tools) {
        androidx.activity.compose.BackHandler { tools=false }
        WristList(if (edit.masking) "遮挡工具" else "手写工具",{ tools=false }) {
            item { WristPrimary(if (edit.masking) "保存遮挡" else "保存过程","check",!m.busy && (edit.masking || edit.dirty)) { m.saveEdit() } }
            if (!edit.masking) item { WristButton(if (edit.tool==Tool.PEN) "使用橡皮" else "使用红笔",if (edit.tool==Tool.PEN) "eraser" else "pen") {
                edit.tool=if (edit.tool==Tool.PEN) Tool.ERASER else Tool.PEN; tools=false
            } }
            item { WristButton("撤销","undo",enabled=edit.dirty) { m.undoEdit(); tools=false } }
            item { WristButton("清空","bin") { m.clearEdit(); tools=false } }
            item { WristButton("退出编辑","close",fg=palette.danger) { m.requestCloseEditor() } }
        }
    } else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        val size = minOf((faceWidth*.20f).dp,42.dp)
        Frame(m,edit.card,Modifier.fillMaxWidth(if(isRound) .82f else .96f).fillMaxHeight(.56f),editor=edit,
            concealed=!edit.masking && !edit.revealed && edit.card.masks.isNotEmpty())
        WristIcon("menu","编辑工具",Modifier.align(Alignment.TopCenter).size(size)) { tools=true }
        WristIcon("check",if(edit.masking) "保存遮挡" else "保存过程",Modifier.align(Alignment.BottomCenter).size(size),
            wristPrimary,palette.onPrimary,!m.busy && (edit.masking || edit.dirty),m::saveEdit)
    }
}
