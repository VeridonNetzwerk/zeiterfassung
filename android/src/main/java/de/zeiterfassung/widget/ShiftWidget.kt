package de.zeiterfassung.widget

import de.zeiterfassung.shared.tr
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.zeiterfassung.App
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Shift
import java.time.ZoneId

/**
 * Homescreen-Widget (Stil C): Status, laufende Zeit, Knöpfe für Stempeln/Pause
 * und der Stand des Überstundenkontos. Ein Klick stempelt direkt lokal und
 * stößt den Sync an (WidgetActionReceiver → AppController).
 */
class ShiftWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val controller = (context.applicationContext as App).controller
        val dataset = controller.present(controller.store.datasetOnce())
        val now = System.currentTimeMillis()
        val running = dataset.shifts.firstOrNull { it.running }
        val balance = Calculator(ZoneId.systemDefault()).overtimeBalance(dataset, now)
        provideContent {
            WidgetContent(running, balance, now)
        }
    }

    /** Aktualisiert alle Instanzen des Widgets (z. B. nach dem Sync). */
    suspend fun updateAll(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        manager.getGlanceIds(ShiftWidget::class.java).forEach { id -> update(context, id) }
    }
}

private val Held = Color(0xFFCDEBD5)
private val Gruen = Color(0xFF1E6B3B)
private val TextFarbe = Color(0xFF1B2A20)

@Composable
private fun WidgetContent(running: Shift?, balanceMinutes: Long, now: Long) {
    val zone = ZoneId.systemDefault()
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Held)
            .cornerRadius(24.dp)
            .padding(14.dp),
    ) {
        if (running == null) {
            Text(tr("No shift running"), style = TextStyle(color = ColorProvider(TextFarbe), fontSize = 13.sp))
            Spacer(GlanceModifier.height(8.dp))
            StempelButton(tr("Clock in"), WidgetActionReceiver.ACTION_CLOCK_IN, GlanceModifier.defaultWeight())
        } else {
            Text(
                tr("Clocked in since {0}", Format.time(running.start, zone)),
                style = TextStyle(color = ColorProvider(TextFarbe), fontSize = 13.sp),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                Format.hm(running.workedMinutes(now)) + " h",
                style = TextStyle(color = ColorProvider(TextFarbe), fontSize = 30.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                StempelButton(if (running.onBreak) tr("Continue") else tr("Break"), WidgetActionReceiver.ACTION_TOGGLE_PAUSE, GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(8.dp))
                StempelButton(tr("Clock out"), WidgetActionReceiver.ACTION_CLOCK_OUT, GlanceModifier.defaultWeight())
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("Overtime"), style = TextStyle(color = ColorProvider(TextFarbe.copy(alpha = 0.7f)), fontSize = 12.sp))
            Spacer(GlanceModifier.defaultWeight())
            Text(
                Format.signedHm(balanceMinutes) + " h",
                style = TextStyle(color = ColorProvider(Gruen), fontSize = 16.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Composable
private fun StempelButton(text: String, action: String, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val intent = Intent(context, WidgetActionReceiver::class.java).setAction(action)
    Column(
        modifier = modifier
            .background(Gruen)
            .cornerRadius(20.dp)
            .clickable(actionSendBroadcast(intent))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}