package com.kite.mnewapi

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.kite.mnewapi.session.AuthRepository
import com.kite.mnewapi.session.Portal

class MNewApplication : Application() {
    lateinit var auth: AuthRepository
        private set
    lateinit var portal: Portal
        private set

    override fun onCreate() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate()
        auth = AuthRepository(this)
        portal = Portal(this)
    }
}
