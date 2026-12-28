package com.celinium.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
class SyncUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ui.activity.application
    private val fixture get() = InstrumentationRegistry.getArguments().getString("syncFixture").orEmpty()
    private val inputs = Inputs({}, {}, {}, {}, {})
    private lateinit var model: StudyModel
    private lateinit var root: File
    private fun waitFor(test:()->Boolean){ui.waitUntil(30000){test()};ui.waitForIdle()}
    @Before fun setUp(){
        assumeTrue("Provide a loopback test fixture",fixture.matches(Regex("[a-z0-9-]{1,64}")))
        val reachable=runCatching { Socket().use { it.connect(InetSocketAddress("10.0.2.2",18080),700) } }.isSuccess
        assertTrue("local WebDAV test server is not running",reachable)
        SyncCredentials(app,"celinium.sync.ui-test.auth").clear()
        app.deleteSharedPreferences("celinium.sync.ui-test.prefs")
        root=Files.createTempDirectory(app.cacheDir.toPath(),"sync-ui-").toFile()
        Library(app,root).use { it.open(); it.configure(Preferences(motion=false)) }
        ui.runOnUiThread {
            model=ViewModelProvider(ui.activity,viewModelFactory { initializer { StudyModel(app,Library(app,root),"celinium.sync.ui-test") } })[StudyModel::class.java]
        }
        ui.setContent { CompositionLocalProvider(LocalInputs provides inputs) { Celinium(model,false) } }
        waitFor { model.ready && !model.busy }
        ui.runOnIdle { model.importUris(emptyList(),sample=true) }
        waitFor { model.data.cards.size==1 && !model.importing }
    }
    @After fun tearDown(){
        if (::root.isInitialized) {
            SyncCredentials(app,"celinium.sync.ui-test.auth").clear()
            app.deleteSharedPreferences("celinium.sync.ui-test.prefs")
            ui.activityRule.scenario.close()
            root.deleteRecursively()
        }
    }
    @Test fun connectFromSettingsStoresEncryptedConnectionAndReloadsLibrary(){
        val settings=ui.onNode(hasText("设置") and hasClickAction());if(!settings.isDisplayed())settings.performScrollTo();settings.performClick()
        waitFor { model.page==Page.SETTINGS }
        ui.onNodeWithText("连接服务器").performScrollTo().performClick();waitFor { model.sheet==Sheet.SYNC }
        ui.onNodeWithContentDescription("服务器地址与目录").performTextInput("http://10.0.2.2:18080/dav/ui-$fixture")
        ui.onNodeWithContentDescription("服务器地址与目录").assertTextContains("http://10.0.2.2:18080/dav/ui-$fixture")
        ui.onNodeWithContentDescription("同步用户名").performTextInput("celinium")
        ui.onNodeWithContentDescription("同步用户名").assertTextContains("celinium")
        ui.onNodeWithContentDescription("同步密码").performTextInput("test-password")
        ui.onNode(hasText("我确认在此可信网络中使用未加密的 HTTP") and hasClickAction()).performScrollTo().performClick()
        ui.onNode(hasText("我确认在此可信网络中使用未加密的 HTTP") and hasClickAction()).assertIsOn()
        ui.onNodeWithText("连接并同步").performScrollTo().performClick()
        waitFor { (model.syncConnection != null || model.syncError != null) && !model.syncing }
        assertNull(model.syncError);assertTrue(model.syncLastAt>0);assertEquals(1,model.data.cards.size)
        val saved=SyncCredentials(app,"celinium.sync.ui-test.auth").load();assertNotNull(saved);assertEquals("http://10.0.2.2:18080/dav/ui-$fixture",saved!!.address);assertEquals("celinium",saved.username);assertEquals("test-password",saved.password);assertEquals(32,saved.library.length)
        val prefs=app.getSharedPreferences("celinium.sync.ui-test.auth",0);val raw=prefs.all.values.joinToString("|");assertFalse(raw.contains("test-password"));assertFalse(raw.contains("celinium"))
        ui.onNodeWithText(saved.address).performScrollTo().assertExists()
        val previous=model.syncLastAt;Thread.sleep(20)
        ui.onNodeWithText("立即同步").performScrollTo().performClick()
        waitFor { !model.syncing && model.syncLastAt>previous }
        assertNull(model.syncError)
        // Default is off until chosen explicitly; toggling it survives a fresh model instance.
        assertFalse(model.syncAuto);ui.onNode(hasText("自动同步") and isToggleable()).performScrollTo().performClick();waitFor { model.syncAuto }
        assertTrue(app.getSharedPreferences("celinium.sync.ui-test.prefs",0).getBoolean("auto",false))
        ui.onNodeWithText("断开连接").performScrollTo().performClick();ui.onNodeWithText("断开同步").performClick()
        waitFor { model.syncConnection==null }
        assertNull(SyncCredentials(app,"celinium.sync.ui-test.auth").load());assertEquals(1,model.data.cards.size)
    }
}
