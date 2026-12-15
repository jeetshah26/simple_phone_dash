package com.example.alwaysondashboard

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alwaysondashboard.ui.DashboardScreen
import com.example.alwaysondashboard.ui.theme.AlwaysOnDashboardTheme

class MainActivity : ComponentActivity() {
    private val dashboardViewModel: DashboardViewModel by viewModels {
        DashboardViewModel.Factory(applicationContext)
    }
    private val bedsideViewModel: BedsideViewModel by viewModels {
        BedsideViewModel.factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Stay black and dim until saved bedtime preferences have loaded.
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        applyBrightness(null)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        setContent {
            val bedside by bedsideViewModel.state.collectAsStateWithLifecycle()
            val display = bedside
            if (display == null) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))
            } else {
                SideEffect { applyBrightness(display) }
                AlwaysOnDashboardTheme {
                    DashboardScreen(dashboardViewModel, bedsideViewModel, display)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        applyBrightness(bedsideViewModel.state.value)
    }

    override fun onStop() {
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        super.onStop()
    }

    private fun applyBrightness(state: BedsideState?) {
        setBrightness(when {
            state == null -> 0.01f
            state.active -> state.preferences.screenBrightness
            else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        })
    }

    private fun setBrightness(brightness: Float) {
        if (window.attributes.screenBrightness != brightness) {
            window.attributes = window.attributes.apply { screenBrightness = brightness }
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
