package com.example.alwaysondashboard.data

import java.time.Instant
import java.time.ZonedDateTime

internal enum class BedsideTone { AMBER, RED }

internal data class BedsidePreferences(
    val scheduleEnabled: Boolean = true,
    val bedtimeMinutes: Int = 22 * 60,
    val wakeMinutes: Int = 7 * 60,
    val screenBrightness: Float = 0.01f,
    val textIntensity: Float = 0.55f,
    val tone: BedsideTone = BedsideTone.AMBER,
    val showSecondaryClock: Boolean = true
)

internal data class BedsideOverride(val active: Boolean, val expiresAt: Instant?)

internal object BedsideSchedule {
    fun isBedtime(now: ZonedDateTime, preferences: BedsidePreferences): Boolean {
        if (!preferences.scheduleEnabled) return false
        val start = preferences.bedtimeMinutes
        val end = preferences.wakeMinutes
        if (start == end) return false
        val instant = now.toInstant()
        // Resolve local times to instants so a repeated DST hour cannot restart bedtime.
        return listOf(now.toLocalDate().minusDays(1), now.toLocalDate()).any { date ->
            val from = date.atTime(start / 60, start % 60).atZone(now.zone).toInstant()
            val endDate = if (start < end) date else date.plusDays(1)
            val until = endDate.atTime(end / 60, end % 60).atZone(now.zone).toInstant()
            !instant.isBefore(from) && instant.isBefore(until)
        }
    }

    fun nextBoundary(now: ZonedDateTime, preferences: BedsidePreferences): Instant? {
        if (!preferences.scheduleEnabled || preferences.bedtimeMinutes == preferences.wakeMinutes) return null
        return (0L..2L).flatMap { day ->
            listOf(preferences.bedtimeMinutes, preferences.wakeMinutes).map { minute ->
                now.toLocalDate().plusDays(day).atTime(minute / 60, minute % 60)
                    .atZone(now.zone).toInstant()
            }
        }.filter { it.isAfter(now.toInstant()) }.minOrNull()
    }

    fun isActive(now: ZonedDateTime, preferences: BedsidePreferences, override: BedsideOverride?): Boolean {
        val validOverride = override?.takeIf { it.expiresAt == null || now.toInstant().isBefore(it.expiresAt) }
        return validOverride?.active ?: isBedtime(now, preferences)
    }
}
