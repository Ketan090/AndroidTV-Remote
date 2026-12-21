package com.smarttvremote.app

import android.app.Application
import com.smarttvremote.app.di.AppContainer

class RemoteApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
