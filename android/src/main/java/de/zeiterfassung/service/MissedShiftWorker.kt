package de.zeiterfassung.service

import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.tr
import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.zeiterfassung.App
import de.zeiterfassung.R
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.ui.MainActivity
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Prüft alle 15 Minuten, ob laut Arbeitsplan gerade gearbeitet werden sollte, aber
 * weder eine Schicht noch Krank/Urlaub erfasst ist. Dann fragt eine Benachrichtigung
 * nach: Standardzeit eintragen, Krank, Urlaub – oder wegwischen („heute nicht").
 * Pro Tag höchstens einmal.
 */
class MissedShiftWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val store = app.controller.store
        val ds = app.controller.present(store.datasetOnce())
        if (!ds.settings.missedShiftReminder) return Result.success()
        val zone = ZoneId.systemDefault()
        val calc = Calculator(zone)
        val now = System.currentTimeMillis()
        val today = calc.dateOf(now).toString()
        val wd = calc.missedShift(ds, now)
        if (wd == null) {
            NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID)
            return Result.success()
        }
        if (store.missedDismissed() == today || store.missedNotified() == today) return Result.success()
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return Result.success()

        val text = tr("According to your schedule you work {0}–{1} today, but nothing has been recorded yet.", Format.clock(wd.start), Format.clock(wd.end))
        val notification = NotificationCompat.Builder(app, App.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(tr("Forgot to clock in?"))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(
                PendingIntent.getActivity(app, 10, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .setDeleteIntent(action(app, MissedShiftReceiver.ACTION_DISMISS))
            .addAction(0, tr("Usual hours"), action(app, MissedShiftReceiver.ACTION_STANDARD))
            .addAction(0, tr("Sick"), action(app, MissedShiftReceiver.ACTION_SICK))
            .addAction(0, tr("Vacation"), action(app, MissedShiftReceiver.ACTION_VACATION))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification)
        store.setMissedNotified(today)
        return Result.success()
    }

    private fun action(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, MissedShiftReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val NOTIFICATION_ID = 3
        private const val PERIODIC = "vergessene-schicht"
        private const val NOW = "vergessene-schicht-sofort"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MissedShiftWorker>(15, TimeUnit.MINUTES).build(),
            )
        }

        fun checkNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<MissedShiftWorker>().build(),
            )
        }
    }
}
