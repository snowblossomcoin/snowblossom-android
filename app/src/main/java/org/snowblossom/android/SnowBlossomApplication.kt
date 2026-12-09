package org.snowblossom.android

import android.app.Application

class SnowBlossomApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SnowBlossomRuntime.init(this)
    }
}
