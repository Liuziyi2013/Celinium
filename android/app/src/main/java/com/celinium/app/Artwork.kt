package com.celinium.app

import android.content.Context
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.Xml
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import kotlin.math.max
import kotlin.math.min

private typealias DrawCommand = (NativeCanvas, Int, Float) -> Unit

/** Paths and labels come from the same artwork as the desktop. Parse once, then draw natively. */
internal class Artwork(context: Context) {
    private val font = context.resources.getFont(R.font.chordweave)
    private val icons = mutableMapOf<String, Path>()
    private val scenes = mutableMapOf<String, Scene>()
    private val gradients = mutableMapOf<String, Gradient>()
    private class Gradient(val startX: Float, val startY: Float, val endX: Float, val endY: Float) {
        val colors = mutableListOf<Int>()
        val stops = mutableListOf<Float>()
        fun shader(bounds: RectF) = LinearGradient(
            bounds.left + bounds.width() * startX, bounds.top + bounds.height() * startY,
            bounds.left + bounds.width() * endX, bounds.top + bounds.height() * endY,
            colors.toIntArray(), stops.toFloatArray(), Shader.TileMode.CLAMP
        )
    }
    private class Scene(val width: Float, val height: Float) {
        val commands = mutableListOf<DrawCommand>()
    }
    init {
        val data = JSONObject(context.assets.open("icons.json").bufferedReader().use { it.readText() })
        for ((key, prefix) in listOf("shapes" to "", "solidShapes" to "solid_")) {
            val items = data.getJSONObject(key)
            for (id in items.keys()) icons[prefix + id] = PathParser.createPathFromPathData(items.getString(id))!!.apply {
                fillType = Path.FillType.EVEN_ODD
            }
        }
        context.assets.open("art.xml").use { input ->
            val xml = Xml.newPullParser().apply { setInput(input, "UTF-8") }
            var scene: Scene? = null
            var gradient: Gradient? = null
            fun attr(name: String) = xml.getAttributeValue(null,name).orEmpty()
            fun number(name: String) = attr(name).trimEnd('%').toFloatOrNull() ?: 0f
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.END_TAG) {
                    when (xml.name) {
                        "scene" -> scene = null
                        "linearGradient" -> gradient = null
                        "g" -> scene?.commands?.add { c,_,_ -> c.restore() }
                    }
                    continue
                }
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name) {
                    "linearGradient" -> {
                        gradient = Gradient(number("x1")/100,number("y1")/100,number("x2")/100,number("y2")/100)
                        gradients[attr("id")] = gradient
                    }
                    "stop" -> {
                        gradient!!.colors.add(parseColor(attr("stop-color")))
                        gradient.stops.add(number("offset"))
                    }
                    "scene" -> {
                        scene = Scene(number("width"), number("height"))
                        scenes[attr("name")] = scene
                    }
                    "g" -> {
                        val transform = attr("transform")
                        val flower = attr("class") == "finish-flower"
                        val values = Regex("-?[0-9]+(?:[.][0-9]+)?").findAll(transform).map { it.value.toFloat() }.toList()
                        scene!!.commands.add { c,_,progress ->
                            c.save()
                            if (flower) {
                                val scale = .6f + .4f * progress
                                c.rotate(-42f * (1f - progress),300f,210f)
                                c.scale(scale,scale,300f,210f)
                            }
                            if (transform.startsWith("rotate")) c.rotate(values[0],values[1],values[2])
                            if (transform.startsWith("translate")) { c.translate(values[0],values[1]); c.scale(values[2],values[2]) }
                        }
                    }
                    "text" -> {
                        val x = number("x"); val y = number("y")
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                            typeface = font; textSize = number("font-size"); color = parseColor(attr("fill"))
                            fontVariationSettings = "'wght' ${attr("font-weight")}"
                            textAlign = if (attr("text-anchor") == "start") Paint.Align.LEFT else Paint.Align.CENTER
                        }
                        val text = xml.nextText()
                        scene!!.commands.add { c,_,_ -> c.drawText(text,x,y,paint) }
                    }
                    "rect", "ellipse", "circle", "path" -> {
                        val x = number("x"); val y = number("y"); val rx = number("rx"); val ry = number("ry")
                        val cx = number("cx"); val cy = number("cy")
                        val shape = when (xml.name) {
                            "rect" -> Path().apply { addRoundRect(x,y,x+number("width"),y+number("height"),rx,rx,Path.Direction.CW) }
                            "ellipse" -> Path().apply { addOval(cx-rx,cy-ry,cx+rx,cy+ry,Path.Direction.CW) }
                            "circle" -> Path().apply { addCircle(cx,cy,number("r"),Path.Direction.CW) }
                            else -> PathParser.createPathFromPathData(attr("d"))!!
                        }
                        val line = attr("fill") == "none"
                        val fill = attr(if (line) "stroke" else "fill")
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            if (line) {
                                style = Paint.Style.STROKE; strokeWidth = number("stroke-width")
                                strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
                            }
                            if (fill.startsWith("url")) {
                                val bounds = RectF()
                                @Suppress("DEPRECATION")
                                shape.computeBounds(bounds, true)
                                shader = gradients.getValue(fill.substringAfter('#').substringBefore(')')).shader(bounds)
                            } else if (fill != "currentColor") color = parseColor(fill)
                        }
                        scene!!.commands.add { c,tint,_ ->
                            if (fill == "currentColor") paint.color = tint
                            c.drawPath(shape,paint)
                        }
                    }
                }
            }
        }
    }
    private fun parseColor(text: String): Int = NativeColor.parseColor(
        if (text.length == 4 && text.startsWith('#')) "#" + text.drop(1).map { "$it$it" }.joinToString("") else text
    )
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.9f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    fun icon(canvas: NativeCanvas, name: String, side: Float, tint: Int, filled: Boolean) {
        val solid = (filled || name == "pause" || name == "play") && "solid_$name" in icons
        val path = icons.getValue(if (solid) "solid_$name" else name)
        iconPaint.style = if (solid) Paint.Style.FILL else Paint.Style.STROKE
        iconPaint.color = tint
        canvas.save(); canvas.scale(side/24f,side/24f); canvas.drawPath(path,iconPaint); canvas.restore()
    }
    fun scene(canvas: NativeCanvas, name: String, w: Float, h: Float, tint: Int, crop: Boolean = true, bloom: Float = 1f) {
        val scene = scenes.getValue(name)
        val scale = if (crop) max(w / scene.width,h / scene.height) else min(w / scene.width,h / scene.height)
        canvas.save(); canvas.clipRect(0f,0f,w,h)
        canvas.translate((w-scene.width*scale)/2,(h-scene.height*scale)/2); canvas.scale(scale,scale)
        for (command in scene.commands) command(canvas,tint,bloom)
        canvas.restore()
    }
    private val rolls = listOf(listOf("waves","chemistry","landscape","timer"),listOf("english","orbit","chart","waves"),
        listOf("timer","geometry","english","landscape"),listOf("landscape","waves","chemistry","geometry"),
        listOf("orbit","chart","timer","english"))
    private val speeds = floatArrayOf(63f,72f,58f,68f,62f)
    private val offsets = floatArrayOf(-.18f,-.08f,-.24f,-.06f,-.20f)
    private val narrowOffsets = floatArrayOf(0f,-.15f,-.39f,-.05f,0f)
    private val clip = Path()
    fun film(canvas: NativeCanvas, w: Float, h: Float, time: Float, narrow: Boolean) {
        val width = w * if (narrow) .345f else .21f
        val gap = w * if (narrow) .026f else .0185f
        val indices = if (narrow) 1..3 else 0..4
        var x = (w - width * (indices.last - indices.first + 1) - gap * (indices.last - indices.first))/2f
        for (i in indices) {
            val strip = rolls[i]
            val total = strip.sumOf { (scenes.getValue(it).height * width / 240f + gap).toDouble() }.toFloat()
            val start = w * (if (narrow) narrowOffsets else offsets)[i]
            var y = start + time % speeds[i] / speeds[i] * total * if (i % 2 == 1) 1 else -1
            while (y > 0) y -= total
            while (y < h) for (id in strip) {
                val height = scenes.getValue(id).height * width / 240f
                if (y < h && y + height > 0) {
                    canvas.save(); canvas.translate(x,y)
                    clip.rewind(); clip.addRoundRect(0f,0f,width,height,width*.126f,width*.126f,Path.Direction.CW)
                    canvas.clipPath(clip); scene(canvas,id,width,height,0); canvas.restore()
                }
                y += height + gap
            }
            x += width + gap
        }
    }
}

internal val LocalArt = staticCompositionLocalOf<Artwork> { error("Artwork missing") }

@Composable internal fun Glyph(name: String, tint: Color, size: Int = 24, filled: Boolean = false) {
    val artwork = LocalArt.current
    Canvas(Modifier.size(size.dp)) { artwork.icon(drawContext.canvas.nativeCanvas,name,this.size.minDimension,tint.toArgb(),filled) }
}
@Composable internal fun Illustration(name: String, modifier: Modifier, tint: Color = Color.Unspecified, crop: Boolean = true) {
    val artwork = LocalArt.current
    Canvas(modifier) { artwork.scene(drawContext.canvas.nativeCanvas,name,size.width,size.height,tint.toArgb(),crop) }
}
/** Match the desktop flower's spring without moving the check, shadow or confetti. */
@Composable internal fun FinishArt(modifier: Modifier) {
    val art = LocalArt.current
    val motion = LocalMotion.current
    val bloom = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) bloom.animateTo(1f, tween(860, easing=CubicBezierEasing(.24f,1.38f,.36f,1f)))
        else bloom.snapTo(1f)
    }
    Canvas(modifier) {
        drawRect(Color(0xffc9b7ff))
        art.scene(drawContext.canvas.nativeCanvas,"finish",size.width,size.height,0,crop=false,bloom=bloom.value)
    }
}
@Composable internal fun Badge(name: String, side: Int, color: Color, glyph: Color) {
    Box(Modifier.size(side.dp),contentAlignment = Alignment.Center) {
        Illustration(name,Modifier.fillMaxSize(),color)
        Glyph(name,glyph,(side * .46f).toInt(),name == "star")
    }
}
@Composable internal fun Film(narrow: Boolean, playing: Boolean) {
    val artwork = LocalArt.current
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) {
        if (playing) {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                elapsed += (now-last).coerceIn(0L,80_000_000L); last = now
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xffc9b6f9))
        if (size.width > 0 && size.height > 0) artwork.film(drawContext.canvas.nativeCanvas,size.width,size.height,elapsed / 1e9f,narrow)
    }
}
