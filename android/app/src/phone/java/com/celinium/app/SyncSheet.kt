package com.celinium.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable internal fun SyncPanel(m: StudyModel, modifier: Modifier = Modifier) {
    val connected=m.syncConnection!=null
    val state=when {
        m.syncing -> "正在同步…"
        m.syncConflict!=null -> "等待选择"
        m.syncError!=null -> "需要检查"
        connected -> "已连接"
        else -> "未连接"
    }
    Panel(modifier) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
            Box(Modifier.size(48.dp).background(if(connected) palette.blue else palette.tonal, pill),contentAlignment=Alignment.Center) {
                Glyph("refresh",if(connected) palette.onBlue else palette.onTonal,24)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Subheading("多平台同步")
                Label(state,15,550,color=when { m.syncConflict!=null -> palette.danger; connected -> palette.primary; else -> palette.muted })
            }
            Action(if(connected || m.syncConflict!=null) "管理同步" else "连接服务器","forward",Kind.TONAL,trailing=true,enabled=!m.syncing) { m.sheet=Sheet.SYNC }
        }
        Spacer(Modifier.height(12.dp))
        Label(if(connected) "通过自己的 WebDAV 或 SMB 文件服务器，与 Windows 电脑和其他安卓设备同步原题、手写过程、遮挡和复习进度。" else "同步默认关闭。连接你自己的 WebDAV 或 SMB 文件服务器后，可在电脑、手机和手表间共享同一份题库。",15,color=palette.muted,height=1.5f)
    }
}

@Composable internal fun SyncSheet(m: StudyModel, close: () -> Unit) {
    val saved=m.syncConnection
    var editing by remember { mutableStateOf(saved==null) }
    var address by remember { mutableStateOf(saved?.address.orEmpty()) }
    var username by remember { mutableStateOf(saved?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var allowPlain by remember { mutableStateOf(saved?.allowPlain==true) }
    LaunchedEffect(saved?.address,saved?.username,saved?.password) {
        if(saved!=null){ address=saved.address; username=saved.username; password=""; allowPlain=saved.allowPlain; editing=false }
    }
    val blocked=m.syncing || m.busy
    SheetSurface("多平台同步", 760, if(!m.syncing) close else null) {
        SheetHeader("多平台同步", if(saved==null) "连接文件服务器，先核对已有题库" else "电脑、手机和手表共用同一份题库", closeLabel="关闭", close=close)
        if(m.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.weight(1f,fill=false).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            m.syncConflict?.let { pending ->
                Column(Modifier.fillMaxWidth().background(palette.pink,corner).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Label("两台设备改动了同一处",19,650,palette.onPink)
                    Label("本机题库暂时没有改动。请选择保留哪一边的修改，再继续同步。",15,color=palette.onPink,height=1.5f)
                    for(message in pending.messages) Label("• "+message,14,540,palette.onPink,height=1.45f)
                    FlowRow(horizontalArrangement=gap,verticalArrangement=gap) {
                        Action("保留本机修改","check",Kind.FILL,enabled=!m.syncing) { m.resolveSync(true) }
                        Action("采用服务器修改","refresh",Kind.TONAL,enabled=!m.syncing) { m.resolveSync(false) }
                        Action("暂缓处理",kind=Kind.TEXT,enabled=!m.syncing) { m.dismissSyncConflict() }
                    }
                }
            }
            m.syncError?.let { error ->
                Row(Modifier.fillMaxWidth().background(palette.dangerBg,corner).padding(14.dp),verticalAlignment=Alignment.Top,horizontalArrangement=gap) {
                    Glyph("info",palette.danger,20)
                    Label(error,15,540,palette.danger,Modifier.weight(1f),height=1.45f)
                }
            }
            if(m.syncConflict==null && saved!=null && !editing) {
                Column(Modifier.fillMaxWidth().background(palette.high,corner).padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
                        Glyph("check",palette.primary,20)
                        Label("已连接",17,620)
                    }
                    Label(saved.address,16,550,lines=3)
                    if(saved.username.isNotEmpty()) Label("账号 "+saved.username,14,color=palette.muted)
                    val time=if(m.syncLastAt>0) SimpleDateFormat("M月d日 HH:mm",Locale.getDefault()).format(Date(m.syncLastAt)) else "尚未同步"
                    Label((if(m.syncing) "正在核对题库…" else "上次同步："+time),14,color=palette.muted)
                }
                ToggleRow("自动同步","应用打开时每 30 秒检查一次，断线后自动重试。遇到冲突会停下来等你选择。",
                    m.syncAuto,enabled=!m.syncing) { m.setAutoSync(it) }
                FlowRow(horizontalArrangement=gap,verticalArrangement=gap) {
                    Action(if(m.syncing) "同步中…" else "立即同步","refresh",Kind.FILL,enabled=!m.syncing) { m.runSync() }
                    Action("修改连接",kind=Kind.OUTLINE,enabled=!m.syncing) { editing=true }
                    Action("断开连接",kind=Kind.TEXT,enabled=!m.syncing) {
                        m.confirm=Question("断开同步？","服务器上和这台设备上的题库都会保留，只移除本机保存的连接。","断开同步") {
                            address="";username="";password="";allowPlain=false;editing=true;m.disconnectSync()
                        }
                    }
                }
            } else if(m.syncConflict==null) {
                Label("服务器地址与目录",15,550,color=palette.muted)
                SyncInput(address,{address=it},"例如 https://nas.example.com/dav","服务器地址与目录",enabled=!blocked,url=true)
                Label("用户名（可留空）",15,550,color=palette.muted)
                SyncInput(username,{username=it},"用户名","同步用户名",enabled=!blocked)
                Label("密码或访问令牌",15,550,color=palette.muted)
                SyncInput(password,{password=it},if (saved?.password?.isNotEmpty()==true) "同一地址和账号可留空沿用" else "密码或访问令牌","同步密码",enabled=!blocked,password=true)
                Label("WebDAV 支持 HTTPS。SMB 使用 smb://主机/共享名/目录。HTTP 会明文传输账号与题库，请仅在可信局域网中确认使用。",14,color=palette.muted,height=1.55f)
                Row(Modifier.fillMaxWidth().clip(corner).toggleable(value=allowPlain,enabled=!blocked,role=Role.Checkbox,onValueChange={allowPlain=it}).padding(vertical=6.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(5.dp))
                        .background(if(allowPlain) palette.primary else palette.surface)
                        .border(2.dp,if(allowPlain) palette.primary else palette.outline,RoundedCornerShape(5.dp)),contentAlignment=Alignment.Center) {
                        if(allowPlain) Glyph("check",palette.onPrimary,17)
                    }
                    Label("我确认在此可信网络中使用未加密的 HTTP",15,520,modifier=Modifier.weight(1f))
                }
                FlowRow(horizontalArrangement=gap,verticalArrangement=gap) {
                    Action(if(m.syncing) "正在连接…" else "连接并同步","refresh",Kind.FILL,enabled=!blocked) {
                        val target=address.trim()
                        if(target.isEmpty()) m.notify("请填写服务器地址与目录。")
                        else {
                            val sameAccount = saved?.address == target && saved.username == username && saved.allowPlain == allowPlain
                            val secret = if (sameAccount && password.isEmpty()) saved?.password.orEmpty() else password
                            m.connectSync(SyncConnection(target,username,secret,allowPlain))
                        }
                    }
                    if(saved!=null) Action("取消",kind=Kind.TEXT,enabled=!blocked) {
                        address=saved.address;username=saved.username;password="";allowPlain=saved.allowPlain;editing=false
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(palette.tonal,corner).padding(14.dp),horizontalArrangement=gap,verticalAlignment=Alignment.Top) {
                Glyph("lock",palette.onTonal,19)
                Label("首次连接会在所选目录创建 Celinium/config.json。已有配置会先核对再双向同步。密码由 Android Keystore 加密后只保存在本机，不会写入服务器配置。自动同步仅在应用打开时运行。",14,color=palette.onTonal,modifier=Modifier.weight(1f),height=1.55f)
            }
        }
        if(m.syncing) Action("同步进行中，请稍候",kind=Kind.TEXT,enabled=false) { }
    }
}

@Composable private fun SyncInput(value: String, change: (String) -> Unit, placeholder: String, description: String,
                                enabled: Boolean, password: Boolean = false, url: Boolean = false) {
    BasicTextField(value,change,Modifier.fillMaxWidth().heightIn(min=56.dp).clip(RoundedCornerShape(14.dp))
        .background(palette.high).padding(horizontal=16.dp,vertical=14.dp).semantics { contentDescription=description },enabled=enabled,singleLine=true,
        textStyle=TextStyle(fontFamily=chord(480),fontSize=16.sp,color=palette.ink),cursorBrush=SolidColor(palette.primary),
        visualTransformation=if(password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if(password) KeyboardType.Password else if(url) KeyboardType.Uri else KeyboardType.Text)) { inner ->
        Box(contentAlignment=Alignment.CenterStart) { if(value.isEmpty()) Label(placeholder,16,color=palette.muted,lines=1); inner() }
    }
}
