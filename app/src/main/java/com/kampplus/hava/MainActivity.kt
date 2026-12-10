package com.kampplus.hava

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kampplus.hava.presentation.navigation.HavaApp
import com.kampplus.hava.presentation.theme.HavaAppTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15+ (targetSdk 35) edge-to-edge zorunlu; insets Scaffold tarafından yönetilir.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            HavaAppTheme {
                HavaApp()
            }
        }
    }
}
