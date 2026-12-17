package io.github.rmiles7721.bluemail

import android.app.Application
import io.github.rmiles7721.bluemail.sync.Notifications

class BlueMailApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
