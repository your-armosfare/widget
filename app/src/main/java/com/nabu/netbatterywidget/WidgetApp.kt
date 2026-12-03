package com.nabu.netbatterywidget

import android.app.Application

class WidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LiveUpdateController.initialize(this)
    }
}
