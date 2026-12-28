package com.celinium.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable internal fun SettingsPage(m: StudyModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = gap) {
        PageHeader(m)
        PairPanels({ LimitPanel(m,it) }, { AppearancePanel(m,it) })
        SyncPanel(m, Modifier.fillMaxWidth())
        PairPanels({ StoragePanel(m,it) }, { IntakePanel(it) })
        Spacer(Modifier.height(12.dp))
    }
}

@Composable private fun LimitPanel(m: StudyModel, modifier: Modifier) {
    // Drag locally and persist only on release.
    var dragging by remember { mutableStateOf<Int?>(null) }
    val limit = dragging ?: m.prefs.limit
    Panel(modifier) {
        Subheading("每轮题量")
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(limit.toString(), if (screen.tiny) 40 else 48, 720, palette.primary, lines = 1)
            Label(" 张", 18, 540, palette.muted, Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Segment("", "minus", 0, 2, description = "减少一张", enabled = limit > 1) {
                    m.configure { it.copy(limit = (it.limit - 1).coerceAtLeast(1)) }
                }
                Segment("", "plus", 1, 2, description = "增加一张", enabled = limit < 200) {
                    m.configure { it.copy(limit = (it.limit + 1).coerceAtMost(200)) }
                }
            }
        }
        Slider(value = limit.toFloat(), onValueChange = { dragging = it.roundToInt() },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "每轮复习张数" },
            valueRange = 1f..200f, steps = 198,
            colors = SliderDefaults.colors(inactiveTrackColor = palette.tonal,
                activeTickColor = palette.primary, inactiveTickColor = palette.tonal),
            onValueChangeFinished = {
                dragging?.let { n -> m.configure { it.copy(limit = n) } }
                dragging = null
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label("1 张", 14, 520, palette.muted)
            Label("200 张", 14, 520, palette.muted)
        }
        Spacer(Modifier.height(16.dp))
        Label(if (m.current != null) "本轮题量保持不变，新设置从下一轮生效。" else "优先复习最早到期、忘过次数更多的题。", 15, color = palette.muted)
    }
}

@Composable internal fun ToggleRow(title: String, note: String, checked: Boolean, enabled: Boolean = true,
                                  onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(corner).toggleable(checked, enabled, Role.Switch, onValueChange = onChange)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(title, 17, 580)
            Label(note, 14, color = palette.muted)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled,
            thumbContent = if (checked) ({ Glyph("check", palette.primary, 16) }) else null)
    }
}

@Composable private fun AppearancePanel(m: StudyModel, modifier: Modifier) {
    val reduced = LocalReduced.current
    Panel(modifier) {
        Subheading("外观与动效")
        Spacer(Modifier.height(18.dp))
        Label("主题", 15, 520, palette.muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Appearance.entries.forEachIndexed { i, choice ->
                Segment(choice.label, if (screen.compact) null else choice.icon, i, 3,
                    Modifier.weight(if (i == 0) 1.4f else 1f), selected = m.prefs.theme == choice,
                    pad = 2, font = if (screen.tiny) 14 else 15) {
                    m.configure { it.copy(theme = choice) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        ToggleRow("界面动效", if (reduced) "系统已开启减少动态效果。" else "控制首页动画、字重变化和页面过渡。",
            LocalMotion.current, !reduced) { value -> m.configure { it.copy(motion = value) } }
    }
}

@Composable private fun StoragePanel(m: StudyModel, modifier: Modifier) {
    Panel(modifier) {
        Subheading("本地存储")
        Spacer(Modifier.height(14.dp))
        Label("原题、过程图、缩略图和复习记录保存在应用专用目录。卸载前请先导出备份。", 15, color = palette.muted)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().background(palette.high, corner).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            Glyph("folder", palette.muted)
            Label("Celinium  /  "+m.stats.total+" 张题图", 15, 550)
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
            val icon = !screen.tiny
            Action("打开资料夹", if (icon) "folder" else null, Kind.TONAL, pad = if (screen.phone) 12 else 16) { m.sheet = Sheet.FOLDER }
            Action("打开收件箱", if (icon) "inbox" else null, Kind.OUTLINE, pad = if (screen.phone) 12 else 16) { m.sheet = Sheet.INBOX }
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            Glyph("lock", palette.muted, 18)
            Label("无需登录即可离线使用。连接服务器后可同步题库。", 14, color = palette.muted)
        }
        Action("ChordWeave 字体许可", "info", Kind.TEXT, pad = 0) { m.sheet = Sheet.LICENSE }
    }
}

@Composable private fun IntakePanel(modifier: Modifier) {
    Panel(modifier) {
        Subheading("收录方式")
        @Composable fun tip(icon: String, title: String, body: String) {
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(44.dp).background(palette.tonal, pill), contentAlignment = Alignment.Center) {
                    Glyph(icon, palette.onTonal, 22)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label(title, 17, 580)
                    Label(body, 15, color = palette.muted, height = 1.5f)
                }
            }
        }
        tip("photo", "导入、分享或拖入图片", "支持 JPG、PNG、WebP、BMP 和 GIF。HEIC 请先转为 JPEG。")
        tip("paste", "粘贴截图", "复制图片后，在首页点「粘贴截图」，也可以按 Ctrl + V。")
        tip("inbox", "收件箱自动导入", "连接文件夹后，应用打开时每 2 秒检查一次。文件稳定后才会导入，默认保留原文件。")
    }
}
