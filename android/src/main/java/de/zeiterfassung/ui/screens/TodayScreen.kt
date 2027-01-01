package de.zeiterfassung.ui.screens

import de.zeiterfassung.shared.tr
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.zeiterfassung.R
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.UiState
import de.zeiterfassung.ui.ZweiSpalten
import de.zeiterfassung.ui.fehlbetragColor
import de.zeiterfassung.ui.kontoText
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Heute: oben die Stempelkarte (bereit / Schicht läuft / Pause), darunter
 * der Monat mit Fortschritt (zurückblätterbar), die Woche und groß das Überstundenkonto.
 * Quer steht die Stempelkarte links, die Zahlen rechts.
 */
@Composable
fun TodayScreen(vm: AppViewModel, state: UiState, modifier: Modifier = Modifier) {
    val now by vm.ticker.collectAsStateWithLifecycle()
    val dataset = state.dataset
    val calc = remember { Calculator(ZoneId.systemDefault()) }
    val running = dataset.shifts.firstOrNull { it.running }

    ZweiSpalten(modifier, links = {
        SyncHinweis(state)
        val vergessen = calc.missedShift(dataset, now)
        if (vergessen != null && running == null && state.missedDismissed != calc.dateOf(now).toString()) {
            VergessenKarte(vergessen, dataset.settings.schedule.isNotEmpty(), calc.dateOf(now).toString(), vm)
        }
        StempelKarte(running, now, vm)
        StempelzeitenKarte(dataset, now, vm)
    }, rechts = {
        MonatsKarte(dataset, calc, now)
        ZahlKachel(
            label = tr("This week"),
            wert = Format.hm(calc.weekMinutes(dataset, now)),
            modifier = Modifier.fillMaxWidth(),
        )
        val konto = calc.overtimePreview(dataset, now)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    tr("Overtime account"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stundenText(Format.signedHm(konto)),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (konto < 0) fehlbetragColor() else MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    tr("including the current month"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.65f),
                )
            }
        }
    })
}

/** Fortschritt eines Monats: Stunden, Balken bis zur Grenze und Überstunden; ältere Monate per Pfeil. */
@Composable
private fun MonatsKarte(dataset: Dataset, calc: Calculator, now: Long) {
    var zurueck by rememberSaveable { mutableIntStateOf(0) }
    val ym = YearMonth.from(calc.dateOf(now)).minusMonths(zurueck.toLong())
    val grau = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Format.monthName(ym), style = MaterialTheme.typography.labelLarge, color = grau, modifier = Modifier.weight(1f))
                IconButton(onClick = { zurueck++ }) {
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = tr("Previous month"), modifier = Modifier.rotate(180f))
                }
                IconButton(onClick = { zurueck-- }, enabled = zurueck > 0) {
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = tr("Next month"))
                }
            }
            MonatsFortschritt(dataset, calc, ym, now, Modifier.padding(end = 12.dp))
        }
    }
}

/** Stunden des Monats, Balken bis zur Grenze und was noch fehlt oder darüber ist. */
@Composable
internal fun MonatsFortschritt(dataset: Dataset, calc: Calculator, ym: YearMonth, now: Long, modifier: Modifier = Modifier) {
    val m = calc.month(dataset, ym, now)
    val cap = m.capMinutes?.takeIf { it > 0 }
    val grau = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(stundenText(Format.hm(m.totalMinutes)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            if (cap != null) Text(
                tr("of {0} h", Format.hm(cap)),
                style = MaterialTheme.typography.bodyLarge, color = grau,
                modifier = Modifier.padding(start = 8.dp, bottom = 5.dp),
            )
        }
        if (cap != null) {
            Spacer(Modifier.height(10.dp))
            StundenBalken(m)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    m.toAccountMinutes > 0 -> tr("Target reached · {0} h overtime", Format.signedHm(m.toAccountMinutes))
                    m.totalMinutes >= cap -> tr("Target reached")
                    m.toAccountMinutes < 0 -> tr("Minus hours: {0} h", Format.hm(-m.toAccountMinutes))
                    m.closed -> tr("{0} h short", Format.hm(cap - m.totalMinutes))
                    else -> tr("{0} h to go", Format.hm(cap - m.totalMinutes))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    m.toAccountMinutes > 0 -> kontoText()
                    m.closed && m.totalMinutes < cap -> fehlbetragColor()
                    else -> grau
                },
            )
        }
    }
}

/** „12:30 h" mit kleinerem, leichterem „h". */
private fun stundenText(zahl: String) = buildAnnotatedString {
    append(zahl)
    withStyle(SpanStyle(fontSize = 0.55.em, fontWeight = FontWeight.Normal)) { append(" h") }
}


@Composable
private fun StempelKarte(running: Shift?, now: Long, vm: AppViewModel) {
    val zone = ZoneId.systemDefault()
    val pause = running?.onBreak == true
    val container = when {
        pause -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val aufContainer = if (pause) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = aufContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp)) {
            if (running == null) {
                Text(
                    Format.longDay(Instant.ofEpochMilli(now).atZone(zone).toLocalDate()),
                    style = MaterialTheme.typography.labelLarge,
                    color = aufContainer.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(6.dp))
                Text(tr("Ready for the shift?"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = vm::clockIn,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = CircleShape,
                ) {
                    Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Clock in"), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                var verwerfen by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StatusPille(if (pause) tr("Break running") else tr("Shift running"), pause)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { verwerfen = true }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = tr("Discard running shift"), tint = aufContainer.copy(alpha = 0.75f))
                    }
                }
                if (verwerfen) {
                    AlertDialog(
                        onDismissRequest = { verwerfen = false },
                        title = { Text(tr("Discard shift?")) },
                        text = { Text(tr("The running shift since {0} is deleted and doesn’t count. The entry stays in the change history.", Format.time(running.start, java.time.ZoneId.systemDefault()))) },
                        confirmButton = {
                            Button(
                                onClick = { verwerfen = false; vm.discardRunning() },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                            ) { Text(tr("Discard")) }
                        },
                        dismissButton = { TextButton(onClick = { verwerfen = false }) { Text(tr("Cancel")) } },
                    )
                }
                Spacer(Modifier.height(6.dp))
                val millis = running.workedMillis(now)
                val stunden = millis / 3_600_000L
                val minuten = (millis / 60_000L) % 60
                val sekunden = (millis / 1000L) % 60
                Text(
                    buildAnnotatedString {
                        append("%d:%02d".format(stunden, minuten))
                        withStyle(SpanStyle(fontSize = 28.sp, fontWeight = FontWeight.Normal, color = aufContainer.copy(alpha = 0.55f))) {
                            append(":%02d".format(sekunden))
                        }
                    },
                    fontSize = 64.sp,
                    lineHeight = 68.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                )
                val pauseMin = running.breakMillis(now) / 60_000L
                val laufendePause = running.breaks.firstOrNull { it.running }?.start
                Text(
                    tr("since {0}", Format.time(running.start, zone)) +
                        when {
                            laufendePause != null -> "  ·  " + tr("Break since {0}", Format.time(laufendePause, zone))
                            pauseMin > 0 -> "  ·  " + tr("Break {0}", Format.breaks(running, zone))
                            else -> ""
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = aufContainer.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = vm::togglePause,
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(
                            painterResource(if (pause) R.drawable.ic_play else R.drawable.ic_pause),
                            contentDescription = null, modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (pause) tr("Continue") else tr("Break"), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = vm::clockOut,
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Clock out"), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPille(text: String, pause: Boolean) {
    val punkt = if (pause) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(punkt, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Kachel mit Beschriftung und großer Zahl, gleicher Innenabstand überall. */
@Composable
private fun ZahlKachel(
    label: String,
    wert: String,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
            Spacer(Modifier.height(4.dp))
            Text(stundenText(wert), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            extra()
        }
    }
}

/** Kleine, unauffällige Sync-Hinweis-Zeile. */
@Composable
fun SyncHinweis(state: UiState, modifier: Modifier = Modifier) {
    val text = when {
        state.outboxCount > 0 -> {
            tr("Not on the server yet: {0}", state.outboxCount)
        }
        state.lastSyncError != null -> state.lastSyncError!!
        state.lastSyncAt != null -> tr("Everything synced")
        else -> tr("Not yet synced")
    }
    Text(
        text,
        modifier = modifier.padding(top = 2.dp),
        style = MaterialTheme.typography.bodySmall,
        color = if (state.lastSyncError != null && state.outboxCount == 0)
            fehlbetragColor()
        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
    )
}
/**
 * Laut Plan sollte gerade gearbeitet werden, aber nichts ist erfasst:
 * Standardzeit eintragen, Krank, Urlaub oder für heute wegklicken.
 */
@Composable
private fun VergessenKarte(plan: de.zeiterfassung.shared.WorkDay, hatPlan: Boolean, heuteIso: String, vm: AppViewModel) {
    var dialog by remember { mutableStateOf<de.zeiterfassung.shared.AbsenceKind?>(null) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                tr("Forgot to clock in?"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                tr("According to your schedule you work {0}–{1} today, but nothing has been recorded yet.", Format.clock(plan.start), Format.clock(plan.end)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Button(onClick = vm::fillStandardToday, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                Text(tr("Record usual hours {0}–{1}", Format.clock(plan.start), Format.clock(plan.end)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { dialog = de.zeiterfassung.shared.AbsenceKind.SICK },
                    modifier = Modifier.weight(1f), shape = CircleShape,
                ) { Text(tr("Sick")) }
                FilledTonalButton(
                    onClick = { dialog = de.zeiterfassung.shared.AbsenceKind.VACATION },
                    modifier = Modifier.weight(1f), shape = CircleShape,
                ) { Text(tr("Vacation")) }
            }
            TextButton(onClick = vm::dismissMissedToday, modifier = Modifier.align(Alignment.End)) {
                Text(tr("I did not work today"), color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
    dialog?.let { art ->
        AbwesenheitDialog(
            startIso = heuteIso,
            startArt = art,
            hatPlan = hatPlan,
            onDismiss = { dialog = null },
            onSave = { von, bis, a, stunden, notiz ->
                vm.addAbsences(von, bis, a, stunden, notiz)
                dialog = null
            },
        )
    }
}
