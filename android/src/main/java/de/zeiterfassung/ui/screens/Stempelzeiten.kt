package de.zeiterfassung.ui.screens

import de.zeiterfassung.shared.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import de.zeiterfassung.R
import de.zeiterfassung.ui.ZeitFeld
import de.zeiterfassung.ui.parseUhrzeit
import de.zeiterfassung.ui.uhrzeitText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.zeiterfassung.StampChange
import de.zeiterfassung.StampKind
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Dataset
import de.zeiterfassung.shared.Format
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.fehlbetragColor
import de.zeiterfassung.ui.isWide
import java.time.Instant
import java.time.ZoneId

/** Eine Stempelzeit: Art, Pausen-Nummer (nur Pausen mit Uhrzeit) und Zeitpunkt. */
private data class Grenze(val kind: StampKind, val breakIndex: Int, val millis: Long)

/** Ein Abschnitt „von – bis": Arbeit oder Pause. [bis] null heißt, er läuft noch. */
private data class Abschnitt(val shiftId: String, val pause: Boolean, val von: Grenze, val bis: Grenze?)

/** Zerlegt eine Schicht in Arbeits- und Pausenabschnitte, in zeitlicher Reihenfolge. */
private fun abschnitte(s: de.zeiterfassung.shared.Shift): List<Abschnitt> = buildList {
    var cursor: Grenze? = Grenze(StampKind.START, -1, s.start)
    val pausen = s.breaks.filter { it.start != null }.withIndex().sortedBy { it.value.start }
    for ((i, b) in pausen) {
        val c = cursor ?: break
        val pStart = Grenze(StampKind.BREAK_START, i, b.start!!)
        add(Abschnitt(s.id, false, c, pStart))
        if (b.end != null) {
            val pEnde = Grenze(StampKind.BREAK_END, i, b.end!!)
            add(Abschnitt(s.id, true, pStart, pEnde))
            cursor = pEnde
        } else {
            add(Abschnitt(s.id, true, pStart, null))
            cursor = null
        }
    }
    cursor?.let { c -> add(Abschnitt(s.id, false, c, s.end?.let { Grenze(StampKind.END, -1, it) })) }
}

/**
 * Die Abschnitte von heute, je Zeile „von – bis": Arbeit und Pausen im Wechsel,
 * jedes Stempeln beginnt eine neue Zeile. Antippen ändert die beiden Zeiten.
 */
@Composable
fun StempelzeitenKarte(dataset: Dataset, now: Long, vm: AppViewModel) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val heute = calc.dateOf(now)
    val schichten = dataset.shifts
        .filter { it.running || calc.dateOf(it.start) == heute || (it.end?.let { e -> calc.dateOf(e) == heute } == true) }
        .sortedBy { it.start }
    val zeilen = schichten.flatMap { abschnitte(it) }
    val ohneUhrzeit = schichten.sumOf { s -> s.breaks.sumOf { it.minutes ?: 0 } }
    val automatisch = schichten.isNotEmpty() && schichten.all { s -> s.breaks.none { it.minutes != null && !it.auto } }
    val abwesenheiten = dataset.absences.filter { it.date == heute.toString() }
    // Läuft eine Schicht ohne gestempelte Pause, kommt beim Ausstempeln die automatische dazu.
    val laufend = schichten.firstOrNull { it.running }
    val kommtAutomatisch = laufend != null && laufend.breaks.isEmpty() && dataset.settings.autoBreakMinutes > 0
    val gearbeitet = schichten.sumOf { it.workedMinutes(now) }

    var bearbeiten by remember { mutableStateOf<Abschnitt?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Today"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (zeilen.isNotEmpty()) {
                    Text(
                        tr("{0} h worked", Format.hm(gearbeitet)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            abwesenheiten.forEach { a ->
                Column(Modifier.padding(horizontal = 20.dp)) { AbwesenheitZeile(a) { vm.deleteAbsence(a.id) } }
            }
            if (zeilen.isEmpty() && abwesenheiten.isEmpty()) {
                Text(
                    tr("Nothing recorded yet. Every segment appears here with its start and end."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            zeilen.forEach { a -> AbschnittZeile(a, now, zone) { bearbeiten = a } }
            if (kommtAutomatisch) {
                Text(
                    if (dataset.settings.autoBreakAfterMinutes > 0)
                        tr("Without a clocked break, {0} min are deducted when you clock out (for shifts of {1} h or more).", dataset.settings.autoBreakMinutes, Format.hm(dataset.settings.autoBreakAfterMinutes.toLong()))
                    else tr("Without a clocked break, {0} min are deducted when you clock out.", dataset.settings.autoBreakMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            if (ohneUhrzeit > 0) {
                Text(
                    if (automatisch) tr("Plus {0} min break, deducted automatically", ohneUhrzeit)
                    else tr("Plus {0} min break without a time", ohneUhrzeit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
    }

    bearbeiten?.let { a -> ZeitDialog(a, zone, vm, onClose = { bearbeiten = null }) }
}

@Composable
private fun AbschnittZeile(a: Abschnitt, now: Long, zone: ZoneId, onClick: () -> Unit) {
    val farbe = if (a.pause) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val dauer = ((a.bis?.millis ?: now) - a.von.millis).coerceAtLeast(0) / 60_000L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(farbe, CircleShape))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                Format.time(a.von.millis, zone) + " – " + (a.bis?.let { Format.time(it.millis, zone) } ?: tr("running")),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (a.pause) tr("Break") else tr("Work"),
                style = MaterialTheme.typography.bodySmall,
                color = farbe,
            )
        }
        Text(
            Format.hm(dauer) + " h",
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (a.pause) 0.6f else 0.85f),
        )
    }
}

@Composable
private fun ZeitDialog(a: Abschnitt, zone: ZoneId, vm: AppViewModel, onClose: () -> Unit) {
    fun hm(m: Long) = Instant.ofEpochMilli(m).atZone(zone).let { it.hour to it.minute }
    val vonAlt = hm(a.von.millis)
    val bisAlt = a.bis?.let { hm(it.millis) }
    var von by remember { mutableStateOf(uhrzeitText(vonAlt.first, vonAlt.second)) }
    var bis by remember { mutableStateOf(bisAlt?.let { uhrzeitText(it.first, it.second) } ?: "") }
    var loeschen by remember { mutableStateOf(false) }
    val vonNeu = parseUhrzeit(von)
    val bisNeu = parseUhrzeit(bis)
    val gueltig = vonNeu != null && (a.bis == null || bisNeu != null)

    if (loeschen) {
        AlertDialog(
            onDismissRequest = { loeschen = false },
            title = { Text(if (a.pause) tr("Delete break?") else tr("Delete working time?")) },
            text = {
                Text(
                    if (a.pause) tr("The break is removed, the time then counts as work.")
                    else tr("The segment {0} – {1} will no longer count as working time. The change stays in the history.", Format.time(a.von.millis, zone), a.bis?.let { Format.time(it.millis, zone) } ?: "jetzt")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (a.pause) vm.deleteBreak(a.shiftId, a.von.breakIndex)
                        else vm.deleteWorkSegment(a.shiftId, a.von.kind, a.von.breakIndex, a.bis?.kind, a.bis?.breakIndex ?: -1)
                        onClose()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(onClick = { loeschen = false }) { Text(tr("Cancel")) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (a.pause) tr("Edit break") else tr("Edit working time")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZeitFeld(tr("from"), von, { von = it }, Modifier.weight(1f))
                    if (a.bis != null) ZeitFeld(tr("to"), bis, { bis = it }, Modifier.weight(1f))
                }
                if (a.bis == null) {
                    Text(
                        tr("Still running. The end is set the next time you clock."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
                Text(
                    tr("The change is logged and shown as “changed on …” with the shift."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
                TextButton(onClick = { loeschen = true }, contentPadding = PaddingValues(0.dp)) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = fehlbetragColor(), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (a.pause) tr("Delete this break") else tr("Delete this working time"), color = fehlbetragColor())
                }
            }
        },
        confirmButton = {
            Button(enabled = gueltig, onClick = {
                val changes = buildList {
                    if (vonNeu != null && vonNeu != vonAlt) add(StampChange(a.von.kind, a.von.breakIndex, vonNeu.first, vonNeu.second))
                    if (a.bis != null && bisNeu != null && bisNeu != bisAlt) add(StampChange(a.bis.kind, a.bis.breakIndex, bisNeu.first, bisNeu.second))
                }
                vm.changeStamps(a.shiftId, changes)
                onClose()
            }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } },
    )
}
