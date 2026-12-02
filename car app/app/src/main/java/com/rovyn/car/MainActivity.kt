package com.rovyn.car

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.rovyn.car.ui.CarRoot
import com.rovyn.car.ui.rememberCarAppState
import com.rovyn.car.ui.theme.CarAppTheme
import com.rovyn.car.ui.theme.carPalette

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state = rememberCarAppState()
            CarAppTheme(darkTheme = state.darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = carPalette.canvas) {
                    CarRoot(state = state)
                }
            }
        }
    }
}
