package io.github.rmiles7721.bluemail

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import io.github.rmiles7721.bluemail.sync.Notifications
import io.github.rmiles7721.bluemail.ui.BlueMailApp
import io.github.rmiles7721.bluemail.ui.BlueMailTheme

class MainActivity : ComponentActivity() {
    /** A BBS to open, e.g. from a new-mail notification. */
    private val openRequest = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest.value = intent?.getStringExtra(Notifications.EXTRA_PROFILE)
        setContent {
            BlueMailTheme {
                BlueMailApp(openProfile = openRequest.value, onOpened = { openRequest.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifications.EXTRA_PROFILE)?.let { openRequest.value = it }
    }
}
