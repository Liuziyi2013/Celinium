package com.celinium.app

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val day = LocalDate.of(2026, 12, 27)
    private fun entry(key: String, offset: Long = 0, lapses: Int = 0, last: LocalDate? = null) =
        key to StudyCard(key, key, 600, 400, Progress(day.plusDays(offset), lapses = lapses, last = last))

    @Test fun forgettingResetsProgress() {
        val before = Progress(day, 12, 2.5, 3)
        assertEquals(Progress(day, 0, 2.3, 0, 1, day, Grade.AGAIN), before.rate(Grade.AGAIN, day))
        assertEquals(3, before.reps)
        var current = before
        repeat(12) { current = current.rate(Grade.AGAIN, day) }
        assertEquals(1.3, current.ease, .0)
        assertEquals(12, current.lapses)
    }
    @Test fun intervalsRoundTiesUp() {
        val start = Progress(day)
        val good = start.rate(Grade.GOOD, day)
        val easy = start.rate(Grade.EASY, day)
        assertEquals(1, good.interval)
        assertEquals(3, easy.interval)
        assertEquals(3, good.rate(Grade.GOOD, day).interval)
        assertEquals(8, easy.rate(Grade.GOOD, day).interval)
        assertEquals(13, easy.copy(interval = 4).rate(Grade.EASY, day).interval)
        assertEquals(2, good.copy(ease = 1.3).rate(Grade.GOOD, day).interval)
        assertEquals(4, good.copy(ease = 1.3).rate(Grade.EASY, day).interval)
        assertEquals(180, good.copy(interval = 150).rate(Grade.GOOD, day).interval)
        assertEquals(365, good.copy(interval = 150).rate(Grade.EASY, day).interval)
    }
    @Test fun localCalendar() {
        fun next(d: String) = Progress(day).rate(Grade.GOOD, LocalDate.parse(d)).due.toString()
        assertEquals("2027-01-01", next("2026-12-31"))
        assertEquals("2028-02-29", next("2028-02-28"))
        assertEquals("2027-03-01", next("2027-02-28"))
        assertEquals("2026-03-09", next("2026-03-08"))
    }
    @Test fun orderLimitAndWrap() {
        val cards = mapOf(entry("z", 0, 1), entry("a", 0, 3), entry("b", -2), entry("c", -1, 4), entry("future", 1))
        val r = Round.start(cards, 3, day)!!
        assertEquals(listOf("b", "c", "a"), r.queue)
        assertEquals("a", r.navigate(-1).current)
        assertEquals("b", r.navigate(-1).next(Grade.GOOD).current)
        assertEquals(3, r.total)
        assertNull(Round.start(cards, 20, day.minusDays(3)))
    }
    @Test fun twoRetriesAndImmutableUndoSnapshot() {
        val before = Round.start(mapOf(entry("a"), entry("b")), 20, day)!!
        val after = before.next(Grade.AGAIN)
        assertEquals(listOf("a", "b"), before.queue)
        assertEquals(listOf("b", "a"), after.queue)
        val retry = after.next(Grade.GOOD).next(Grade.AGAIN)
        assertTrue(retry.lastTry)
        val end = retry.next(Grade.AGAIN)
        assertTrue(end.finished)
        assertEquals(listOf("b", "a"), end.done)
        assertEquals(end, end.next(Grade.EASY))
        assertEquals(2, end.total)
    }
    @Test fun statsCountDistinctCards() {
        val stats = Statistics(mapOf(entry("a", 0, 2, day), entry("b", 1, 5), entry("c", 1, 1), entry("d", 1, 0, day), entry("e", 8)), day)
        assertEquals(1, stats.due)
        assertEquals(2, stats.studied)
        assertEquals(5, stats.total)
        assertEquals(listOf(3, 0, 0, 0, 0, 0, 0), stats.upcoming.map { it.second })
        assertEquals("2027-01-03", stats.upcoming.last().first.toString())
        assertEquals(listOf("b", "a", "c"), stats.hardest.map { it.key })
    }
    @Test fun rectanglesAndPenPressure() {
        val box = Mask.between(Dot(.9f,.8f), Dot(.2f,.4f))!!
        assertTrue(box.contains(.55f,.66f))
        assertFalse(box.contains(.11f,.2f))
        assertNull(Mask.between(Dot(.5f,.7f), Dot(.501f,.7f)))
        val stroke = Stroke(Tool.PEN, .02f, emptyList())
        val light = Dot(0f, 0f, .1f)
        val heavy = Dot(0f, 0f, 1f)
        assertTrue(stroke.thickness(heavy, heavy) > 2 * stroke.thickness(light, light))
        assertEquals(.02f, stroke.thickness(Dot(0f,0f), Dot(1f,1f)), .0001f)
        assertEquals(.02f, stroke.copy(tool = Tool.ERASER).thickness(heavy, heavy), .0001f)
    }
}
