package io.github.aeroloc.xposed

import android.app.Application
import io.github.aeroloc.xposed.data.AeroLocRepository

class AeroLocApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AeroLocRepository.init(this)
    }
}
