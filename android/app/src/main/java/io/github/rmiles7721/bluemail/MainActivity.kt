package io.github.rmiles7721.bluemail

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.rmiles7721.bluemail.ui.BlueMailApp
import io.github.rmiles7721.bluemail.ui.BlueMailTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { BlueMailTheme { BlueMailApp() } }
    }
}
