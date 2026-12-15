package com.example.alwaysondashboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime

class BedsideScheduleTest {
    private val preferences = BedsidePreferences()
    private fun at(time: String) = ZonedDateTime.parse(time + "[America/Detroit]")

    @Test fun overnightScheduleIncludesBedtimeAndExcludesWakeTime() {
        assertFalse(BedsideSchedule.isBedtime(at("2026-12-14T21:59:59-05:00"), preferences))
        assertTrue(BedsideSchedule.isBedtime(at("2026-12-14T22:00:00-05:00"), preferences))
        assertTrue(BedsideSchedule.isBedtime(at("2026-12-15T00:00:00-05:00"), preferences))
        assertTrue(BedsideSchedule.isBedtime(at("2026-12-15T06:59:59-05:00"), preferences))
        assertFalse(BedsideSchedule.isBedtime(at("2026-12-15T07:00:00-05:00"), preferences))
    }

    @Test fun customDaytimeScheduleWorksForShiftWorkers() {
        val daytime = preferences.copy(bedtimeMinutes = 9 * 60 + 15, wakeMinutes = 16 * 60 + 45)
        assertFalse(BedsideSchedule.isBedtime(at("2026-12-14T09:14:59-05:00"), daytime))
        assertTrue(BedsideSchedule.isBedtime(at("2026-12-14T09:15:00-05:00"), daytime))
        assertTrue(BedsideSchedule.isBedtime(at("2026-12-14T16:44:59-05:00"), daytime))
        assertFalse(BedsideSchedule.isBedtime(at("2026-12-14T16:45:00-05:00"), daytime))
    }

    @Test fun disabledScheduleHasNoAutomaticTransitions() {
        val disabled = preferences.copy(scheduleEnabled = false)
        val now = at("2026-12-14T23:00:00-05:00")
        assertFalse(BedsideSchedule.isBedtime(now, disabled))
        assertNull(BedsideSchedule.nextBoundary(now, disabled))
        assertTrue(BedsideSchedule.isActive(now, disabled, BedsideOverride(true, null)))
    }

    @Test fun identicalTimesDoNotCreateAnAllDayNightMode() {
        val invalid = preferences.copy(wakeMinutes = preferences.bedtimeMinutes)
        assertFalse(BedsideSchedule.isBedtime(at("2026-12-14T23:00:00-05:00"), invalid))
        assertNull(BedsideSchedule.nextBoundary(at("2026-12-14T23:00:00-05:00"), invalid))
    }

    @Test fun nextBoundaryAdvancesPastExactTransition() {
        assertEquals(Instant.parse("2026-12-15T03:00:00Z"),
            BedsideSchedule.nextBoundary(at("2026-12-14T21:00:00-05:00"), preferences))
        assertEquals(Instant.parse("2026-12-15T12:00:00Z"),
            BedsideSchedule.nextBoundary(at("2026-12-14T22:00:00-05:00"), preferences))
        assertEquals(Instant.parse("2026-12-16T03:00:00Z"),
            BedsideSchedule.nextBoundary(at("2026-12-15T07:00:00-05:00"), preferences))
    }

    @Test fun manualExitLastsUntilWakeAndDoesNotDisableTomorrow() {
        val now = at("2026-12-14T23:00:00-05:00")
        val override = BedsideOverride(false, BedsideSchedule.nextBoundary(now, preferences))
        assertFalse(BedsideSchedule.isActive(now, preferences, override))
        assertFalse(BedsideSchedule.isActive(at("2026-12-15T07:00:00-05:00"), preferences, override))
        assertTrue(BedsideSchedule.isActive(at("2026-12-15T22:00:00-05:00"), preferences, override))
    }

    @Test fun manualEntryExpiresAtTheNextScheduledBoundary() {
        val now = at("2026-12-14T20:00:00-05:00")
        val override = BedsideOverride(true, BedsideSchedule.nextBoundary(now, preferences))
        assertTrue(BedsideSchedule.isActive(now, preferences, override))
        assertTrue(BedsideSchedule.isActive(at("2026-12-14T22:00:00-05:00"), preferences, override))
        assertFalse(BedsideSchedule.isActive(at("2026-12-15T07:00:00-05:00"), preferences, override))
    }

    @Test fun scheduleUsesTheDevicesLocalZone() {
        val instant = Instant.parse("2026-12-15T04:00:00Z")
        assertTrue(BedsideSchedule.isBedtime(instant.atZone(java.time.ZoneId.of("America/Detroit")), preferences))
        assertFalse(BedsideSchedule.isBedtime(instant.atZone(java.time.ZoneId.of("Asia/Tokyo")), preferences))
    }

    @Test fun springGapUsesTheResolvedWakeTime() {
        val spring = preferences.copy(wakeMinutes = 2 * 60 + 30)
        val before = at("2026-03-08T01:30:00-05:00")
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), BedsideSchedule.nextBoundary(before, spring))
        assertTrue(BedsideSchedule.isBedtime(at("2026-03-08T03:15:00-04:00"), spring))
        assertFalse(BedsideSchedule.isBedtime(at("2026-03-08T03:30:00-04:00"), spring))
    }

    @Test fun autumnRepeatedHourDoesNotReenterAfterWakeTime() {
        val autumn = preferences.copy(wakeMinutes = 90)
        assertTrue(BedsideSchedule.isBedtime(at("2026-11-01T01:15:00-04:00"), autumn))
        assertFalse(BedsideSchedule.isBedtime(at("2026-11-01T01:30:00-04:00"), autumn))
        assertFalse(BedsideSchedule.isBedtime(at("2026-11-01T01:15:00-05:00"), autumn))
    }

    @Test fun overnightScheduleCrossesYearBoundary() {
        assertEquals(Instant.parse("2027-01-01T12:00:00Z"),
            BedsideSchedule.nextBoundary(at("2026-12-31T23:00:00-05:00"), preferences))
    }
}
