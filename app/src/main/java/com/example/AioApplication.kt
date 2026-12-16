package com.example

import android.app.Application
import com.example.core.AioContainer

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        // App Check MUST be configured first in MainActivity.onCreate(savedInstanceState) with launch Intent,
        // before AioContainer or any Firebase AI / Auth / Firestore service initializes.
    }
}
