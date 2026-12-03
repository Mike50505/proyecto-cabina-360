package com.cabina360.operator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cabina360.operator.ui.AppRoot
import com.cabina360.operator.ui.AppViewModelFactory
import com.cabina360.operator.ui.AuthViewModel
import com.cabina360.operator.ui.theme.CabinaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as Cabina360Application).container
        setContent {
            CabinaTheme {
                val auth: AuthViewModel = viewModel(factory = AppViewModelFactory(container))
                val state by auth.state.collectAsStateWithLifecycle()
                val kioskMode by container.preferences.kioskMode.collectAsState(initial = false)
                DisposableEffect(kioskMode) {
                    val controller = WindowInsetsControllerCompat(window, window.decorView)
                    if (kioskMode) {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                    onDispose { }
                }
                AppRoot(container, auth, state)
            }
        }
    }
}
