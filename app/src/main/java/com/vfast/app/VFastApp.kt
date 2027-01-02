package com.vfast.app

import android.app.Application

class VFastApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppState.init(this)
    }
}
