package io.github.andrealfabet.stored

import android.app.Application

class StoredApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // sqlcipher-android needs its native library before any database call (ADR-4).
        System.loadLibrary("sqlcipher")
    }
}
