package com.celinium.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.time.LocalDate
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the actual JNI sync core and Android media/state apply against loopback test servers. */
@RunWith(AndroidJUnit4::class)
class SyncCoreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var base: File
    private val line = Stroke(Tool.PEN,.04f,listOf(Dot(.15f,.5f),Dot(.8f,.5f)))

    @Before fun setUp() { base=Files.createTempDirectory(app.cacheDir.toPath(),"sync-core-").toFile() }
    @After fun tearDown() { base.deleteRecursively() }

    private fun reachable(port:Int)=runCatching { Socket().use { it.connect(InetSocketAddress("10.0.2.2",port),700) } }.isSuccess
    private fun question(file:File) {
        val bitmap=Bitmap.createBitmap(180,110,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap);canvas.drawColor(Color.WHITE)
        val paint=android.graphics.Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.rgb(70,45,120);strokeWidth=4f }
        canvas.drawLine(24f,80f,150f,24f,paint);canvas.drawCircle(90f,55f,30f,paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle()
    }
    private fun nativePlan(root:File,connection:SyncConnection,label:String,resolution:String="",token:String=""):JSONObject {
        val temp=File(base,"work-$label-"+UUID.randomUUID()).apply { mkdirs() }
        val options=JSONObject().put("library",connection.library).put("resolution",resolution).put("token",token)
        val raw=SyncNative.nativePrepare(root.absolutePath,temp.absolutePath,connection.coreJson().toString(),options.toString())
        val envelope=JSONObject(raw)
        assertTrue("native error: "+raw,envelope.getBoolean("ok"))
        val plan=envelope.getJSONObject("data");plan.put("_work",temp.absolutePath);return plan
    }
    private fun sync(library:Library,connection:SyncConnection,label:String):Pair<JSONObject,JSONObject> {
        val plan=nativePlan(library.root,connection,label)
        val work=File(plan.getString("_work"))
        try { val report=library.applySync(plan,work);return report to plan } finally { work.deleteRecursively() }
    }
    // The Windows QA harness owns an isolated test profile, never real study data.
    @Test fun interoperateWithDesktop() {
        val args = InstrumentationRegistry.getArguments()
        val path = args.getString("interop") ?: ""
        assumeTrue("Run via tests/native-sync.cjs",path.matches(Regex("[a-z0-9-]{1,64}")))
        val endpoint = when (args.getString("protocol")) {
            "webdav" -> "http://10.0.2.2:18080/dav"
            "smb" -> "smb://10.0.2.2:14450/CeliniumQA"
            else -> error("Missing protocol")
        }
        val conn = SyncConnection("$endpoint/$path", "celinium", "test-password", true)
        val root = File(base,"cross-platform")
        Library(app,root).use { lib ->
            lib.open()
            val (report,_) = sync(lib,conn,"desktop-pull")
            assertFalse(report.getBoolean("created"))
            val card = lib.snapshot.cards.values.single()
            assertEquals("几何",card.subject)
            assertEquals(1360,card.width)
            assertEquals(800,card.height)
            assertEquals(Grade.GOOD,card.progress.lastGrade)
            assertTrue(lib.image(card.key).isFile && lib.thumb(card.key).isFile)
            val pinned = conn.copy(library=report.getString("library"))
            when {
                app.packageName.contains(".wear.") -> {
                    assertNotNull(card.ink)
                    assertTrue(lib.process(card).isFile)
                    assertEquals(2,card.masks.size)
                    lib.update(card.copy(progress = card.progress.rate(Grade.EASY, LocalDate.now())))
                }
                app.packageName.contains(".watch.") -> {
                    assertNotNull(card.ink)
                    assertTrue(lib.process(card).isFile)
                    assertEquals(1,card.masks.size)
                    lib.update(card.copy(masks = card.masks + Mask(.5f,.5f,.25f,.25f)))
                }
                else -> {
                    assertNull(card.ink)
                    lib.update(card.copy(masks=listOf(Mask(.125f,.25f,.25f,.25f))))
                    lib.saveProcess(lib.snapshot.cards.getValue(card.key),listOf(line))
                }
            }
            val (sent,_) = sync(lib,pinned,"desktop-push")
            assertEquals(0,sent.getJSONArray("conflicts").length())
            assertEquals(1,sent.getInt("uploaded"))
            assertEquals(report.getInt("version")+1,sent.getInt("version"))
            val (quiet,_) = sync(lib,pinned,"desktop-check")
            assertEquals(0,quiet.getInt("downloaded"))
            assertEquals(0,quiet.getInt("uploaded"))
        }
        Library(app,root).use { lib ->
            lib.open()
            assertEquals("几何",lib.snapshot.cards.values.single().subject)
        }
    }

    @Test fun jniAndStorageRoundTripOverWebDavAndSmb() {
        val fixture=InstrumentationRegistry.getArguments().getString("syncFixture").orEmpty()
        assumeTrue("Use an isolated test fixture",fixture.matches(Regex("[a-z0-9-]{1,64}")))
        assertTrue(reachable(18080) && reachable(14450))
        val servers=listOf(
            "webdav" to "http://10.0.2.2:18080/dav/$fixture",
            "smb" to "smb://10.0.2.2:14450/CeliniumQA/$fixture"
        )
        for((label,address) in servers){
            val rootA=File(base,"$label-a");val source=File(base,"$label-source.png");question(source)
            val libraryA=Library(app,rootA);libraryA.open(LocalDate.now());libraryA.configure(Preferences(motion=false))
            assertEquals(1,libraryA.importFile(source,"同步几何.png",LocalDate.now()).added)
            val imported=libraryA.snapshot.cards.values.single()
            libraryA.update(imported.copy(masks=listOf(Mask(.2f,.2f,.2f,.3f))),libraryA.snapshot.round)
            libraryA.saveProcess(libraryA.snapshot.cards.getValue(imported.key),listOf(line))
            val savedA=libraryA.snapshot.cards.getValue(imported.key)
            val a=SyncConnection(address,"celinium","test-password",true)
            val (first,firstPlan)=sync(libraryA,a,"$label-a0")
            assertTrue(firstPlan.isNull("cursor").not())
            val libraryId=first.getString("library");assertEquals(32,libraryId.length)
            assertFalse(first.getJSONArray("conflicts").length()>0)
            val connected=a.copy(library=libraryId)
            val (_,quiet0)=sync(libraryA,connected,"$label-aquiet");assertEquals(0,quiet0.getJSONObject("report").getInt("uploaded"));assertEquals(0,quiet0.getJSONObject("report").getInt("downloaded"))

            val libraryB=Library(app,File(base,"$label-b"));libraryB.open(LocalDate.now());libraryB.configure(Preferences(motion=false))
            assertTrue(libraryB.snapshot.cards.isEmpty())
            val (second,_)=sync(libraryB,a,"$label-b0")
            assertFalse(second.getBoolean("created"));assertEquals(libraryId,second.getString("library"));assertEquals(1,libraryB.snapshot.cards.size)
            val bCard=libraryB.snapshot.cards.getValue(savedA.key)
            assertArrayEquals(libraryA.image(savedA.key).readBytes(),libraryB.image(bCard.key).readBytes())
            assertNotNull(bCard.ink);assertArrayEquals(libraryA.process(savedA).readBytes(),libraryB.process(bCard).readBytes())
            assertEquals(savedA.masks,bCard.masks);assertEquals(savedA.progress,bCard.progress)
            // Independent edits on the two devices: A grades, B changes masks and rewrites the process.
            val today=LocalDate.now()
            libraryA.update(libraryA.snapshot.cards.getValue(savedA.key).copy(progress=libraryA.snapshot.cards.getValue(savedA.key).progress.rate(Grade.EASY,today)))
            val nextInk=Stroke(Tool.PEN,.06f,listOf(Dot(.22f,.25f),Dot(.72f,.78f)))
            libraryB.update(libraryB.snapshot.cards.getValue(savedA.key).copy(masks=listOf(Mask(.1f,.15f,.4f,.45f))))
            libraryB.saveProcess(libraryB.snapshot.cards.getValue(savedA.key),listOf(nextInk))
            val (uploadA,_)=sync(libraryA,connected,"$label-a-grade");val gradeVersion=uploadA.getInt("version")
            val (mergeB,_)=sync(libraryB,connected,"$label-b-merge");assertFalse(mergeB.getJSONArray("conflicts").length()>0)
            assertTrue(mergeB.getInt("version")>gradeVersion)
            assertNull("Peer review should clear the stale local queue",libraryB.snapshot.round?.current)
            val (pullA,_)=sync(libraryA,connected,"$label-a-pull");assertFalse(pullA.getJSONArray("conflicts").length()>0)
            assertNull(libraryA.snapshot.round?.current)
            val finalA=libraryA.snapshot.cards.getValue(savedA.key);val finalB=libraryB.snapshot.cards.getValue(savedA.key)
            assertEquals(Grade.EASY,finalA.progress.lastGrade);assertEquals(finalA.progress,finalB.progress);assertEquals(finalA.masks,finalB.masks);assertEquals(listOf(Mask(.1f,.15f,.4f,.45f)),finalA.masks)
            assertArrayEquals(libraryB.process(finalB).readBytes(),libraryA.process(finalA).readBytes())
            // Wrong credentials never reach apply.
            val bad=nativePlanEnvelope(rootA,connected.copy(password="wrong-password"),"$label-bad");assertFalse(bad.getBoolean("ok"));assertTrue(bad.getString("error"),bad.getString("error").contains("服务器拒绝访问"))
            libraryB.close();libraryA.close()
            println("Android JNI sync ok: $label version=$gradeVersion")
        }
    }
    private fun nativePlanEnvelope(root:File,connection:SyncConnection,label:String):JSONObject {
        val temp=File(base,"work-$label").apply { mkdirs() }
        val options=JSONObject().put("library",connection.library).put("resolution","").put("token","")
        val raw=SyncNative.nativePrepare(root.absolutePath,temp.absolutePath,connection.coreJson().toString(),options.toString())
        temp.deleteRecursively();return JSONObject(raw)
    }
    @Test fun androidKeystoreSealsCredentialsAndClearsThem(){
        val credentials=SyncCredentials(app,"celinium.sync.test");credentials.clear()
        val expected=SyncConnection("https://nas.example.test/dav/题库","reader@example","secret-one",true,"0123456789abcdef0123456789abcdef")
        val value=expected
        credentials.save(value);assertEquals(value,credentials.load())
        val prefs=app.getSharedPreferences("celinium.sync.test",0)
        assertTrue(prefs.all.isNotEmpty());assertFalse(prefs.all.values.joinToString("|").contains("secret-one"));assertFalse(prefs.all.values.joinToString("|").contains("reader@example"))
        credentials.save(value.copy(address="obsolete://nas/old",allowPlain=true))
        assertNull(credentials.load())
        credentials.clear();assertNull(credentials.load());assertTrue(prefs.all.isEmpty())
    }
}
