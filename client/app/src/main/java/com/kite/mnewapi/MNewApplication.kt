package com.kite.mnewapi

import android.app.Application
import com.kite.mnewapi.session.AuthRepository
import com.kite.mnewapi.session.Portal

class MNewApplication : Application() {
    lateinit var auth: AuthRepository
        private set
    lateinit var portal: Portal
        private set

    override fun onCreate() {
        super.onCreate()
        auth = AuthRepository(this)
        portal = Portal(this)
    }
}
