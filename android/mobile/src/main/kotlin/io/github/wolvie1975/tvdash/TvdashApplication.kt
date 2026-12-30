package io.github.wolvie1975.tvdash

import android.app.Application
import android.content.Context

class TvdashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("tvdash_mobile")
        initVerifier(applicationContext)
    }

    private external fun initVerifier(context: Context)
}
