package com.celinium.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable private fun WristField(label:String,value:String,change:(String)->Unit,placeholder:String,password:Boolean=false,uri:Boolean=false,enabled:Boolean=true) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(2.dp)) {
        Label(label,11,540,palette.muted,Modifier.fillMaxWidth().padding(horizontal=3.dp),lines=1)
        BasicTextField(value,change,Modifier.fillMaxWidth().heightIn(min=touchSize.dp).clip(RoundedCornerShape(14.dp))
            .background(wristSurface).padding(horizontal=10.dp,vertical=9.dp).semantics { contentDescription=label },enabled=enabled,singleLine=true,
            textStyle=TextStyle(fontFamily=chord(480),fontSize=13.sp,color=palette.ink),cursorBrush=SolidColor(wristPrimary),
            visualTransformation=if(password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions=KeyboardOptions(keyboardType=if(password) KeyboardType.Password else if(uri) KeyboardType.Uri else KeyboardType.Ascii,
                imeAction=if(label.contains("密码")) ImeAction.Done else ImeAction.Next)) { inner ->
            Box(contentAlignment=androidx.compose.ui.Alignment.CenterStart) {
                if(value.isEmpty()) Label(placeholder,13,480,palette.muted,lines=1)
                inner()
            }
        }
    }
}

@Composable internal fun WristSync(m:StudyModel,back:()->Unit) {
    val saved=m.syncConnection
    var editing by rememberSaveable { mutableStateOf(saved==null) }
    var address by rememberSaveable { mutableStateOf(saved?.address.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(saved?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var allowPlain by rememberSaveable { mutableStateOf(saved?.allowPlain==true) }
    LaunchedEffect(saved?.address,saved?.username,saved?.password) {
        if(saved!=null){address=saved.address;username=saved.username;password="";allowPlain=saved.allowPlain;editing=false}
    }
    val blocked=m.syncing || m.busy
    WristList("多平台同步",back) {
        m.syncConflict?.let { pending -> item {
            Column(Modifier.fillMaxWidth().background(palette.pink,RoundedCornerShape(18.dp)).padding(9.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Label("两台设备改动了同一处",14,650,palette.onPink,lines=2)
                Label("本机尚未改动。请选择保留哪份。",11,500,palette.onPink,lines=2)
                pending.messages.forEach { Label("• "+it,11,500,palette.onPink,lines=3) }
            }
        } }
        m.syncError?.let { error -> item { WristNote(error,palette.danger) } }
        if(m.syncConflict!=null) {
            item { WristPrimary("保留本机修改",enabled=!blocked) { m.resolveSync(true) } }
            item { WristButton("采用服务器修改",enabled=!blocked) { m.resolveSync(false) } }
            item { WristButton("暂缓处理",enabled=!blocked) { m.dismissSyncConflict() } }
        } else if(m.syncing) {
            item { WristTitle("正在同步") }
            item { WristNote("正在核对服务器题库，请保持连接。完成后会告诉你结果。") }
            item { WristButton("取消查看",enabled=false) { } }
        } else if(saved!=null && !editing) {
            item { WristNote("已连接 · ${saved.address}") }
            if(saved.username.isNotEmpty()) item { WristNote("账号 ${saved.username}") }
            val time=if(m.syncLastAt>0) SimpleDateFormat("M月d日 HH:mm",Locale.getDefault()).format(Date(m.syncLastAt)) else "尚未同步"
            item { WristNote("上次同步："+time) }
            item { WristPrimary("立即同步","refresh") { m.runSync() } }
            item { WristButton(if(m.syncAuto) "关闭自动同步" else "开启自动同步","refresh",subtitle=if(m.syncAuto) "已开启" else "应用打开时定时检查",selected=m.syncAuto) { m.setAutoSync(!m.syncAuto) } }
            item { WristButton("修改连接","pen") { editing=true } }
            item { WristButton("断开连接",bg=palette.dangerBg,fg=palette.danger) {
                m.confirm=Question("断开同步？","服务器和手表上的题库都会保留，只移除本机保存的连接。","断开同步") {
                    address="";username="";password="";allowPlain=false;editing=true;m.disconnectSync()
                }
            } }
            item { WristNote("自动同步只在应用打开时运行。遇到冲突会停下来等你选择。") }
        } else {
            item { WristNote("支持 WebDAV（https://）和 SMB（smb://主机/共享名/目录）。") }
            item { WristField("服务器地址与目录",address,{address=it},"https://…",uri=true,enabled=!blocked) }
            item { WristField("用户名（可留空）",username,{username=it},"用户名",enabled=!blocked) }
            item { WristField("密码或访问令牌",password,{password=it},if (saved?.password?.isNotEmpty()==true) "留空沿用" else "密码",password=true,enabled=!blocked) }
            item { WristButton(if(allowPlain) "已允许未加密 HTTP" else "允许未加密 HTTP",subtitle="仅用于可信局域网",selected=allowPlain,enabled=!blocked,bg=if(allowPlain) palette.tonal else wristSurface,fg=if(allowPlain) palette.onTonal else palette.ink) { allowPlain=!allowPlain } }
            item { WristPrimary("连接并同步","refresh",!blocked) {
                val target=address.trim()
                if(target.isEmpty()) m.notify("请填写服务器地址与目录。") else {
                            val sameAccount = saved?.address == target && saved.username == username && saved.allowPlain == allowPlain
                            val secret = if (sameAccount && password.isEmpty()) saved?.password.orEmpty() else password
                            m.connectSync(SyncConnection(target,username,secret,allowPlain))
                        }
            } }
            if(saved!=null) item { WristButton("取消",enabled=!blocked) { address=saved.address;username=saved.username;password="";allowPlain=saved.allowPlain;editing=false } }
            item { WristNote("首次连接创建 Celinium/config.json，已有配置先核对再同步。密码经系统密钥库加密后仅保存在本机。自动同步只在应用打开时运行。") }
        }
    }
}
