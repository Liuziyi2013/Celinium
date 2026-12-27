package com.celinium.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.DragEvent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class Inputs(val files: () -> Unit, val paste: () -> Unit, val directory: (Uri?) -> Unit,
                      val export: () -> Unit, val restore: () -> Unit)
internal val LocalInputs = staticCompositionLocalOf<Inputs> { error("文件选择器尚未就绪") }

class MainActivity : ComponentActivity() {
    internal val model by viewModels<StudyModel>()
    private var dragging by mutableStateOf(false)
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) model.importUris(uris)
    }
    private val folders = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.setInbox(uri)
    }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) model.archive(uri, restore = false)
    }
    private val restore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.archive(uri, restore = true)
    }
    private val inputs = Inputs(
        files = { runCatching { picker.launch(arrayOf("image/*")) }.onFailure { model.notify("未找到系统文件选择器，请从相册分享图片。") } },
        paste = { pasteImage() },
        directory = { uri -> runCatching { folders.launch(uri) }.onFailure { model.notify("此设备不支持选择文件夹。") } },
        export = { runCatching { export.launch("Celinium-"+java.time.LocalDate.now()+".zip") }
            .onFailure { model.notify("无法打开系统文件保存窗口。") } },
        restore = { runCatching { restore.launch(arrayOf("application/zip", "application/x-zip-compressed")) }
            .onFailure { model.notify("无法打开系统文件选择器。") } }
    )
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) { model.tick(); delay(2000) }
            }
        }
        window.decorView.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> {
                    dragging = model.ready && event.clipDescription?.hasMimeType("image/*") == true
                    dragging
                }
                DragEvent.ACTION_DROP -> {
                    val grant = requestDragAndDropPermissions(event)
                    model.importUris(event.clipData.images()) { grant?.release() }
                    dragging = false; true
                }
                DragEvent.ACTION_DRAG_ENDED -> { dragging = false; true }
                else -> true
            }
        }
        setContent {
            CompositionLocalProvider(LocalInputs provides inputs) { Celinium(model,dragging) }
        }
    }
    override fun onStop() { model.checkpoint(); super.onStop() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }
    private fun ClipData?.images(): List<Uri> = if (this == null) emptyList() else (0 until itemCount)
        .mapNotNull { getItemAt(it).uri }.filter { it.scheme == "content" }
    private fun pasteImage() {
        val images = runCatching { getSystemService(ClipboardManager::class.java)?.primaryClip.images() }.getOrDefault(emptyList())
        if (images.isEmpty()) model.notify("剪贴板里没有可读取的图片，请从相册分享或选择截图。")
        else model.importUris(images)
    }
    private fun receive(intent: Intent?) {
        if (intent == null || intent.action !in listOf(Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE) ||
            intent.type?.startsWith("image/") != true) return
        val uris = runCatching {
            val stream = if (intent.action == Intent.ACTION_SEND_MULTIPLE)
                IntentCompat.getParcelableArrayListExtra(intent,Intent.EXTRA_STREAM,Uri::class.java).orEmpty()
            else listOfNotNull(IntentCompat.getParcelableExtra(intent,Intent.EXTRA_STREAM,Uri::class.java))
            (stream + intent.clipData.images()).distinct().filter { it.scheme == "content" }
        }.getOrDefault(emptyList())
        if (uris.isNotEmpty()) model.importUris(uris)
        else model.notify("无法读取分享的图片，请重新选择。")
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        shortcut(keyCode, event) || super.onKeyDown(keyCode, event)

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
        shortcut(keyCode, event) || super.onKeyShortcut(keyCode, event)

    private fun shortcut(key: Int, event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || !model.ready || event.repeatCount != 0) return false
        when {
            key == KeyEvent.KEYCODE_ESCAPE && model.canBack -> model.back()
            event.isCtrlPressed && key == KeyEvent.KEYCODE_Z && model.editor != null && model.confirm == null -> model.undoEdit()
            model.overlay || model.drawer -> return false
            event.isCtrlPressed && key == KeyEvent.KEYCODE_F -> model.go(Page.LIBRARY, true)
            event.isCtrlPressed && key == KeyEvent.KEYCODE_V && model.editor == null && !model.searchFocused -> pasteImage()
            !model.studying -> return false
            key == KeyEvent.KEYCODE_DPAD_LEFT -> model.navigate(-1)
            key == KeyEvent.KEYCODE_DPAD_RIGHT -> model.navigate(1)
            key == KeyEvent.KEYCODE_SPACE -> model.reveal()
            key in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_3 -> model.grade(Grade.entries[key - KeyEvent.KEYCODE_1])
            else -> return false
        }
        return true
    }
}
