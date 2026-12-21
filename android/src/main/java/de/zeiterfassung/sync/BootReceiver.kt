package de.zeiterfassung.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Nach dem Neustart: periodischen Sync neu starten und ggf. Dienst wieder aufbauen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        SyncWorker.schedulePeriodic(context)
        de.zeiterfassung.service.MissedShiftWorker.schedule(context)
        val app = context.applicationContext as de.zeiterfassung.App
        app.controller.resumeIfShiftRunning()
    }
}