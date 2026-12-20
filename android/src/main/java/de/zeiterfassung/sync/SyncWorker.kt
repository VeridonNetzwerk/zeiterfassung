package de.zeiterfassung.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.zeiterfassung.App
import de.zeiterfassung.widget.ShiftWidget
import java.util.concurrent.TimeUnit

/**
 * Synchronisiert mit dem Server: periodisch alle 15 Minuten (nur bei Netz) und
 * einmalig sofort nach jeder Änderung. Aktualisiert danach das Widget.
 */
class SyncWorker(
    ctx: Context,
    params: WorkerParameters,
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val result = app.controller.syncManager.syncOnce()
        // Widget nach jedem Lauf aktualisieren (auch bei Fehlern: Kontostand darf stehen).
        runCatching { ShiftWidget().updateAll(app) }
        return when (result) {
            is SyncResult.Ok -> Result.success()
            is SyncResult.NotLoggedIn -> Result.success() // kein Server angemeldet: nichts zu tun
            is SyncResult.ServerError -> Result.retry()
            is SyncResult.NetworkError -> Result.retry()
        }
    }

    companion object {
        private const val PERIODIC = "sync-periodisch"
        private const val IMMEDIATE = "sync-sofort"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** Nach jeder lokalen Änderung: sofortigerSync-Versuch. */
        fun syncNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}