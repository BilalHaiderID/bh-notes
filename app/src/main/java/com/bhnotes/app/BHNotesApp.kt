package com.bhnotes.app

import android.app.Application
import com.bhnotes.app.di.AppContainer

class BHNotesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
