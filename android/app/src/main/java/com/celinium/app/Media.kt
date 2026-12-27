package com.celinium.app

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_BYTES = 64L * 1024 * 1024
internal fun checkSize(width: Int, height: Int) {
    require(width in 1..16384 && height in 1..16384 && width.toLong() * height <= 36_000_000L) {
        "图片尺寸过大或无效，请先裁剪。"
    }
}

// A replacement is published only after its entire contents have reached the filesystem.
internal fun File.replaceWith(write: (FileOutputStream) -> Unit) {
    val tmp = File.createTempFile(".cel-", ".tmp", parentFile)
    try {
        FileOutputStream(tmp).use { stream -> write(stream); stream.fd.sync() }
        check(tmp.renameTo(this)) { "无法保存 $name，请检查剩余空间。" }
    } finally { tmp.delete() }
}

internal fun Bitmap.png(out: OutputStream) {
    check(compress(Bitmap.CompressFormat.PNG, 100, out)) { "无法保存图片" }
}

internal fun ContentResolver.copyInput(uri: Uri, into: File): String {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "请从系统文件选择器选择本地图片" }
    val name = runCatching {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: "截图"
    require(!name.lowercase(Locale.ROOT).matches(Regex(".*[.](heic|heif)"))) { "HEIC 请先转为 JPEG。" }
    val input = openInputStream(uri) ?: error("无法打开图片")
    input.use { source ->
        into.outputStream().use { dest ->
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                total += n
                require(total <= MAX_BYTES) { "单张图片不能超过 64 MB。" }
                dest.write(buffer, 0, n)
            }
        }
    }
    return name
}

private fun oriented(input: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        else -> return input
    }
    return Bitmap.createBitmap(input, 0, 0, input.width, input.height, matrix, false)
        .also { if (it !== input) input.recycle() }
}

// Match the desktop RGBA order without allocating a second full-resolution pixel array.
internal fun fingerprint(bitmap: Bitmap): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val row = IntArray(bitmap.width)
    val bytes = ByteArray(bitmap.width * 4)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
        var p = 0
        row.forEach { c ->
            bytes[p++] = (c ushr 16).toByte(); bytes[p++] = (c ushr 8).toByte()
            bytes[p++] = c.toByte(); bytes[p++] = (c ushr 24).toByte()
        }
        digest.update(bytes)
    }
    return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
}

internal data class Picture(val hash: String, val bitmap: Bitmap, val source: File, val extension: String) {
    fun save(image: File, thumb: File) {
        image.replaceWith { out ->
            if (extension == "jpg" || extension == "png") source.inputStream().use { it.copyTo(out) }
            else bitmap.png(out)
            require(out.channel.size() <= MAX_BYTES) { "转换后的图片超过 64 MB，请先裁剪。" }
        }
        saveThumbnail(thumb)
    }
    fun saveThumbnail(thumb: File) {
        val scale = min(1f, min(440f / bitmap.width, 300f / bitmap.height))
        val small = Bitmap.createScaledBitmap(bitmap, max(1, (bitmap.width * scale).roundToInt()),
            max(1, (bitmap.height * scale).roundToInt()), true)
        try { thumb.replaceWith { small.png(it) } } finally { if (small !== bitmap) small.recycle() }
    }
}

internal fun decodePicture(file: File): Picture {
    require(file.length() in 1..MAX_BYTES) { "图片为空或超过 64 MB。" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    when (bounds.outMimeType) {
        "image/jpeg", "image/png", "image/webp", "image/bmp", "image/x-ms-bmp", "image/gif" -> Unit
        "image/heif", "image/heic" -> error("HEIC 请先转为 JPEG。")
        else -> error("无法读取图片，请使用 JPG、PNG、WebP、GIF 或 BMP。")
    }
    checkSize(bounds.outWidth, bounds.outHeight)
    val orientation = runCatching { ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
    val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        ?: error("图片不完整或已损坏。")
    val bitmap = oriented(decoded, orientation)
    val ext = when {
        orientation in 2..8 -> null
        bounds.outMimeType == "image/jpeg" -> "jpg"
        bounds.outMimeType == "image/png" -> "png"
        else -> null
    }
    return Picture(fingerprint(bitmap), bitmap, file, ext ?: "normalized")
}

internal fun sampleImage(context: Context, file: File) {
    val image = Bitmap.createBitmap(1360, 800, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(R.font.chordweave)
        fontVariationSettings = "'wght' 600"
    }
    canvas.drawColor(Color.WHITE)
    paint.color = Color.parseColor("#eeebf5")
    paint.strokeWidth = 2f
    for (i in 92 until 800 step 68) canvas.drawLine(70f, i.toFloat(), 1290f, i.toFloat(), paint)
    fun label(text: String, x: Int, y: Int, size: Int, color: String = "#21182b") {
        paint.textSize = size.toFloat(); paint.style = Paint.Style.FILL; paint.color = Color.parseColor(color)
        canvas.drawText(text, x.toFloat(), y.toFloat(), paint)
    }
    label("几何练习     /     勾股定理", 78, 70, 27, "#6442d6")
    label("在直角三角形 ABC 中，∠C = 90°，AC = 6，BC = 8。", 78, 152, 40)
    label("求斜边 AB 的长度。", 78, 222, 40)
    val purple = "#38297a"
    paint.style = Paint.Style.STROKE; paint.strokeWidth = 6f; paint.color = Color.parseColor(purple)
    canvas.drawPath(Path().apply { moveTo(156f,304f); lineTo(156f,592f); lineTo(540f,592f); close() }, paint)
    canvas.drawRect(156f,560f,188f,592f,paint)
    label("A",116,292,40,purple); label("C",110,637,40,purple); label("B",550,620,40,purple)
    label("6",102,460,40,purple); label("8",335,645,40,purple); label("?",358,420,40,purple)
    val red = "#bd4039"
    label("解",700,360,38,red); label("AB² = 6² + 8²",700,432,46,red)
    label("= 36 + 64 = 100",790,500,46,red); label("AB = 10",700,588,49,red)
    paint.strokeWidth = 4f
    canvas.drawLine(696f,601f,912f,595f,paint)
    try { file.outputStream().use { image.png(it) } } finally { image.recycle() }
}

internal object InkRenderer {
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(216,55,54); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    fun segment(canvas: Canvas, pen: Paint, stroke: Stroke, a: Dot, b: Dot, w: Float, h: Float) {
        pen.xfermode = if (stroke.tool == Tool.ERASER) clear else null
        pen.strokeWidth = stroke.thickness(a, b) * w
        if (a.x == b.x && a.y == b.y) canvas.drawCircle(w * a.x, h * a.y, pen.strokeWidth / 2, pen)
        else canvas.drawLine(w * a.x, h * a.y, w * b.x, h * b.y, pen)
    }
    fun draw(canvas: Canvas, strokes: List<Stroke>, w: Float, h: Float) {
        val pen = paint()
        for (stroke in strokes) {
            if (stroke.tool == Tool.CLEAR) { canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR); continue }
            var a = stroke.points.firstOrNull() ?: continue
            for (b in stroke.points) { segment(canvas, pen, stroke, a, b, w, h); a = b }
        }
    }
    fun compose(base: File, target: File, strokes: List<Stroke>) {
        val image = BitmapFactory.decodeFile(base.path, BitmapFactory.Options().apply { inMutable = true })
            ?: error("原图丢失，无法保存过程。")
        try {
            val canvas = Canvas(image)
            val w = image.width.toFloat(); val h = image.height.toFloat()
            // A transparent strip keeps erasing isolated from the question, even for a 36 MP photo.
            val strip = Bitmap.createBitmap(image.width, min(512, image.height), Bitmap.Config.ARGB_8888)
            try {
                val ink = Canvas(strip)
                for (top in 0 until image.height step strip.height) {
                    strip.eraseColor(Color.TRANSPARENT)
                    ink.save(); ink.translate(0f, -top.toFloat()); draw(ink, strokes, w, h); ink.restore()
                    canvas.drawBitmap(strip, 0f, top.toFloat(), null)
                }
                target.replaceWith { image.png(it) }
            } finally { strip.recycle() }
        } finally { image.recycle() }
    }
}

internal object Bitmaps {
    private val thumbs = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    fun load(file: File, thumbnail: Boolean = false, maxSide: Int = 2304): Bitmap? {
        if (thumbnail) thumbs.get(file.path)?.let { return it }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        val longest = max(options.outWidth, options.outHeight)
        while (longest / options.inSampleSize > maxSide) options.inSampleSize *= 2
        val image = BitmapFactory.decodeFile(file.path, options) ?: return null
        if (thumbnail) thumbs.put(file.path, image)
        return image
    }
    fun invalidate(file: File) { thumbs.remove(file.path) }
}
