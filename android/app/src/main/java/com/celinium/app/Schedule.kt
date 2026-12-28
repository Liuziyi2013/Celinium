package com.celinium.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class Grade(val label: String, val icon: String) {
    AGAIN("忘了", "refresh"), GOOD("还行", "check"), EASY("熟了", "star")
}

data class Progress(
    val due: LocalDate,
    val interval: Int = 0,
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val last: LocalDate? = null,
    val lastGrade: Grade? = null
) {
    fun rate(grade: Grade, today: LocalDate): Progress {
        if (grade == Grade.AGAIN) return copy(
            due = today, interval = 0, ease = ((ease - 0.2) * 100).roundToInt().coerceAtLeast(130) / 100.0,
            reps = 0, lapses = lapses + 1, last = today, lastGrade = grade
        )
        val easy = grade == Grade.EASY
        val next = when {
            reps == 0 -> if (easy) 3 else 1
            easy -> (interval * ease * 1.3).roundToInt().coerceIn(4, 365)
            else -> (interval * ease).roundToInt().coerceIn(2, 180)
        }
        return copy(due = today.plusDays(next.toLong()), interval = next, reps = reps + 1,
            last = today, lastGrade = grade)
    }
}

data class Mask(val x: Float, val y: Float, val width: Float, val height: Float) {
    init {
        require(x in 0f..1f && y in 0f..1f && width > 0f && height > 0f &&
            x + width <= 1.00001f && y + height <= 1.00001f) { "遮挡范围无效" }
    }
    fun contains(tx: Float, ty: Float) = tx in x..(x + width) && ty in y..(y + height)

    companion object {
        fun between(a: Dot, b: Dot): Mask? {
            val w = abs(a.x - b.x)
            val h = abs(a.y - b.y)
            if (w <= .004f || h <= .004f) return null
            return Mask(min(a.x, b.x), min(a.y, b.y), w, h)
        }
    }
}

data class Dot(val x: Float, val y: Float, val pressure: Float = .5f)
enum class Tool { PEN, ERASER, CLEAR }
data class Stroke(val tool: Tool, val width: Float, val points: List<Dot>) {
    fun thickness(a: Dot, b: Dot) = width * if (tool == Tool.ERASER) 1f else .45f + 1.1f * (a.pressure + b.pressure) / 2
}

data class StudyCard(
    val key: String, val hash: String, val width: Int, val height: Int, val progress: Progress,
    val masks: List<Mask> = emptyList(), val ink: String? = null, val revision: Long = 0,
    val subject: String = ""
) {
    val ratio get() = width.toFloat() / height
    val label get() = key.replace(stamp, "").substringBeforeLast('.')
    companion object { private val stamp = Regex("^[0-9]{8}-[0-9]{6}-") }
}

typealias Cards = Map<String, StudyCard>

data class Round(
    val queue: List<String>, val day: LocalDate, val index: Int = 0,
    val repeats: Map<String, Int> = emptyMap(), val done: List<String> = emptyList()
) {
    val total get() = queue.size + done.size
    val current get() = queue.getOrNull(index)
    val finished get() = queue.isEmpty()
    val lastTry get() = (repeats[current] ?: 0) >= 2
    fun navigate(by: Int) = if (queue.size > 1) copy(index = Math.floorMod(index + by, queue.size)) else this
    fun next(grade: Grade): Round {
        val key = current ?: return this
        val remaining = queue.toMutableList().apply { removeAt(index) }
        val again = grade == Grade.AGAIN && !lastTry
        if (again) remaining.add(key)
        return copy(queue = remaining, index = if (index < remaining.size) index else 0,
            repeats = if (again) repeats + (key to ((repeats[key] ?: 0) + 1)) else repeats,
            done = if (again) done else done + key)
    }
    companion object {
        fun start(cards: Cards, limit: Int, day: LocalDate): Round? {
            val due = cards.values.asSequence().filter { it.progress.due <= day }
                .sortedWith(compareBy<StudyCard> { it.progress.due }.thenByDescending { it.progress.lapses }.thenBy { it.key })
                .take(limit.coerceIn(1, 200)).map { it.key }.toList()
            return if (due.isEmpty()) null else Round(due, day)
        }
    }
}

class Statistics(cards: Cards, today: LocalDate) {
    val total = cards.size
    val due = cards.values.count { it.progress.due <= today }
    val studied = cards.values.count { it.progress.last == today }
    val next = cards.values.map { it.progress.due }.filter { it > today }.minOrNull()
    val upcoming = (1L..7L).map { today.plusDays(it) }.map { day ->
        day to cards.values.count { it.progress.due == day }
    }
    val hardest = cards.values.filter { it.progress.lapses > 0 }.sortedByDescending { it.progress.lapses }.take(5)
}

private val dayFormat = DateTimeFormatter.ofPattern("M月d日EEEE", Locale.CHINA)
fun LocalDate.longDate(): String = format(dayFormat)
