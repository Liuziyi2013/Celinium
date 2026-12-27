package com.celinium.app

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.min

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
