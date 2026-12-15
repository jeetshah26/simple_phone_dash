package com.example.alwaysondashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alwaysondashboard.data.BedsideOverride
import com.example.alwaysondashboard.data.BedsidePreferences
import com.example.alwaysondashboard.data.BedsideSchedule
import com.example.alwaysondashboard.data.BedsideTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZonedDateTime

internal data class BedsideState(
    val preferences: BedsidePreferences,
    val active: Boolean
)

private data class BedsideSnapshot(
    val preferences: BedsidePreferences,
    val override: BedsideOverride?
)

internal class BedsideViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<BedsideState?>(null)
    val state = _state.asStateFlow()
    private var snapshot = BedsideSnapshot(BedsidePreferences(), null)
    private val writes = Channel<BedsideSnapshot>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            val store = withContext(Dispatchers.IO) {
                appContext.getSharedPreferences("bedside", Context.MODE_PRIVATE)
            }
            snapshot = withContext(Dispatchers.IO) {
                // Include both clocks for existing installs as well as new installs.
                if (!store.getBoolean("secondary_clock_default_v2", false)) {
                    store.edit().putBoolean("secondary", true)
                        .putBoolean("secondary_clock_default_v2", true).commit()
                }
                var bedtime = store.getInt("bedtime", 22 * 60).coerceIn(0, 1439)
                var wake = store.getInt("wake", 7 * 60).coerceIn(0, 1439)
                if (bedtime == wake) { bedtime = 22 * 60; wake = 7 * 60 }
                val preferences = BedsidePreferences(
                    scheduleEnabled = store.getBoolean("scheduled", true),
                    bedtimeMinutes = bedtime,
                    wakeMinutes = wake,
                    screenBrightness = store.getFloat("brightness", 0.01f).coerceIn(0.01f, 0.15f),
                    textIntensity = store.getFloat("intensity", 0.55f).coerceIn(0.2f, 1f),
                    tone = runCatching { BedsideTone.valueOf(store.getString("tone", "AMBER")!!) }.getOrDefault(BedsideTone.AMBER),
                    showSecondaryClock = store.getBoolean("secondary", true)
                )
                val override = if (store.contains("override_active")) BedsideOverride(
                    store.getBoolean("override_active", false),
                    store.getLong("override_until", -1L).takeIf { it >= 0 }?.let(Instant::ofEpochMilli)
                ) else null
                BedsideSnapshot(preferences, override)
            }
            publish()
            launch {
                for (value in writes) {
                    withContext(Dispatchers.IO) {
                        val p = value.preferences
                        val editor = store.edit()
                            .putBoolean("scheduled", p.scheduleEnabled)
                            .putInt("bedtime", p.bedtimeMinutes)
                            .putInt("wake", p.wakeMinutes)
                            .putFloat("brightness", p.screenBrightness)
                            .putFloat("intensity", p.textIntensity)
                            .putString("tone", p.tone.name)
                            .putBoolean("secondary", p.showSecondaryClock)
                        val override = value.override
                        if (override == null) {
                            editor.remove("override_active").remove("override_until")
                        } else {
                            editor.putBoolean("override_active", override.active)
                                .putLong("override_until", override.expiresAt?.toEpochMilli() ?: -1L)
                        }
                        editor.commit()
                    }
                }
            }
            while (isActive) {
                delay(1_000L)
                publish()
            }
        }
    }

    fun updatePreferences(preferences: BedsidePreferences) {
        if (preferences.bedtimeMinutes == preferences.wakeMinutes) return
        val old = snapshot.preferences
        val scheduleChanged = old.scheduleEnabled != preferences.scheduleEnabled ||
            old.bedtimeMinutes != preferences.bedtimeMinutes || old.wakeMinutes != preferences.wakeMinutes
        val override = snapshot.override?.let {
            if (scheduleChanged) it.copy(expiresAt = BedsideSchedule.nextBoundary(ZonedDateTime.now(), preferences)) else it
        }
        snapshot = BedsideSnapshot(preferences, override)
        publish()
        writes.trySend(snapshot)
    }

    fun enter() = overrideMode(true)
    fun exit() = overrideMode(false)

    private fun overrideMode(active: Boolean) {
        snapshot = snapshot.copy(override = BedsideOverride(
            active, BedsideSchedule.nextBoundary(ZonedDateTime.now(), snapshot.preferences)
        ))
        publish()
        writes.trySend(snapshot)
    }

    private fun publish() {
        val now = ZonedDateTime.now()
        val expiry = snapshot.override?.expiresAt
        if (expiry != null && !now.toInstant().isBefore(expiry)) {
            snapshot = snapshot.copy(override = null)
            writes.trySend(snapshot)
        }
        _state.value = BedsideState(snapshot.preferences,
            BedsideSchedule.isActive(now, snapshot.preferences, snapshot.override))
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BedsideViewModel(context) as T
        }
    }
}
