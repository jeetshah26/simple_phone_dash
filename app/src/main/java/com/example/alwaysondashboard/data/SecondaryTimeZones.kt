package com.example.alwaysondashboard.data

import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

internal data class SecondaryTimeZone(
    val zoneId: String,
    val clockLabel: String,
    val settingsLabel: String
)

internal object SecondaryTimeZones {
    val choices = listOf(
        SecondaryTimeZone("Asia/Kolkata", "India", "India Standard Time"),
        SecondaryTimeZone("America/Detroit", "Eastern Time", "US Eastern Time · Detroit"),
        SecondaryTimeZone("America/New_York", "Eastern Time", "US Eastern Time · New York"),
        SecondaryTimeZone("America/Los_Angeles", "Pacific Time", "US Pacific Time"),
        SecondaryTimeZone("Europe/London", "UK Time", "United Kingdom"),
        SecondaryTimeZone("Europe/Paris", "Central Europe", "Central European Time"),
        SecondaryTimeZone("Asia/Tokyo", "Japan", "Japan Standard Time")
    )

    fun clockLabel(zoneId: String, locale: Locale = Locale.getDefault()): String =
        choices.firstOrNull { it.zoneId == zoneId }?.clockLabel
            ?: ZoneId.of(zoneId).getDisplayName(TextStyle.FULL, locale)

    fun settingsLabel(zoneId: String): String =
        choices.firstOrNull { it.zoneId == zoneId }?.settingsLabel ?: clockLabel(zoneId)
}
