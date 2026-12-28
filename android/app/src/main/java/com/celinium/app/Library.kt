package com.celinium.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class Appearance(val label: String, val icon: String) {
    SYSTEM("跟随系统", "auto"), LIGHT("浅色", "sun"), DARK("深色", "moon")
}

internal data class Preferences(
    val limit: Int = 20, val theme: Appearance = Appearance.SYSTEM, val motion: Boolean = true,
    val inbox: String? = null, val moveAfterImport: Boolean = false
)

internal data class Batch(val added: Int = 0, val duplicates: Int = 0, val errors: List<String> = emptyList()) {
    operator fun plus(other: Batch) = Batch(added + other.added, duplicates + other.duplicates, errors + other.errors)
    val empty get() = added == 0 && duplicates == 0 && errors.isEmpty()
    fun summary() = buildList {
        if (added > 0) add("收入 $added 张题图")
        if (duplicates > 0) add(if (duplicates == 1) "这张已经在库里了" else "有 $duplicates 张已经在库里了")
        if (errors.isNotEmpty()) add(errors.first() + if (errors.size > 1) "（另有 ${errors.size - 1} 个问题）" else "")
    }.joinToString(" · ").ifBlank { "没有新的题图" }
}

internal fun Throwable.description(): String = when (this) {
    is SecurityException -> "没有读取权限，请重新选择文件或文件夹。"
    is OutOfMemoryError -> "内存不足，请裁剪图片后重试。"
    is java.io.FileNotFoundException -> "找不到文件，请重新选择。"
    is java.io.IOException -> "无法读写本机文件，请检查权限和剩余空间。"
    else -> message?.take(150) ?: "操作失败，请重试。"
}

internal fun List<Mask>.toArray() = JSONArray().also { a -> for (m in this) {
    a.put(JSONArray(listOf(m.x,m.y,m.width,m.height)))
} }
internal fun JSONArray.readMasks(): List<Mask> {
    require(length() <= 64) { "最多遮挡 64 个区域" }
    return List(length()) { i ->
        val row = getJSONArray(i)
        fun value(j: Int) = row.getDouble(j).toFloat()
        Mask(value(0), value(1), value(2), value(3))
    }
}
private fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)
private fun JSONArray.strings() = List(length()) { getString(it) }
private fun json(value: Any?) = value ?: JSONObject.NULL
internal fun safeFile(name: String) = name.isNotBlank() && name != "." && name != ".." &&
    name.none { it == '/' || it == '\\' || it == ':' || it.code < 32 }

internal data class Snapshot(val cards: Cards = emptyMap(), val round: Round? = null) {
    fun encode(): String {
        val records = JSONObject()
        for ((key, card) in cards) {
            val p = card.progress
            records.put(key, JSONObject().apply {
                put("due", p.due.toString()); put("interval", p.interval); put("ease", p.ease)
                put("reps", p.reps); put("lapses", p.lapses); put("last", json(p.last?.toString()))
                put("lastGrade", json(p.lastGrade?.name?.lowercase(Locale.ROOT)))
                put("ink", json(card.ink)); put("masks", card.masks.toArray()); put("subject", card.subject)
                put("hash", card.hash); put("width", card.width); put("height", card.height); put("revision", card.revision)
            })
        }
        return JSONObject().apply {
            put("cards", records)
            round?.let { r ->
                put("round", JSONObject().apply {
                    put("day", r.day.toString()); put("queue", JSONArray(r.queue)); put("index", r.index)
                    put("done", JSONArray(r.done)); put("repeats", JSONObject(r.repeats))
                })
            }
        }.toString()
    }
    companion object {
        private val hashPattern = Regex("[a-fA-F0-9]{64}")
        fun parse(text: String): Snapshot {
            val root = JSONObject(text)
            val all = root.getJSONObject("cards")
            val cards = all.keys().asSequence().associateWith { key ->
                require(safeFile(key))
                val record = all.getJSONObject(key)
                with(record) {
                    val p = Progress(LocalDate.parse(getString("due")), getInt("interval"), getDouble("ease"),
                        getInt("reps"), getInt("lapses"), optional("last")?.let { LocalDate.parse(it) },
                        optional("lastGrade")?.let { Grade.valueOf(it.uppercase(Locale.ROOT)) })
                    require(p.interval in 0..365 && p.ease in 1.3..2.5 && p.lapses >= 0 && p.reps >= 0)
                    val ink = optional("ink")
                    require(ink == null || safeFile(ink))
                    val hash = getString("hash")
                    require(hashPattern.matches(hash))
                    val w = getInt("width"); val h = getInt("height"); checkSize(w,h)
                    StudyCard(key, hash, w, h, p, optJSONArray("masks")?.readMasks().orEmpty(), ink, optLong("revision"), optString("subject"))
                }
            }
            val round = root.optJSONObject("round")?.let {
                val repeats = it.getJSONObject("repeats")
                val queue = it.getJSONArray("queue").strings()
                val done = it.getJSONArray("done").strings()
                val index = it.getInt("index")
                require((queue + done).all(cards::containsKey) && (queue + done).distinct().size == queue.size + done.size)
                require(queue.size + done.size in 1..200 && (index in queue.indices || queue.isEmpty() && index == 0))
                Round(queue, LocalDate.parse(it.getString("day")), index,
                    repeats.keys().asSequence().associateWith { k -> repeats.getInt(k).also { n -> require(n in 1..2) } }, done)
            }
            return Snapshot(cards, round)
        }
    }
}

/** Only the model's serialized IO operations mutate this store. Published card maps are immutable. */
internal class Library(private val context: Context, val root: File = File(context.filesDir, "Celinium")) : Closeable {
    internal val state = File(root, "state.json")
    internal val backup = File(root, "state.json.bak")
    private val config = File(root, "config.json")
    private var handle: RandomAccessFile? = null
    private var lock: FileLock? = null
    var snapshot = Snapshot()
        private set
    var settings = Preferences()
        private set
    private val alerts = mutableListOf<String>()
    fun alerts() = alerts.joinToString(" ").also { alerts.clear() }
    internal fun warn(text: String) { alerts.add(text) }
    fun image(key: String) = File(root, "图库/$key")
    fun thumb(key: String) = File(root, "缩略图/$key.png")
    fun process(card: StudyCard) = File(root, "过程图/${card.ink ?: (card.key + ".png")}")
    val drafts = Drafts(root)
    val inbox = Inbox(context, this)

    fun open(today: LocalDate = LocalDate.now()) {
        if (lock?.isValid == true) return
        try {
            for (name in listOf("图库", "缩略图", "过程图", "收件箱")) {
                val dir = File(root, name)
                check(dir.isDirectory || dir.mkdirs()) { "无法打开本地资料夹。" }
            }
            handle = RandomAccessFile(File(root, ".celinium.lock"), "rw")
            lock = runCatching { handle!!.channel.tryLock() }.getOrNull() ?: error("题库正在使用，请稍后再试。")
            settings = readConfig()
            snapshot = when {
                !state.exists() && !backup.exists() -> Snapshot().also { save(it) }
                else -> runCatching { Snapshot.parse(state.readText()) }.getOrElse {
                    val restored = runCatching { Snapshot.parse(backup.readText()) }.getOrNull()
                        ?: error("进度和备份都无法读取，现有文件已保留。")
                    if (state.isFile) state.copyTo(File(root, "state.damaged-${System.currentTimeMillis()}.json"))
                    state.replaceWith { out -> out.write(restored.encode().toByteArray()) }
                    alerts.add("已从本地备份恢复进度。")
                    restored
                }
            }
            if (snapshot.round == null || (snapshot.round?.finished == true && snapshot.round?.day != today)) {
                snapshot = snapshot.copy(round = Round.start(snapshot.cards, settings.limit, today))
            }
            val missing = snapshot.cards.keys.count { !image(it).isFile }
            if (missing > 0) alerts.add("有 $missing 张原图丢失，重新导入对应图片可恢复。")
        } catch (t: Throwable) { close(); throw t }
    }

    private fun readConfig(): Preferences {
        if (!config.exists()) return Preferences()
        return runCatching {
            val data = JSONObject(config.readText())
            Preferences(data.optInt("limit",20).coerceIn(1,200), Appearance.valueOf(data.optString("theme", "SYSTEM")),
                data.optBoolean("motion", true), data.optional("inbox"), data.optBoolean("moveAfterImport"))
        }.getOrElse { alerts.add("设置文件异常，已使用默认设置。"); Preferences() }
    }
    fun configure(value: Preferences) {
        check(lock?.isValid == true)
        require(value.limit in 1..200)
        val data = JSONObject().put("limit",value.limit).put("theme",value.theme.name).put("motion",value.motion)
            .put("inbox",json(value.inbox)).put("moveAfterImport",value.moveAfterImport)
        config.replaceWith { it.write(data.toString().toByteArray()) }
        settings = value
    }
    internal fun save(value: Snapshot) {
        check(lock?.isValid == true)
        val bytes = value.encode().toByteArray()
        state.replaceWith { it.write(bytes) }
        snapshot = value
        runCatching { backup.replaceWith { it.write(bytes) } }.onFailure { alerts.add("进度已保存，备份更新失败。") }
    }
    fun changeRound(round: Round?) = save(snapshot.copy(round = round))
    fun merge(cards: Cards, restored: Round?, today: LocalDate) {
        require(cards.keys.none { it in snapshot.cards })
        val combined = snapshot.cards + cards
        val resume = restored?.takeIf { snapshot.cards.isEmpty() && (!it.finished || it.day == today) }
        val round = snapshot.round ?: resume ?: Round.start(combined,settings.limit,today)
        save(Snapshot(combined,round))
    }
    fun update(card: StudyCard, round: Round? = snapshot.round) {
        require(snapshot.cards[card.key]?.hash == card.hash) { "题目已不存在，请重新安排本轮。" }
        require(card.masks.size <= 64)
        save(Snapshot(snapshot.cards + (card.key to card), round))
    }
    fun saveProcess(card: StudyCard, strokes: List<Stroke>) {
        val target = process(card)
        // Leave the previous process recoverable until the new metadata is durable.
        val previous = if (target.isFile) File.createTempFile("prior-", ".tmp", root) else null
        try {
            if (previous != null) target.copyTo(previous, overwrite = true)
            InkRenderer.compose(image(card.key), target, strokes)
            try { update(card.copy(ink = target.name, revision = card.revision + 1)) }
            catch (t: Throwable) {
                if (previous == null) target.delete() else check(previous.renameTo(target)) { "无法恢复旧过程，请检查存储空间。" }
                throw t
            }
        } finally { previous?.delete() }
    }
    fun remove(card: StudyCard, day: LocalDate) {
        val remaining = snapshot.cards - card.key
        save(Snapshot(remaining, Round.start(remaining, settings.limit, day)))
        Bitmaps.invalidate(thumb(card.key))
        for (f in listOf(image(card.key), thumb(card.key), process(card))) {
            if (f.exists() && !f.delete()) alerts.add("记录已移除，部分图片未能清理。")
        }
        drafts.clearFor(card.key)
    }
    fun importUri(uri: Uri?, today: LocalDate = LocalDate.now()): Batch {
        val file = File.createTempFile("import-", ".tmp", context.cacheDir)
        return try {
            val name = if (uri == null) { sampleImage(context, file); "直角三角形.png" }
                else context.contentResolver.copyInput(uri, file)
            importFile(file, name, today)
        } catch (e: Exception) { Batch(errors = listOf(e.description())) }
        catch (e: OutOfMemoryError) { Batch(errors = listOf(e.description())) }
        finally { file.delete() }
    }
    fun importFile(file: File, name: String, today: LocalDate): Batch {
        val picture = decodePicture(file)
        val bitmap = picture.bitmap
        try {
            snapshot.cards.values.firstOrNull { it.hash == picture.hash && it.width == bitmap.width && it.height == bitmap.height }?.let { existing ->
                val original = image(existing.key)
                val thumbnail = thumb(existing.key)
                val missing = !original.isFile
                if (!thumbnail.isFile || missing) {
                    if (missing) picture.save(original, thumbnail) else picture.saveThumbnail(thumbnail)
                    Bitmaps.invalidate(thumbnail)
                }
                return if (missing) Batch(added = 1) else Batch(duplicates = 1)
            }
            val stem = name.substringBeforeLast('.').filter { it.code >= 32 && it !in "\\/:*?\"<>|" }
                .trim(' ','.').take(55).dropLastWhile { it.isHighSurrogate() }.ifBlank { "题图" }
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT))
            val ext = if (picture.extension == "jpg") "jpg" else "png"
            var key = "$stamp-$stem.$ext"
            var n = 1
            while (key in snapshot.cards || image(key).exists()) key = "$stamp-$stem-${++n}.$ext"
            val card = StudyCard(key, picture.hash, bitmap.width, bitmap.height, Progress(today))
            try {
                picture.save(image(key), thumb(key))
                save(snapshot.copy(cards = snapshot.cards + (key to card)))
            } catch (t: Throwable) { image(key).delete(); thumb(key).delete(); throw t }
            return Batch(added = 1)
        } finally { bitmap.recycle() }
    }
    override fun close() {
        runCatching { lock?.release() }; lock = null
        runCatching { handle?.close() }; handle = null
    }
}
