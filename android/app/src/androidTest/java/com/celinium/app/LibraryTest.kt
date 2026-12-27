package com.celinium.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = LocalDate.of(2028, 2, 28)
    private lateinit var root: File
    private lateinit var library: Library
    private lateinit var original: File
    private val line = Stroke(Tool.PEN, .03f, listOf(Dot(.1f,.5f), Dot(.9f,.5f)))
    private val masks = listOf(Mask(.4f,.25f,.3f,.4f))

    @Before fun setUp() {
        root = Files.createTempDirectory(app.cacheDir.toPath(), "library-test-").toFile()
        library = Library(app, File(root, "source"))
        library.open(day)
        original = File(root, "question.png")
        makeImage(original, 180, 100)
    }

    @After fun tearDown() {
        library.close()
        root.deleteRecursively()
    }

    private fun makeImage(file: File, w: Int, h: Int, jpeg: Boolean = false) {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        file.outputStream().use {
            bitmap.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 95, it)
        }
        bitmap.recycle()
    }
    private fun import(): StudyCard {
        assertEquals(1, library.importFile(original, "几何.png", day).added)
        return library.snapshot.cards.values.single()
    }

    @Test fun deduplicationUsesDimensionsAndRepairsMissingMedia() {
        val card = import()
        library.update(card.copy(masks = masks))
        assertEquals(1, library.importFile(original, "different.name.png", day).duplicates)
        assertTrue(library.thumb(card.key).delete())
        library.importFile(original, "copy.png", day)
        assertTrue(library.thumb(card.key).length() > 0)
        assertTrue(library.image(card.key).delete())
        assertEquals(1, library.importFile(original, "copy.png", day).added)
        assertEquals(masks, library.snapshot.cards.getValue(card.key).masks)
        assertArrayEquals(original.readBytes(), library.image(card.key).readBytes())
        makeImage(original, 100, 180)
        assertEquals(1, library.importFile(original, "same-pixels.png", day).added)
        assertEquals(2, library.snapshot.cards.size)
    }

    @Test fun orientedJpegAndInvalidImages() {
        makeImage(original, 180, 100, jpeg = true)
        ExifInterface(original).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val card = import()
        assertEquals(100, card.width)
        assertEquals(180, card.height)
        assertTrue(card.key.endsWith(".png"))
        original.writeText("not an image")
        assertTrue(runCatching { library.importFile(original, "x.png", day) }.isFailure)
        assertEquals(1, library.snapshot.cards.size)
        assertTrue(runCatching { checkSize(16_385,1) }.isFailure)
        assertTrue(runCatching { checkSize(6_001,6_000) }.isFailure)
        checkSize(6_000,6_000)
    }

    @Test fun lockRetryRoundAndBackupRecovery() {
        val card = import()
        library.configure(Preferences(8, Appearance.DARK, motion = false))
        val round = Round.start(library.snapshot.cards, 8, day)!!.next(Grade.AGAIN)
        library.update(card.copy(progress = card.progress.rate(Grade.AGAIN, day), masks = masks), round)
        val snapshot = library.snapshot
        Library(app, library.root).use { other ->
            assertTrue(runCatching { other.open(day) }.isFailure)
            library.close()
            File(library.root,"state.json").writeText("broken")
            other.open(day.plusDays(1))
            assertEquals(snapshot, other.snapshot)
            assertEquals(library.settings, other.settings)
            assertTrue(other.alerts().contains("恢复"))
            assertTrue(other.root.listFiles()!!.any { it.name.startsWith("state.damaged-") && it.readText() == "broken" })
            other.changeRound(round.next(Grade.EASY))
        }
        library.open(day.plusDays(1))
        assertEquals(card.key, library.snapshot.round?.current)
    }

    @Test fun penEraserAndDeleteRespectOriginalAndDraft() {
        val card = import()
        val eraser = Stroke(Tool.ERASER,.10f,listOf(Dot(.5f,.25f), Dot(.5f,.75f)))
        val strokes = listOf(line, eraser)
        val draft = Draft(card.key,card.hash,false,strokes)
        library.drafts.write(draft)
        assertEquals(draft, library.drafts.load())
        library.drafts.write(draft.copy(strokes = emptyList(), masks = emptyList()))
        assertEquals(emptyList<Mask>(), library.drafts.load()!!.masks)
        library.saveProcess(card, strokes)
        val saved = library.snapshot.cards.getValue(card.key)
        val image = BitmapFactory.decodeFile(library.process(saved).path)
        assertEquals(Color.WHITE, image.getPixel(90,50))
        assertEquals(Color.rgb(216,55,54), image.getPixel(45,50))
        image.recycle()
        assertArrayEquals(original.readBytes(), library.image(card.key).readBytes())
        library.remove(saved,day)
        assertNull(library.drafts.load())
        assertTrue(library.snapshot.cards.isEmpty())
        assertFalse(library.image(card.key).exists())
        assertFalse(library.thumb(card.key).exists())
        assertFalse(library.process(saved).exists())
    }

    @Test fun portableBackupRoundTripMergesWithoutReplacingLocalRecords() {
        val card = import()
        val round = Round.start(library.snapshot.cards,10,day)!!.next(Grade.AGAIN)
        library.update(card.copy(progress = card.progress.rate(Grade.AGAIN,day), masks = masks), round)
        library.saveProcess(library.snapshot.cards.getValue(card.key),listOf(line))
        val zip = ByteArrayOutputStream().also { library.writeBackup(it) }.toByteArray()
        Library(app, File(root,"destination")).use { target ->
            target.open(day)
            assertEquals(1, target.restoreBackup(ByteArrayInputStream(zip), day).added)
            assertEquals(library.snapshot, target.snapshot)
            val restored = target.snapshot.cards.getValue(card.key)
            assertArrayEquals(library.process(restored).readBytes(), target.process(restored).readBytes())
            target.update(restored.copy(masks = emptyList()))
            assertEquals(1, target.restoreBackup(ByteArrayInputStream(zip), day).duplicates)
            assertEquals(1,target.snapshot.cards.size)
            assertTrue(target.snapshot.cards.getValue(card.key).masks.isEmpty())
        }
    }

    @Test fun incompleteBackupRollsBackAllNewFiles() {
        val card = import()
        library.saveProcess(card, listOf(line))
        val stream = ByteArrayOutputStream()
        ZipOutputStream(stream).use {
            it.putNextEntry(ZipEntry("state.json"))
            it.write(library.snapshot.encode().toByteArray())
            it.closeEntry()
            it.putNextEntry(ZipEntry("图库/" + card.key))
            it.write(original.readBytes())
            it.closeEntry()
        }
        Library(app, File(root,"destination")).use { target ->
            target.open(day)
            assertTrue(runCatching { target.restoreBackup(stream.toByteArray().inputStream(), day) }.isFailure)
            assertTrue(target.snapshot.cards.isEmpty())
            assertFalse(target.image(card.key).exists())
            assertFalse(target.thumb(card.key).exists())
        }
    }
}
