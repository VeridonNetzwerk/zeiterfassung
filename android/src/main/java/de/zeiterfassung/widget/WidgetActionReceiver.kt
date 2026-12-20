package de.zeiterfassung.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.zeiterfassung.App

/**
 * Klick auf den Widget-Button: direkt stempeln (LocalStore) und Sync anstoßen.
 * Der Controller aktualisiert danach Dienst und Widget selbst.
 */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val controller = (context.applicationContext as App).controller
        when (intent.action) {
            ACTION_CLOCK_IN -> controller.clockIn()
            ACTION_CLOCK_OUT -> controller.clockOut()
            ACTION_TOGGLE_PAUSE -> controller.togglePause()
        }
    }

    companion object {
        const val ACTION_CLOCK_IN = "de.zeiterfassung.WIDGET_CLOCK_IN"
        const val ACTION_CLOCK_OUT = "de.zeiterfassung.WIDGET_CLOCK_OUT"
        const val ACTION_TOGGLE_PAUSE = "de.zeiterfassung.WIDGET_TOGGLE_PAUSE"
    }
}