package com.celinium.app

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Translation is in viewport pixels. Keep the content under the fingers fixed while scaling. */
internal class Viewport(private val ratio: Float) {
    var scale by mutableFloatStateOf(1f); private set
    var pan by mutableStateOf(Offset.Zero); private set
    var size by mutableStateOf(IntSize.Zero); private set
    fun resize(next: IntSize) {
        size = next
        transform(scale)
    }
    fun transform(target: Float, pivot: Offset = Offset.Zero, drag: Offset = Offset.Zero) {
        val next = target.coerceIn(1f, 6f)
        val width = min(size.width.toFloat(), size.height * ratio)
        val x = ((width * next - size.width) / 2).coerceAtLeast(0f)
        val y = ((width / ratio * next - size.height) / 2).coerceAtLeast(0f)
        val moved = pivot + (pan - pivot) * (next / scale) + drag
        pan = if (next == 1f) Offset.Zero else Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
        scale = next
    }
}

@Composable internal fun ImageViewer(m: StudyModel, preview: Preview) {
    val card = preview.card
    val title = card.label + if (preview.process) "，我的过程" else "，原题"
    val state = remember(preview) { Viewport(card.ratio) }
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    var failed by remember(preview) { mutableStateOf(false) }
    val image by produceState<Bitmap?>(null, preview) {
        val file = if (preview.process) m.store.process(card) else m.store.image(card.key)
        value = withContext(Dispatchers.IO) { runCatching { Bitmaps.load(file, maxSide = 4096) }.getOrNull() }
        failed = value == null
    }
    val step = .25f
    Column(Modifier.fillMaxSize().background(palette.bg).semantics { dialog(); paneTitle = "查看大图" }
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Plus, Key.Equals, Key.NumPadAdd -> state.transform(state.scale + step)
                Key.Minus, Key.NumPadSubtract -> state.transform(state.scale - step)
                Key.Zero, Key.NumPad0 -> state.transform(1f)
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusRequester(requester).focusable().padding(8.dp), verticalArrangement = gap) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            if (screen.width >= 360) Label(title, if (screen.phone) 16 else 21, 600,
                modifier = Modifier.weight(1f).padding(start = 8.dp), lines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Segment("", "minus", 0, 3, description = "缩小", enabled = state.scale > 1f) { state.transform(state.scale - step) }
                Segment((state.scale * 100).roundToInt().toString()+"%", null, 1, 3, Modifier.width(82.dp),
                    description = "适应窗口", pad = 2) { state.transform(1f) }
                Segment("", "plus", 2, 3, description = "放大", enabled = state.scale < 6f) { state.transform(state.scale + step) }
            }
            if (screen.width < 360) Spacer(Modifier.weight(1f))
            IconAction("close", "关闭大图") { m.zoom = null }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(palette.surface)
            .onSizeChanged(state::resize)
            .pointerInput(state) {
                detectTapGestures(onDoubleTap = { point ->
                    state.transform(if (state.scale > 1f) 1f else 2f, point - Offset(size.width / 2f, size.height / 2f))
                })
            }.pointerInput(state) {
                detectTransformGestures { centroid, pan, factor, _ ->
                    state.transform(state.scale * factor, centroid - Offset(size.width / 2f, size.height / 2f), pan)
                }
            }, contentAlignment = Alignment.Center) {
            val bitmap = image
            when {
                failed -> Label("无法打开图片", color = palette.danger)
                bitmap == null -> CircularProgressIndicator()
                else -> Image(bitmap.asImageBitmap(), title, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = state.scale; scaleY = state.scale
                    translationX = state.pan.x; translationY = state.pan.y
                }, contentScale = ContentScale.Fit)
            }
        }
    }
}
