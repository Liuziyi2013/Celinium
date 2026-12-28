package com.celinium.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run the real composables in the test manifest's activity with an isolated, temporary library. */
@RunWith(AndroidJUnit4::class)
class StudyFlowTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var root: File
    private lateinit var model: StudyModel
    private val inputs = Inputs({}, {}, {}, {}, {})
    private val maskCanvas = "拖动绘制遮挡区域，点按已有区域可移除"
    private val penCanvas = "红笔手写画布，支持触控笔压感、手指和鼠标"

    @Before fun setUp() {
        val app = ui.activity.application
        root = Files.createTempDirectory(app.cacheDir.toPath(), "compose-test-").toFile()
        Library(app,root).use { library ->
            library.open()
            library.configure(Preferences(motion = false))
        }
        ui.runOnUiThread {
            model = ViewModelProvider(ui.activity, viewModelFactory {
                initializer { StudyModel(app, Library(app,root),root.name) }
            })[StudyModel::class.java]
        }
        ui.setContent { CompositionLocalProvider(LocalInputs provides inputs) { Celinium(model, false) } }
        waitFor { model.ready && !model.busy }
    }

    @After fun tearDown() {
        ui.activityRule.scenario.close()
        root.deleteRecursively()
    }
    private fun waitFor(condition: () -> Boolean) {
        ui.waitUntil(20000) { condition() }
        ui.waitForIdle()
    }
    private fun text(value: String) = ui.onNodeWithText(value)
    private fun desc(value: String) = ui.onNodeWithContentDescription(value)
    private fun tap(value: String) = text(value).performScrollTo().performClick()
    private fun canvas(label: String) {
        waitFor { ui.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        desc(label).performTouchInput {
            swipe(Offset(width*.48f,height*.34f), Offset(width*.94f,height*.83f), 310)
        }
    }
    private fun sample() {
        tap("试试示例")
        waitFor { model.current != null && !model.importing }
        text("整张题图已模糊").assertExists()
    }
    private fun go(page: Page) {
        val tab = ui.onNode(hasText(page.title) and hasClickAction())
        if (!tab.isDisplayed()) tab.performScrollTo()
        tab.performClick()
        waitFor { model.page == page }
    }

    @Test fun destinationsAreAvailableWithAnEmptyLibrary() {
        desc("打开导航").assertDoesNotExist()
        go(Page.REVIEW)
        text("还没有题图").assertExists()
        go(Page.HOME)
        text("试试示例").assertExists()
    }

    @Test fun maskWriteCompareZoomGradeAndUndo() {
        sample()
        ui.onNode(hasText("局部遮挡") or hasContentDescription("局部遮挡")).performClick()
        canvas(maskCanvas)
        assertEquals(1, model.editor!!.masks.size)
        text("取消").performClick()
        text("放弃遮挡修改？").assertIsDisplayed()
        text("取消").performClick()
        desc("清空遮挡").performClick()
        assertTrue(model.editor!!.masks.isEmpty())
        desc("撤销遮挡").performClick()
        text("保存遮挡").performClick()
        waitFor { model.editor == null && !model.busy }
        text("已遮住 1 处答案").assertIsDisplayed()
        desc("手写重做").performClick()
        canvas(penCanvas)
        desc("题目，已遮住答案").assertExists()
        text("返回").performClick()
        text("放弃这次书写？").assertIsDisplayed()
        text("取消").performClick()
        text("清空").performClick()
        text("撤销").performClick()
        assertEquals(1, model.editor!!.strokes.size)
        text("保存过程").performClick()
        waitFor { model.editor == null && !model.busy }
        assertTrue(model.revealed)
        assertNotNull(model.current?.ink)
        text("并排对比").performClick()
        waitFor { ui.onAllNodesWithContentDescription("我的手写过程").fetchSemanticsNodes().isNotEmpty() }
        desc("我的手写过程").performClick()
        desc("放大").performClick()
        text("125%").assertIsDisplayed()
        desc("适应窗口").performClick()
        text("100%").assertIsDisplayed()
        desc("关闭大图").performClick()
        text("忘了").performClick()
        waitFor { !model.busy && model.current?.progress?.lapses == 1 }
        text("看答案").performClick()
        text("熟了").performClick()
        waitFor { model.round?.finished == true && !model.busy }
        text("这一轮，收工！").assertIsDisplayed()
        text("撤销").performClick()
        waitFor { model.revealed && !model.busy }
        assertEquals(1,model.current?.progress?.lapses)
        assertEquals(1,model.current?.masks?.size)
        assertNotNull(model.current?.ink)
    }

    @Test fun searchPreviewStatsAndDeletion() {
        sample()
        text("看答案").performClick()
        text("忘了").performClick()
        waitFor { !model.busy && model.current?.progress?.lapses == 1 }
        go(Page.STATS)
        text("未来 7 天").performScrollTo().assertIsDisplayed()
        tap("直角三角形")
        desc("关闭预览").performClick()
        desc("搜索题库").performClick()
        waitFor { model.searchFocused }
        desc("按文件名搜索题图").performTextInput("none")
        text("没有找到匹配的题图").assertExists()
        desc("清除搜索").performClick()
        desc("按文件名搜索题图").performTextInput("PNG")
        desc("按文件名搜索题图").performImeAction()
        tap("查看原题")
        text("忘过 1 次").assertExists()
        desc("关闭预览").performClick()
        desc("删除 直角三角形").performScrollTo().performClick()
        text("取消").performClick()
        assertEquals(1,model.stats.total)
        desc("删除 直角三角形").performClick()
        text("删除题图").performClick()
        waitFor { model.data.cards.isEmpty() && !model.busy }
        assertNull(model.round)
    }

    @Test fun settingsPersistAndMidnightPreservesTheCanvas() {
        sample()
        go(Page.SETTINGS)
        desc("增加一张").performScrollTo().performClick()
        waitFor { model.prefs.limit == 21 }
        tap("深色")
        waitFor { model.prefs.theme == Appearance.DARK }
        tap("打开资料夹")
        tap("图库")
        ui.onNodeWithText(model.current!!.key).performClick()
        desc("关闭预览").performClick()
        text("返回资料夹").performClick()
        desc("关闭").performClick()
        tap("打开收件箱")
        text("选择文件夹").assertExists()
        desc("关闭").performClick()
        go(Page.REVIEW)
        desc("手写重做").performClick()
        canvas(penCanvas)
        val editor = model.editor
        val next = LocalDate.now().plusDays(1)
        ui.runOnIdle { model.tick(next) }
        waitFor { model.today == next && !model.busy }
        assertSame(editor,model.editor)
        assertEquals(1,model.editor!!.strokes.size)
        ui.runOnIdle { model.back() }
        text("放弃书写").performClick()
        text("看答案").assertExists()
    }

    @Test fun viewportClampsPanAndKeepsPinchAnchor() {
        val viewport = Viewport(2f)
        viewport.resize(IntSize(400,800))
        viewport.transform(2f, Offset(50f,40f))
        assertEquals(-50f, viewport.pan.x, .001f)
        assertEquals(0f, viewport.pan.y, .001f)
        viewport.transform(9f, drag = Offset(5000f,-5000f))
        assertEquals(6f, viewport.scale, 0f)
        assertEquals(Offset(1000f,-200f), viewport.pan)
        viewport.transform(.2f)
        assertEquals(Offset.Zero, viewport.pan)
        assertEquals(1f, viewport.scale, 0f)
    }
}
