package de.zeiterfassung.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import de.zeiterfassung.App
import de.zeiterfassung.R
import de.zeiterfassung.shared.AppSettings
import de.zeiterfassung.shared.Format
import de.zeiterfassung.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/**
 * Laufende Schicht: dauerhafte Benachrichtigung „Schicht läuft · H:MM h" mit den
 * Aktionen Pause/Weiter und Ausstempeln. Aktualisiert jede Minute und erinnert,
 * wenn die Schicht länger läuft als eingestellt (nichts wird automatisch beendet).
 */
class ShiftService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null
    private var remindedShiftId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as App).controller
        // Sofort eine Mindest-Benachrichtigung zeigen, dann die Schleife übernehmen.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            ongoingNotification("Schicht läuft", false),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        when (intent?.action) {
            ACTION_CLOCK_OUT -> controller.clockOut()
            ACTION_TOGGLE_PAUSE -> controller.togglePause()
        }
        if (loop == null) loop = scope.launch { runLoop(controller) }
        return START_STICKY
    }

    private suspend fun runLoop(controller: de.zeiterfassung.AppController) {
        val store = controller.store
        while (scope.isActive) {
            val shift = store.runningShift()
            if (shift == null) {
                // Keine laufende Schicht mehr: Benachrichtigung entfernen, Dienst beenden.
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val now = System.currentTimeMillis()
            val onBreak = shift.onBreak
            val elapsedHours = shift.workedMillis(now) / 60_000L
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, ongoingNotification("Schicht läuft · " + Format.hm(elapsedHours) + " h", onBreak))
            checkReminder(store, shift.id, now)
            delay(60_000)
        }
    }

    /** Erinnerung, wenn die Schicht länger läuft als reminderHours (Standard 9 h). */
    private suspend fun checkReminder(store: de.zeiterfassung.data.LocalStore, shiftId: String, now: Long) {
        if (remindedShiftId == shiftId) return
        val settings = store.settingsFlow().first()
        val shift = store.runningShift() ?: return
        val elapsed = now - shift.start
        if (elapsed >= settings.reminderHours.toLong() * 3_600_000L) {
            remindedShiftId = shiftId
            val note = "Du bist seit ${settings.reminderHours} Stunden eingestempelt. " +
                "Ausstempeln nicht vergessen, wenn du fertig bist."
            val notification = NotificationCompat.Builder(this, App.CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Noch eingestempelt?")
                .setContentText(note)
                .setStyle(NotificationCompat.BigTextStyle().bigText(note))
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build()
            getSystemService(android.app.NotificationManager::class.java).notify(REMINDER_ID, notification)
        }
    }

    private fun ongoingNotification(title: String, onBreak: Boolean): Notification {
        val builder = NotificationCompat.Builder(this, App.CHANNEL_SHIFT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(if (onBreak) "Pause läuft" else "Tipp zum Öffnen der App")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(
                0,
                if (onBreak) "Weiter" else "Pause",
                serviceIntent(ACTION_TOGGLE_PAUSE),
            )
            .addAction(0, "Ausstempeln", serviceIntent(ACTION_CLOCK_OUT))
        return builder.build()
    }

    private fun serviceIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, ShiftService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

    override fun onDestroy() {
        scope.cancel()
        loop?.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CLOCK_OUT = "de.zeiterfassung.ACTION_CLOCK_OUT"
        const val ACTION_TOGGLE_PAUSE = "de.zeiterfassung.ACTION_TOGGLE_PAUSE"
        private const val NOTIFICATION_ID = 1
        private const val REMINDER_ID = 2
    }
}