package com.celinium.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable internal fun Overlays(m: StudyModel) {
    // Keep the active editor mounted under its discard prompt and the preview under zoom.
    val hidden = m.confirm != null || m.zoom != null || m.draftToRestore != null
    val layer = if (hidden) Modifier.clearAndSetSemantics { } else Modifier
    Box(layer) {
        if (m.preview == null) m.sheet?.let { StorageSheet(m,it) }
        m.preview?.let { PreviewSheet(m,it) }
        m.editor?.takeIf { it.masking }?.let { MaskSheet(m,it) }
    }
    m.zoom?.let { ImageViewer(m,it) }
    m.draftToRestore?.let { draft ->
        val kind = if (draft.masks == null) "手写过程" else "遮挡修改"
        Prompt("继续上次编辑？", "「"+m.data.cards[draft.key]?.label+"」有未保存的"+kind+"。",
            "继续编辑", "放弃草稿", false, !m.busy, { m.recover(true) }, { m.recover(false) })
    }
    m.confirm?.let { question ->
        Prompt(question.title, question.body, question.accept, "取消", true, !m.busy,
            { m.confirm = null; question.action() }, { m.confirm = null })
    }
}

/** A compact dialog for choices, or a wide work surface for images. Only the scrim dismisses. */
@Composable internal fun SheetSurface(title: String, width: Int, close: (() -> Unit)?,
                                      expand: Boolean = false, heightLimit: Float? = null, content: @Composable ColumnScope.() -> Unit) {
    val tight = screen.height < 490 || screen.tiny
    val edge = if (expand && (screen.phone || tight)) 6 else if (screen.phone || tight) 14 else 28
    val padding = if (expand && (screen.phone || tight)) 10 else if (tight || screen.phone) 18 else 28
    Box(Modifier.fillMaxSize(), contentAlignment = if (heightLimit == null) Alignment.Center else Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().background(palette.scrim).pointerInput(close != null) {
            detectTapGestures { close?.invoke() }
        })
        Column(Modifier.padding(edge.dp).widthIn(max = width.dp).fillMaxWidth()
            .then(if (heightLimit != null) Modifier.height(heightLimit.dp) else if (expand) Modifier.fillMaxHeight() else Modifier)
            .clip(RoundedCornerShape(28.dp)).background(palette.surface)
            .semantics { dialog(); paneTitle = title }
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(padding.dp), verticalArrangement = gap, content = content)
    }
}

@Composable internal fun SheetHeader(title: String, subtitle: String = "", closeLabel: String = "关闭", close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(title, if (screen.phone || screen.height < 490) 22 else 28, 600,
                modifier = Modifier.semantics { heading() }, lines = 1)
            if (subtitle.isNotEmpty() && screen.height >= 490) Label(subtitle, 14, color = palette.muted, lines = 2)
        }
        IconAction("close", closeLabel, onClick = close)
    }
}

@Composable private fun Prompt(title: String, body: String, accept: String, cancel: String, danger: Boolean,
                               enabled: Boolean, onAccept: () -> Unit, onCancel: () -> Unit) {
    SheetSurface(title, 480, if (danger) onCancel else null) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = gap) {
            if (screen.height > 400) Box(Modifier.size(52.dp).background(if (danger) palette.dangerBg else palette.tonal, pill),
                contentAlignment = Alignment.Center) {
                Glyph(if (danger) "bin" else "refresh", if (danger) palette.danger else palette.onTonal)
            }
            Label(title, 24, 590, modifier = Modifier.semantics { heading() })
            Label(body, 16, color = palette.muted, height = 1.5f)
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            Action(cancel, kind = Kind.TEXT, enabled = enabled, onClick = onCancel)
            Action(accept, kind = if (danger) Kind.DELETE else Kind.FILL, enabled = enabled, onClick = onAccept)
        }
    }
}

@Composable private fun MaskSheet(m: StudyModel, edit: Editor) {
    val close = { m.requestCloseEditor() }
    val compact = screen.phone || screen.height < 490
    val n = edit.masks.size
    val previewHeight = ((screen.width - 80).coerceIn(100, 1040) / edit.card.ratio + 64f).coerceAtLeast(262f)
    SheetSurface("局部遮挡", 1100, close, expand = true, heightLimit = previewHeight + if (compact) 224f else 276f) {
        SheetHeader("局部遮挡", "在原图上拖动，框选需要遮住的答案。", "关闭遮挡编辑", close)
        Frame(m, edit.card, Modifier.weight(1f).fillMaxWidth().clip(corner).background(palette.high).padding(4.dp), editor = edit)
        if (screen.height >= 490) Label(if (n == 0) "未选区域。保存后将模糊整张题图。" else "已选 $n / 64 处。点选可移除，清空后保存可恢复整图模糊。",
            14, color = palette.muted, modifier = Modifier.padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
            Action("清空", if (compact) null else "refresh", Kind.TEXT, desc = "清空遮挡", pad = if (compact) 4 else 16,
                enabled = n > 0 && !m.busy, onClick = m::clearEdit)
            Action("撤销", if (compact) null else "undo", Kind.TEXT, desc = "撤销遮挡", pad = if (compact) 4 else 16,
                enabled = edit.dirty && !m.busy, onClick = m::undoEdit)
            Spacer(Modifier.weight(1f))
            Action("取消", kind = if (compact) Kind.TEXT else Kind.OUTLINE, pad = if (compact) 6 else 20, enabled = !m.busy, onClick = close)
            Action("保存遮挡", pad = if (compact) 12 else 24, enabled = !m.busy && !edit.pointerDown, onClick = m::saveEdit)
        }
    }
}

@Composable private fun PreviewSheet(m: StudyModel, preview: Preview) {
    val card = preview.card
    val p = card.progress
    val close = { m.preview = null }
    val short = screen.height < 490
    SheetSurface(card.label, 1040, close, expand = true) {
        SheetHeader(card.label, card.key, "关闭预览", close)
        if (card.ink != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ViewTabs(if (preview.process) MediaView.PROCESS else MediaView.QUESTION, preview = true) {
                m.preview = preview.copy(process = it == MediaView.PROCESS)
            }
        }
        Frame(m, card, Modifier.weight(1f).fillMaxWidth().clip(corner).background(palette.high).padding(4.dp),
            process = preview.process, zoomable = true)
        if (!short) {
            FlowRow(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = gap, verticalArrangement = gap) {
                @Composable fun chip(text: String, due: Boolean = false) {
                    Label(text, 13, 540, if (due) palette.onPink else palette.muted,
                        Modifier.background(if (due) palette.pink else palette.highest, pill).padding(horizontal = 12.dp, vertical = 7.dp))
                }
                chip("到期 "+p.due, p.due <= m.today)
                chip("间隔 "+p.interval+" 天")
                chip("忘过 "+p.lapses+" 次")
                chip("连续记住 "+p.reps+" 次")
                if (card.masks.isNotEmpty()) chip(card.masks.size.toString()+" 块遮挡")
            }
            Action("关闭", kind = Kind.TONAL, modifier = Modifier.align(Alignment.End), onClick = close)
        }
    }
}
