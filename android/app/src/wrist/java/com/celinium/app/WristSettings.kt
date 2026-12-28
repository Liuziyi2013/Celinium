package com.celinium.app

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable internal fun WristSettings(m: StudyModel,back: () -> Unit,open: (WristPanel) -> Unit) {
    val display = LocalDisplay.current
    val reduced = LocalReduced.current
    val dark = palette.dark
    WristList("设置",back) {
        item { WristButton("界面缩放","zoom",bg=palette.tonal,fg=palette.onTonal,subtitle=display.percent.toString()+"%") { open(WristPanel.SCALE) } }
        item { WristButton("屏幕形状","grid",subtitle=display.dial.title) { open(WristPanel.SHAPE) } }
        item { WristButton("每轮题量","cards",subtitle=m.prefs.limit.toString()+" 张") { open(WristPanel.LIMIT) } }
        item { WristButton("多平台同步","refresh",subtitle=when {
            m.syncing -> "正在同步"
            m.syncConflict!=null -> "待处理冲突"
            m.syncConnection!=null -> "已连接"
            else -> "未连接"
        }) { open(WristPanel.SYNC) } }
        item { WristButton(if (dark) "切换浅色" else "切换深色",if (dark) "sun" else "moon") {
            m.configure { it.copy(theme=if (dark) Appearance.LIGHT else Appearance.DARK) }
        } }
        item { WristButton(if (reduced) "系统已减弱动效" else if (m.prefs.motion) "暂停动效" else "开启动效",
            if (m.prefs.motion) "pause" else "play",enabled=!reduced) { m.configure { it.copy(motion=!it.motion) } } }
        item { WristButton("导入与备份","folder") { open(WristPanel.FILES) } }
        item { WristButton("字体许可","info") { open(WristPanel.LICENSE) } }
        item { WristNote("卸载前请导出题库。") }
    }
}

@Composable internal fun WristDetails(m: StudyModel,panel: WristPanel,back: () -> Unit,open: (WristPanel) -> Unit) {
    val display = LocalDisplay.current
    val input = LocalInputs.current
    val context = LocalContext.current
    val scale = display.percent
    val amount = m.prefs.limit
    when (panel) {
        WristPanel.SCALE -> WristList(back=back) {
            item { WristStepper("界面缩放","$scale%","缩小界面","放大界面",scale>75,scale<150) { display.scale(display.percent+it*5) } }
            item { WristPrimary("恢复 100%","refresh") { display.scale(100) } }
            item { WristNote("75% 到 150%，每次调整 5%。") }
        }
        WristPanel.SHAPE -> WristList("屏幕形状",back) {
            Dial.entries.forEach { option -> item {
                val active = option==display.dial
                WristButton(option.title,if (active) "check" else null,bg=if (active) wristPrimary else wristSurface,
                    fg=if (active) palette.onPrimary else palette.ink,selected=active) { display.choose(option) }
            } }
            item { WristNote(if (isRound) "正在使用圆形布局" else "正在使用方形布局") }
        }
        WristPanel.LIMIT -> WristList(back=back) {
            item { WristStepper("每轮题量","$amount 张","减少一张","增加一张",amount>1,amount<200) { by ->
                m.configure { it.copy(limit=(it.limit+by).coerceIn(1,200)) }
            } }
            item { WristButton("恢复 20 张") { m.configure { it.copy(limit=20) } } }
            item { WristNote("下轮开始生效") }
        }
        WristPanel.FILES -> WristList("导入与备份",back) {
            item { WristPrimary("选择图片","photo",!m.importing,input.files) }
            item { WristButton("导入备份","inbox",enabled=!m.busy,onClick=input.restore) }
            item { WristButton("导出备份","folder",enabled=!m.busy && m.stats.total>0,onClick=input.export) }
            item { WristButton("电脑传输","cards") { open(WristPanel.TRANSFER) } }
            item { WristNote("支持从相册分享图片。没有文件选择器时可使用电脑传输。") }
        }
        WristPanel.SYNC -> WristSync(m,back)
        WristPanel.TRANSFER -> {
            val dir = remember { context.getExternalFilesDir(null)?.let { File(it,"Transfer").apply { mkdirs() } } }
            WristList("电脑传输",back) {
                if (dir == null || !dir.isDirectory) item { WristNote("无法打开传输目录") }
                else {
                    item { WristPrimary("接收题库","inbox",!m.busy) { m.transfer { it.receiveTransfer(dir) } } }
                    item { WristButton("备份到手表","folder",enabled=!m.busy && m.stats.total>0) {
                        m.transfer { it.sendTransfer(dir) }
                    } }
                    item { WristNote("用电脑将备份传入 Transfer，命名为 import.zip，再点接收。") }
                    item { WristNote("卸载前务必把导出的备份复制到电脑。") }
                }
            }
        }
        WristPanel.LICENSE -> {
            val lines = remember { context.assets.open("ChordWeave-OFL.txt").bufferedReader().use { it.readText() }.split("\n\n") }
            WristList("ChordWeave",back) { lines.forEach { line -> item { WristNote(line) } } }
        }
        WristPanel.MAIN -> Unit
    }
}

/** Wear devices without a document picker can use the application's external files directory. */
internal fun Library.receiveTransfer(dir: File): String {
    val source = File(dir,"import.zip")
    if (!source.isFile) return "请先传入 import.zip"
    return source.inputStream().use { restoreBackup(it) }.summary()
}
internal fun Library.sendTransfer(dir: File): String {
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS",Locale.ROOT))
    val output = File(dir,"Celinium-$stamp.zip")
    val temp = File.createTempFile("out-",".tmp",dir)
    try {
        temp.outputStream().use { writeBackup(it) }
        check(!output.exists() && temp.renameTo(output)) { "备份未能保存" }
    } finally { temp.delete() }
    return "已备份 "+snapshot.cards.size+" 张，请复制到电脑。"
}
