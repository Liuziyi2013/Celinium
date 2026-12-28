package com.celinium.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WristFlowTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var root: File
    private lateinit var model: StudyModel
    private lateinit var display: WristDisplay
    private val inputs = Inputs({}, {}, {}, {}, {})
    private val folder get() = ui.activity.application
    private fun waitFor(test: () -> Boolean) {
        ui.waitUntil(30000) { test() }
        ui.waitForIdle()
    }
    private fun list() = ui.onNode(hasScrollToIndexAction())
    private fun tap(label: String) {
        list().performScrollToNode(hasText(label))
        ui.onNodeWithText(label).performScrollTo().performClick()
    }
    @Before fun init() {
        val context = folder
        root = Files.createTempDirectory(context.cacheDir.toPath(), "wrist-test-").toFile()
        display = WristDisplay(context,root.name)
        Library(context,root).use { it.open(); it.configure(Preferences(motion=false)) }
        ui.runOnUiThread {
            model = ViewModelProvider(ui.activity, viewModelFactory {
                initializer { StudyModel(context, Library(context,root),root.name) }
            })[StudyModel::class.java]
        }
        ui.setContent {
            CompositionLocalProvider(LocalInputs provides inputs) {
                Box(Modifier.size(192.dp)) { WristApp(model,display) }
            }
        }
        waitFor { model.ready && !model.busy }
    }
    @After fun close() {
        folder.deleteSharedPreferences(root.name)
        ui.activityRule.scenario.close()
        root.deleteRecursively()
    }
    @Test fun shapeAndScalePersistAndAreRecoverable() {
        assertTrue(display.isRound(true)); assertFalse(display.isRound(false))
        tap("设置"); tap("屏幕形状"); tap("圆形表")
        waitFor { display.dial==Dial.ROUND }
        assertTrue(WristDisplay(folder,root.name).isRound(false))
        tap("返回"); tap("界面缩放")
        ui.onNodeWithContentDescription("放大界面").performClick()
        waitFor { display.percent==105 }
        assertEquals(105,WristDisplay(folder,root.name).percent)
        for (size in listOf(200,0)) {
            ui.runOnIdle { display.scale(size) }
            assertEquals(size.coerceIn(75,150),display.percent)
            tap("恢复 100%")
            waitFor { display.percent==100 }
        }
        tap("返回"); tap("屏幕形状"); tap("方形表")
        waitFor { display.dial==Dial.SQUARE }
        assertFalse(WristDisplay(folder,root.name).isRound(true))
    }
    @Test fun roundReviewRevealsRatesAndUndoes() {
        ui.runOnIdle { display.choose(Dial.ROUND) }
        tap("试试示例"); waitFor { model.current!=null && !model.importing }
        tap("看答案"); waitFor { model.revealed }
        tap("熟了"); waitFor { model.round?.finished==true && !model.busy }
        ui.onNodeWithText("这一轮，收工！").assertIsDisplayed()
        tap("撤销评分"); waitFor { model.current!=null && !model.busy }
        assertNull(model.current!!.progress.last)
        tap("还行"); waitFor { model.round?.finished==true && !model.busy }
        assertEquals(1,model.data.cards.values.single().progress.interval)
    }
    @Test fun squareMaskAndWrite() {
        ui.runOnIdle { display.choose(Dial.SQUARE) }
        tap("试试示例"); waitFor { model.current!=null && !model.importing }
        fun draw(desc: String) {
            waitFor { ui.onAllNodesWithContentDescription(desc).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription(desc).performTouchInput {
                swipe(Offset(width*.44f,height*.35f),Offset(width*.88f,height*.74f),280)
            }
        }
        tap("局部遮挡")
        draw("拖动绘制遮挡区域，点按已有区域可移除")
        ui.onNodeWithContentDescription("保存遮挡").performClick()
        waitFor { model.editor==null && !model.busy }
        assertEquals(1,model.current!!.masks.size)
        tap("手写重做")
        draw("红笔手写画布，支持触控笔压感、手指和鼠标")
        ui.onNodeWithContentDescription("保存过程").performClick()
        waitFor { model.editor==null && !model.busy }
        assertNotNull(model.current!!.ink)
        tap("放大查看"); waitFor { model.zoom!=null }
        ui.onNodeWithContentDescription("关闭大图").performClick()
        waitFor { model.zoom==null }
    }
    @Test fun pickerFreeTransferRoundTrip() {
        val context = folder
        val path = File(root,"transfer").also { it.mkdirs() }
        Library(context,File(root,"first")).use {
            it.open(); it.importUri(null); it.sendTransfer(path)
        }
        path.listFiles()!!.single().copyTo(File(path,"import.zip"))
        Library(context,File(root,"other")).use {
            it.open(); it.receiveTransfer(path); it.receiveTransfer(path)
            assertEquals(1,it.snapshot.cards.size)
            assertNotNull(it.snapshot.round?.current)
        }
    }
    @Test fun sharesLibraryWithDesktopStorageAndKeepsPasswordEncrypted() {
        val fixture=androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("syncFixture").orEmpty()
        assumeTrue("Provide a loopback test fixture",fixture.matches(Regex("[a-z0-9-]{1,64}")))
        val reachable=runCatching { Socket().use { it.connect(InetSocketAddress("10.0.2.2",18080),700) } }.isSuccess
        assertTrue("local WebDAV test server is not running",reachable)
        val credentials=SyncCredentials(folder,root.name+".auth");credentials.clear()
        try {
            ui.runOnIdle { model.importUris(emptyList(),sample=true) }
            waitFor { model.data.cards.size==1 && !model.importing && !model.busy }
            ui.runOnIdle { model.go(Page.HOME) }
            tap("设置");tap("多平台同步")
            val url="http://10.0.2.2:18080/dav/ui-$fixture"
            fun field(label:String,value:String){
                list().performScrollToNode(hasContentDescription(label))
                ui.onNodeWithContentDescription(label).performTextInput(value)
            }
            field("服务器地址与目录",url);field("用户名（可留空）","celinium");field("密码或访问令牌","test-password")
            tap("允许未加密 HTTP");tap("连接并同步")
            waitFor { (model.syncConnection!=null || model.syncError!=null) && !model.syncing }
            assertNull(model.syncError);assertEquals(url,model.syncConnection!!.address);assertEquals(32,model.syncConnection!!.library.length)
            assertTrue(model.syncLastAt>0)
            val saved=credentials.load();assertNotNull(saved);assertEquals("test-password",saved!!.password)
            val raw=folder.getSharedPreferences(root.name+".auth",0).all.values.joinToString("|");assertFalse(raw.contains("test-password"))
            list().performScrollToNode(hasText("已连接 · "+url));ui.onNodeWithText("已连接 · "+url).assertExists()
            val previous=model.syncLastAt;Thread.sleep(20);tap("立即同步");waitFor { !model.syncing && model.syncLastAt>previous };assertNull(model.syncError)
            assertEquals(1,model.data.cards.size)
        } finally { credentials.clear();folder.deleteSharedPreferences(root.name+".prefs") }
    }
}
