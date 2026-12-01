package com.dsh.e1pen

import android.app.Application
import com.dsh.e1pen.device.E1Repository

class E1App : Application() {
    lateinit var repo: E1Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repo = E1Repository(this)
    }
}
