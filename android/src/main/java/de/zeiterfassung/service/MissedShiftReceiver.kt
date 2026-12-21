package de.zeiterfassung.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import de.zeiterfassung.App
import de.zeiterfassung.shared.AbsenceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Knöpfe der Benachrichtigung „Einstempeln vergessen?". */
class MissedShiftReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val controller = (context.applicationContext as App).controller
        val pending = goAsync()
        controller.scope.launch {
            try {
                val today = LocalDate.now().toString()
                val result: String? = when (intent.action) {
                    ACTION_STANDARD -> controller.fillStandardToday() ?: "Standardzeit eingetragen."
                    ACTION_SICK -> controller.addAbsences(today, today, AbsenceKind.SICK, null, "") ?: "Krank eingetragen. Gute Besserung!"
                    ACTION_VACATION -> controller.addAbsences(today, today, AbsenceKind.VACATION, null, "") ?: "Urlaub eingetragen."
                    ACTION_DISMISS -> { controller.dismissMissedToday(); null }
                    else -> null
                }
                controller.cancelMissedNotification()
                if (result != null) withContext(Dispatchers.Main) {
                    Toast.makeText(context.applicationContext, result, Toast.LENGTH_LONG).show()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_STANDARD = "de.zeiterfassung.MISSED_STANDARD"
        const val ACTION_SICK = "de.zeiterfassung.MISSED_SICK"
        const val ACTION_VACATION = "de.zeiterfassung.MISSED_VACATION"
        const val ACTION_DISMISS = "de.zeiterfassung.MISSED_DISMISS"
    }
}
