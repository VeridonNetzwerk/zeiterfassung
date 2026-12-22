package de.zeiterfassung

import de.zeiterfassung.shared.tr
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import de.zeiterfassung.sync.SyncWorker
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class App : Application() {

    lateinit var controller: AppController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = AppController(this)
        // Language and formats first: channels, service and widget already use them.
        kotlinx.coroutines.runBlocking { controller.present(controller.store.datasetOnce()) }
        createNotificationChannels()
        controller.scope.launch {
            controller.store.datasetFlow().map { controller.present(it); controller.formats() }
                .distinctUntilChanged().drop(1).collect {
                    createNotificationChannels()
                    de.zeiterfassung.widget.ShiftWidget().updateAll(this@App)
                    controller.resumeIfShiftRunning()
                }
        }
        // Periodischen Sync sicherstellen; laufende Schicht ggf. wieder aufbauen.
        SyncWorker.schedulePeriodic(this)
        de.zeiterfassung.service.MissedShiftWorker.schedule(this)
        de.zeiterfassung.service.MissedShiftWorker.checkNow(this)
        controller.resumeIfShiftRunning()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        val schicht = NotificationChannel(
            CHANNEL_SHIFT,
            tr("Running shift"),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = tr("Shows while a shift is running, with Break and Clock out button.")
            setShowBadge(false)
        }
        val erinnerung = NotificationChannel(
            CHANNEL_REMINDER,
            tr("Reminders"),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = tr("Reminds you when a shift runs longer than set or when you forgot to clock in.")
        }
        manager.createNotificationChannel(schicht)
        manager.createNotificationChannel(erinnerung)
    }

    companion object {
        const val CHANNEL_SHIFT = "schicht"
        const val CHANNEL_REMINDER = "erinnerung"
    }
}