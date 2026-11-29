package com.nearmeet

import com.nearmeet.models.Event
import com.nearmeet.models.LocationData
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FormattersTest {

    private fun eventAt(startMillis: Long) = Event(
        _id = "e1",
        title = "Test",
        description = "Test event",
        location = LocationData("Point", listOf(77.2, 28.6)),
        date_time = DateUtils.toIsoUtc(startMillis),
        created_by = null,
    )

    @Test
    fun isoRoundTrip() {
        val millis = 1_764_000_000_000L
        val parsed = DateUtils.parseIso(DateUtils.toIsoUtc(millis))
        assertNotNull(parsed)
        assertEquals(millis, parsed!!.time)
    }

    @Test
    fun parsesIsoWithoutMillis() {
        assertNotNull(DateUtils.parseIso("2026-11-26T19:00:00Z"))
    }

    @Test
    fun liveAndEndedWindows() {
        val now = System.currentTimeMillis()
        val hour = 60 * 60 * 1000L

        val upcoming = eventAt(now + hour)
        assertFalse(upcoming.isLive(now))
        assertFalse(upcoming.hasEnded(now))

        val live = eventAt(now - hour)
        assertTrue(live.isLive(now))
        assertFalse(live.hasEnded(now))

        val ended = eventAt(now - 4 * hour)
        assertFalse(ended.isLive(now))
        assertTrue(ended.hasEnded(now))
    }

    @Test
    fun eventWithUnparseableDateCountsAsEnded() {
        val e = eventAt(0).copy(date_time = "not a date")
        assertTrue(e.hasEnded())
    }

    @Test
    fun coordinatesAreLongitudeFirst() {
        val e = eventAt(0)
        assertEquals(28.6, e.latitude, 0.0)
        assertEquals(77.2, e.longitude, 0.0)
    }

    @Test
    fun weekendDetection() {
        // Wednesday 2026-12-02 12:00 local
        val wednesday = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 2, 12, 0) }.time
        fun day(d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, d, h, 0) }.time

        assertTrue(DateUtils.isThisWeekend(day(5), wednesday))      // Saturday
        assertTrue(DateUtils.isThisWeekend(day(6, 23), wednesday))  // Sunday late
        assertFalse(DateUtils.isThisWeekend(day(4), wednesday))     // Friday
        assertFalse(DateUtils.isThisWeekend(day(7), wednesday))     // next Monday

        // On Sunday, "this weekend" is the current one.
        assertTrue(DateUtils.isThisWeekend(day(6, 18), day(6, 9)))
        assertFalse(DateUtils.isThisWeekend(day(12), day(6, 9)))
    }

    @Test
    fun distanceIsRoughlyRight() {
        // 0.01° of latitude ≈ 1.11 km
        val m = DistanceUtils.meters(28.60, 77.20, 28.61, 77.20)
        assertEquals(1112.0, m, 5.0)
        assertEquals(14, DistanceUtils.walkingMinutes(m))
    }
}
