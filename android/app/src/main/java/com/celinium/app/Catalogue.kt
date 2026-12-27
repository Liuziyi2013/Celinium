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
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp

@Composable internal fun Catalogue(m: StudyModel) {
    val focus=LocalFocusManager.current
    val request=remember { FocusRequester() }
    val focused = m.searchFocused
    DisposableEffect(m) { onDispose { m.searchFocused = false } }
    val grid=rememberLazyGridState()
    val all=remember(m.data.cards) { m.data.cards.values.sortedByDescending { it.key } }
    val query=m.query.trim()
    val rows=remember(all,query) { all.filter { it.key.contains(query,true) } }
    LaunchedEffect(query) { grid.scrollToItem(0) }
    LaunchedEffect(m.focusSearch) {
        if (m.focusSearch) {
            grid.scrollToItem(0)
            withFrameNanos { }
            request.requestFocus()
            m.focusSearch = false
        }
    }
    LazyVerticalGrid(GridCells.Adaptive(284.dp),state=grid,verticalArrangement=gap,horizontalArrangement=gap,contentPadding=PaddingValues(bottom=24.dp)) {
        item(span={GridItemSpan(maxLineSpan)}) { PageHeader(m) }
        item(span={GridItemSpan(maxLineSpan)}) {
            Row(Modifier.fillMaxWidth().height(60.dp).clip(pill).background(if (focused) palette.bg else palette.surface)
                .then(if (focused) Modifier.border(2.dp,palette.primary,pill) else Modifier)
                .clickable { request.requestFocus() }.padding(start=20.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
                Glyph("search",palette.muted)
                BasicTextField(m.query,{ m.query=it },Modifier.weight(1f).focusRequester(request).onFocusChanged { m.searchFocused=it.isFocused }
                    .semantics { contentDescription="按文件名搜索题图" },singleLine=true,
                    textStyle=TextStyle(fontFamily=chord(400),fontSize=16.sp,color=palette.ink),cursorBrush=SolidColor(palette.primary),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={ focus.clearFocus() })) { field ->
                    Box { if (m.query.isEmpty()) Label("搜索题图文件名",color=palette.muted); field() }
                }
                if (m.query.isNotEmpty()) IconAction("close","清除搜索") { m.query="";request.requestFocus() }
            }
        }
        if (rows.isEmpty()) item(span={GridItemSpan(maxLineSpan)}) {
            Column(Modifier.fillMaxWidth().background(palette.surface,corner).padding(vertical=38.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=gap) {
                Badge("cards",80,palette.purple,palette.onPurple)
                Subheading(if (query.isBlank()) "题库还是空的" else "没有找到匹配的题图")
                Label(if (query.isBlank()) "可从相册分享图片，或粘贴截图。" else "换个文件名关键词试试。",15,color=palette.muted)
                if (query.isNotBlank()) Action("清除搜索",kind=Kind.TONAL) { m.query="" }
                else Row(horizontalArrangement=gap) { ImportAction(m);Action("粘贴截图","paste",Kind.OUTLINE,onClick=LocalInputs.current.paste) }
            }
        } else item(span={GridItemSpan(maxLineSpan)}) {
            Label(if (query.isEmpty()) "全部题图 · "+all.size+" 张" else "共找到 "+rows.size+" 张题图",21,590,modifier=Modifier.padding(16.dp))
        }
        items(rows,key={it.key}) { card ->
            val p=card.progress
            val due=p.due<=m.today
            val open={ focus.clearFocus(); m.preview=Preview(card) }
            Column(Modifier.clip(corner).background(palette.surface)) {
                Thumbnail(m,card,Modifier.fillMaxWidth().aspectRatio(1.9f).clip(corner).semantics { contentDescription="查看 "+card.label }.clickable(onClick=open))
                Column(Modifier.padding(start=22.dp,end=14.dp,top=18.dp,bottom=8.dp),verticalArrangement=gap) {
                    Row(horizontalArrangement=gap,verticalAlignment=Alignment.CenterVertically) {
                        Label(if (due) "待复习" else p.due.toString()+" 到期",14,520,if (due) palette.onPink else palette.muted,
                            if (due) Modifier.background(palette.pink,pill).padding(horizontal=12.dp,vertical=5.dp) else Modifier)
                        if (card.ink!=null) Label("有过程",14,530,palette.onBlue,Modifier.background(palette.blue,pill).padding(horizontal=12.dp,vertical=5.dp))
                    }
                    Label(card.label,22,590,lines=1)
                    Label((if (due) p.due.toString()+" 到期 · " else "")+"间隔 "+p.interval+" 天 · 忘过 "+p.lapses+" 次",14,color=palette.muted,lines=2)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Action("查看原题","forward",Kind.TEXT,pad=0,trailing=true,onClick=open)
                        IconAction("bin","删除 "+card.label,tint=palette.danger) { m.remove(card) }
                    }
                }
            }
        }
    }
}
