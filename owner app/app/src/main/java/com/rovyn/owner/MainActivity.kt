package com.rovyn.owner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.rovyn.owner.ui.OwnerRoot
import com.rovyn.owner.ui.rememberOwnerAppState
import com.rovyn.owner.ui.theme.RovynOwnerTheme
import com.rovyn.owner.ui.theme.rovynPalette

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state = rememberOwnerAppState()
            RovynOwnerTheme(darkTheme = state.darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = rovynPalette.canvas) {
                    OwnerRoot(state = state)
                }
            }
        }
    }
}
