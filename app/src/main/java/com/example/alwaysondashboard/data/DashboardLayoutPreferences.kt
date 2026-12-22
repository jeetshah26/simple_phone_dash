package com.example.alwaysondashboard.data

import android.content.Context

internal enum class DashboardFocus(val label: String) {
    BALANCED("Balanced"),
    CLOCK("Clock"),
    WEATHER("Weather"),
    AGENDA("Agenda")
}

internal data class DashboardLayoutPreferences(
    val showSecondaryClock: Boolean = true,
    val showWeather: Boolean = true,
    val showRunningConditions: Boolean = true,
    val showAgenda: Boolean = true,
    val focus: DashboardFocus = DashboardFocus.BALANCED
) {
    fun save(context: Context) {
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("secondary_clock", showSecondaryClock)
            .putBoolean("weather", showWeather)
            .putBoolean("running_conditions", showRunningConditions)
            .putBoolean("agenda", showAgenda)
            .putString("focus", focus.name)
            .apply()
    }

    companion object {
        private const val FILE_NAME = "dashboard_layout"

        fun load(context: Context): DashboardLayoutPreferences {
            val storage = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            val savedFocus = storage.getString("focus", null)
            return DashboardLayoutPreferences(
                showSecondaryClock = storage.getBoolean("secondary_clock", true),
                showWeather = storage.getBoolean("weather", true),
                showRunningConditions = storage.getBoolean("running_conditions", true),
                showAgenda = storage.getBoolean("agenda", true),
                focus = DashboardFocus.entries.firstOrNull { it.name == savedFocus } ?: DashboardFocus.BALANCED
            )
        }
    }
}
