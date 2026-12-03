package com.nabu.netbatterywidget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class WidgetUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        LiveUpdateController.initialize(applicationContext)
        StatusWidgetProvider.updateAllWidgets(applicationContext)
        LiveUpdateController.scheduleNextMinuteIfInteractive(applicationContext)
        return Result.success()
    }
}
