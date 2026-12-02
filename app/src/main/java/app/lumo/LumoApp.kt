package app.lumo

import android.app.Application

class LumoApp : Application() {
    companion object { lateinit var settings: Settings }

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
    }
}
