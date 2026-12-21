package de.zeiterfassung

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import de.zeiterfassung.sync.SyncWorker

class App : Application() {

    lateinit var controller: AppController
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        controller = AppController(this)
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
            "Laufende Schicht",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Zeigt an, solange eine Schicht läuft, mit Pause- und Ausstempel-Knopf."
            setShowBadge(false)
        }
        val erinnerung = NotificationChannel(
            CHANNEL_REMINDER,
            "Erinnerungen",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Erinnert, wenn eine Schicht länger läuft als eingestellt oder das Einstempeln vergessen wurde."
        }
        manager.createNotificationChannel(schicht)
        manager.createNotificationChannel(erinnerung)
    }

    companion object {
        const val CHANNEL_SHIFT = "schicht"
        const val CHANNEL_REMINDER = "erinnerung"
    }
}