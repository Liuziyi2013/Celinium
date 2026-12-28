package com.celinium.app

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable internal fun StorageSheet(m: StudyModel, sheet: Sheet) {
    if (sheet == Sheet.SYNC) {
        SyncSheet(m) { if (!m.syncing && !m.busy) m.back() }
        return
    }
    val title = when (sheet) {
        Sheet.INBOX -> "收件箱"
        Sheet.FOLDER -> m.folder ?: "本地资料夹"
        Sheet.LICENSE -> "ChordWeave 字体许可"
        Sheet.SYNC -> "多平台同步"
    }
    val close = { if (!m.busy) m.back() }
    SheetSurface(title, if (sheet == Sheet.LICENSE) 720 else 560, close) {
        SheetHeader(title, close = close)
        if (m.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        val body = Modifier.weight(1f, fill = false).fillMaxWidth()
        if (sheet == Sheet.FOLDER && m.folder != null) {
            val process = m.folder == "过程图"
            val cards = m.data.cards.values.filter { !process || it.ink != null }.sortedByDescending { it.key }
            LazyColumn(body, verticalArrangement = gap) {
                items(cards, key = { it.key }) { card ->
                    Row(Modifier.fillMaxWidth().clip(corner).background(palette.high).clickable(role = Role.Button) {
                        m.preview = Preview(card,process)
                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                        Thumbnail(m, card, Modifier.size(56.dp).clip(corner))
                        Label(if (process) card.ink.orEmpty() else card.key, 15, 500, modifier = Modifier.weight(1f), lines = 2)
                        Glyph("right", palette.muted)
                    }
                }
                if (cards.isEmpty()) item { Label("这里还没有图片。", color = palette.muted) }
            }
            Action("返回资料夹", "left", Kind.TEXT, onClick = close)
        } else Column(body.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (sheet) {
                Sheet.INBOX -> InboxOptions(m)
                Sheet.FOLDER -> FolderOptions(m)
                Sheet.SYNC -> Unit
                Sheet.LICENSE -> {
                    val context = LocalContext.current
                    val license = remember { context.assets.open("ChordWeave-OFL.txt").bufferedReader().use { it.readText() } }
                    Label(license, 14, height = 1.5f)
                }
            }
        }
    }
}

@Composable private fun ColumnScope.FolderOptions(m: StudyModel) {
    val input = LocalInputs.current
    Label("点开文件夹可查看本机的原题与过程图。连接文件服务器后可以跨设备同步。", 15, color = palette.muted)
    for (name in listOf("图库", "过程图")) {
        val count = if (name == "图库") m.stats.total else m.data.cards.values.count { it.ink != null }
        Row(Modifier.fillMaxWidth().clip(corner).background(palette.high).clickable(enabled = !m.busy, role = Role.Button) {
            m.folder = name
        }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            Glyph(if (name == "图库") "photo" else "pen", palette.primary)
            Label(name, 17, 580, modifier = Modifier.weight(1f))
            Label("$count 张", 14, 500, palette.muted)
            Glyph("right", palette.muted)
        }
    }
    Label("备份包含题图、手写过程、遮挡及复习进度。导入时会跳过已有题图，保留本机记录。请选择可信的本地文件。", 15, color = palette.muted)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gap, verticalArrangement = gap) {
        Action("导出备份", kind = Kind.FILL, enabled = m.stats.total > 0 && !m.busy, onClick = input.export)
        Action("导入备份", kind = Kind.OUTLINE, enabled = !m.busy, onClick = input.restore)
    }
}

@Composable private fun InboxOptions(m: StudyModel) {
    val input = LocalInputs.current
    val tree = m.prefs.inbox?.let(Uri::parse)
    Label("请选择接收题图的专用文件夹。应用打开时每 2 秒扫描一次，只收录该目录下已写完的图片。", 15, color = palette.muted)
    if (tree != null) {
        val path = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrDefault(tree.lastPathSegment.orEmpty())
        Row(Modifier.fillMaxWidth().background(palette.tonal, corner).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            Glyph("folder", palette.onTonal)
            Label(path, 15, 550, palette.onTonal)
        }
        ToggleRow("自动归档", "成功收录后，将新收到的图片移至「已收录」子目录。若不支持移动，原文件会留在原处。",
            m.prefs.moveAfterImport, !m.busy) { value -> m.configure { it.copy(moveAfterImport = value) } }
    } else Label("默认会保留原文件。你可以随时断开连接，已收录的题图会留在题库。", 15, color = palette.muted)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gap, verticalArrangement = gap) {
        Action(if (tree == null) "选择文件夹" else "更换文件夹", "folder", enabled = !m.busy) { input.directory(tree) }
        if (tree != null) Action("断开连接", kind = Kind.TEXT, enabled = !m.busy) { m.setInbox(null) }
    }
}
