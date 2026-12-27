package com.celinium.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A small three-pass box filter approximates 14 dp blur on all supported Android versions.
 * Keep this separate from the original so an answer is never drawn during an asynchronous load. */
internal fun blurred(source: Bitmap, frameWidth: Int): Bitmap {
    val scale = min(1f, min(540f/max(source.width,source.height), frameWidth.toFloat()/source.width/3f))
    val w = max(1,(source.width*scale).roundToInt()); val h = max(1,(source.height*scale).roundToInt())
    val bitmap = Bitmap.createScaledBitmap(source,w,h,true)
    val data = IntArray(w*h)
    val tmp = IntArray(w*h)
    bitmap.getPixels(data,0,w,0,0,w,h)
    if (bitmap !== source) bitmap.recycle()
    val radius = (14f*w/max(1,frameWidth)).roundToInt().coerceIn(1,32)
    val d = 2 * radius + 1
    fun pass(src: IntArray, dst: IntArray, columns: Int, rows: Int, dx: Int, dy: Int) {
        for (row in 0 until rows) {
            var a = 0; var r = 0; var g = 0; var b = 0
            val base = row * dy
            for (i in -radius..radius) {
                val value = src[base + i.coerceIn(0,columns-1)*dx]
                a += value ushr 24; r += (value ushr 16) and 255; g += (value ushr 8) and 255; b += value and 255
            }
            for (x in 0 until columns) {
                dst[base+x*dx] = NativeColor.argb(a/d,r/d,g/d,b/d)
                val add = src[base+min(columns-1,x+radius+1)*dx]
                val sub = src[base+max(0,x-radius)*dx]
                a += (add ushr 24) - (sub ushr 24)
                r += ((add ushr 16) and 255) - ((sub ushr 16) and 255)
                g += ((add ushr 8) and 255) - ((sub ushr 8) and 255)
                b += (add and 255) - (sub and 255)
            }
        }
    }
    repeat(3) { pass(data,tmp,w,h,1,w); pass(tmp,data,h,w,w,1) }
    return Bitmap.createBitmap(data,w,h,Bitmap.Config.ARGB_8888)
}

@Composable internal fun Thumbnail(m: StudyModel, card: StudyCard, modifier: Modifier) {
    val image by produceState<Bitmap?>(null,card.hash) {
        value = withContext(Dispatchers.IO) { Bitmaps.load(m.store.thumb(card.key),thumbnail=true)
            ?: Bitmaps.load(m.store.image(card.key),maxSide=480) }
    }
    Box(modifier.background(Color.White),contentAlignment=Alignment.Center) {
        image?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit) }
    }
}

@Composable internal fun Frame(m: StudyModel, card: StudyCard, modifier: Modifier,
    process: Boolean = false, concealed: Boolean = false, zoomable: Boolean = false,
    editor: Editor? = null) {
    val file = if (process) m.store.process(card) else m.store.image(card.key)
    val masks = if (concealed) card.masks else emptyList()
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center) {
        val w = min(maxWidth.value,maxHeight.value * card.ratio).coerceAtLeast(1f)
        val h = min(maxHeight.value,w / card.ratio).coerceAtLeast(1f)
        val label = if (process) "我的手写过程" else card.label + "，原题"
        val key = if (process) card.revision else 0L
        key(card.hash,file.path,key) {
            var image by remember { mutableStateOf<Bitmap?>(null) }
            var error by remember { mutableStateOf(false) }
            LaunchedEffect(file) {
                image = withContext(Dispatchers.IO) { runCatching { Bitmaps.load(file) }.getOrNull() }
                error = image == null
            }
            val base = image
            val blur by produceState<Bitmap?>(null,base,w,concealed) {
                if (concealed && base != null) value = withContext(Dispatchers.Default) { blurred(base,w.roundToInt()) }
            }
            val ready = base != null && (!concealed || blur != null)
            val click = if (zoomable && ready && !concealed) Modifier.clickable(role=Role.Button,onClickLabel="放大查看$label") {
                m.zoom = Preview(card,process)
            } else Modifier
            Box(Modifier.size(w.dp,h.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).then(click),contentAlignment=Alignment.Center) {
                when {
                    error -> Label("无法打开图片",14,500,Color(0xffae2725))
                    !ready -> CircularProgressIndicator(Modifier.size(28.dp),color=palette.primary,strokeWidth=3.dp)
                    else -> {
                        val bitmap = if (concealed && masks.isEmpty()) blur!! else base!!
                        Image(bitmap.asImageBitmap(),if (concealed) "题目，已遮住答案" else label,
                            Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                        if (masks.isNotEmpty()) {
                            val filtered = blur!!.asImageBitmap()
                            Canvas(Modifier.fillMaxSize()) {
                                val out = IntSize(size.width.roundToInt(),size.height.roundToInt())
                                for (r in masks) {
                                    val top = Offset(r.x*size.width,r.y*size.height)
                                    val rect = Size(r.width*size.width,r.height*size.height)
                                    clipRect(top.x,top.y,top.x+rect.width,top.y+rect.height) {
                                        drawImage(filtered,dstSize=out)
                                        drawRect(Color(0xa6dcdaf5),top,rect)
                                        drawRect(Color(0x806442d6),top,rect,style=Outline(4.dp.toPx()))
                                    }
                                }
                            }
                        }
                        if (editor != null) {
                            val density = LocalDensity.current.density
                            val desc = if (editor.masking) "拖动绘制遮挡区域，点按已有区域可移除" else "红笔手写画布，支持触控笔压感、手指和鼠标"
                            key(editor) {
                                AndroidView(factory={ InkView(it,m,editor,density) },modifier=Modifier.fillMaxSize().semantics { contentDescription=desc },
                                    update={ it.refresh(editor.strokes,editor.masks,editor.tool,m.busy) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Software bitmap contains only transparent ink. A single pointer owns a whole stroke. */
internal class InkView(context: Context, private val model: StudyModel, private val edit: Editor, private val density: Float) : View(context) {
    private var buffer: Bitmap? = null
    private var ink: NativeCanvas? = null
    private val pen = InkRenderer.paint()
    private val cover = Paint(Paint.ANTI_ALIAS_FLAG)
    private var history: List<Stroke> = emptyList()
    private var masks: List<Mask> = emptyList()
    private var tool = Tool.PEN
    private var blocked = false
    private var pointer = -1
    private var live: Stroke? = null
    private val points = ArrayList<Dot>()
    fun refresh(strokes: List<Stroke>, rectangles: List<Mask>, active: Tool, busy: Boolean) {
        tool = active; blocked = busy
        if (history !== strokes) { history = strokes; redraw() }
        if (masks !== rectangles) { masks = rectangles; invalidate() }
    }
    override fun onSizeChanged(w: Int,h: Int,oldw: Int,oldh: Int) {
        if (w < 1 || h < 1 || edit.masking) return
        if (pointer >= 0) finish()
        buffer = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        ink = NativeCanvas(buffer!!); redraw()
    }
    private fun redraw() {
        buffer?.eraseColor(NativeColor.TRANSPARENT)
        ink?.let { InkRenderer.draw(it,history,width.toFloat(),height.toFloat()) }
        invalidate()
    }
    override fun onDraw(canvas: NativeCanvas) {
        if (!edit.masking) { buffer?.let { canvas.drawBitmap(it,0f,0f,null) }; return }
        fun show(r: Mask) {
            cover.style = Paint.Style.FILL; cover.color = 0x70946df7
            canvas.drawRect(r.x*width,r.y*height,(r.x+r.width)*width,(r.y+r.height)*height,cover)
            cover.color = 0xff5030b6.toInt(); cover.strokeWidth = max(2f*density,width*.003f); cover.style=Paint.Style.STROKE
            canvas.drawRect(r.x*width,r.y*height,(r.x+r.width)*width,(r.y+r.height)*height,cover)
        }
        masks.forEach(::show)
        if (points.isNotEmpty()) Mask.between(points.first(),points.last())?.let(::show)
    }
    private fun point(e: MotionEvent, index: Int, historical: Int = -1) {
        val x = if (historical < 0) e.getX(index) else e.getHistoricalX(index,historical)
        val y = if (historical < 0) e.getY(index) else e.getHistoricalY(index,historical)
        val stylus = e.getToolType(index) == MotionEvent.TOOL_TYPE_STYLUS
        val pressure = if (!stylus) .5f else if (historical < 0) e.getPressure(index) else e.getHistoricalPressure(index,historical)
        val b = Dot((x/width).coerceIn(0f,1f),(y/height).coerceIn(0f,1f),pressure.coerceIn(.08f,1f))
        val a = points.lastOrNull() ?: b
        points.add(b)
        if (!edit.masking) InkRenderer.segment(ink ?: return,pen,live!!,a,b,width.toFloat(),height.toFloat())
    }
    private fun finish() {
        if (pointer < 0) return
        pointer = -1; edit.pointerDown = false; parent?.requestDisallowInterceptTouchEvent(false)
        if (points.isNotEmpty()) {
            if (edit.masking) {
                val a = points.first(); val rect = Mask.between(a,points.last())
                if (rect != null) model.changeMasks(masks + rect) else {
                    val i = masks.indexOfLast { it.contains(a.x,a.y) }
                    if (i >= 0) model.changeMasks(masks.filterIndexed { index,_ -> index != i })
                }
                masks = edit.masks
            } else {
                model.stroke(live!!.copy(points=points.toList()))
                history = edit.strokes
            }
        }
        points.clear(); live = null; invalidate()
    }
    override fun onDetachedFromWindow() { finish(); super.onDetachedFromWindow() }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (blocked || width <= 0 || height <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                pointer = event.getPointerId(0); edit.pointerDown = true
                val erasing = tool == Tool.ERASER || event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                    event.isButtonPressed(MotionEvent.BUTTON_STYLUS_PRIMARY)
                live = Stroke(if (erasing) Tool.ERASER else Tool.PEN, (if (erasing) 30f else 3.4f)*density/width, emptyList())
                point(event,0); invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(pointer)
                if (i >= 0) {
                    for (h in 0 until event.historySize) point(event,i,h)
                    point(event,i); invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_UP -> if (event.getPointerId(event.actionIndex) == pointer) {
                point(event,event.actionIndex); finish(); performClick()
            }
            MotionEvent.ACTION_CANCEL -> finish()
        }
        return true
    }
}
