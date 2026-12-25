package com.flipx.hinge

import android.app.Application

/** Reconnects to the daemon whenever the process starts for any reason, e.g. a home press
 *  after the app was swiped away. */
class FlipxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ShizukuBridge.init(this)
    }
}
