package com.example

import android.app.Application
import com.example.core.AioContainer

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        container
    }
}
