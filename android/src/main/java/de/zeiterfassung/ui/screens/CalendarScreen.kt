package de.zeiterfassung.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.zeiterfassung.data.PausenEingabe
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.Origin
import de.zeiterfassung.shared.Shift
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.UiState
import de.zeiterfassung.ui.ZweiSpalten
import de.zeiterfassung.ui.isWide
import androidx.compose.ui.text.style.TextAlign
import de.zeiterfassung.ui.fehlbetragColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Kalender: Monatsraster, Tage mit Schicht markiert. Tag antippen zeigt die
 * Schichten des Tages; hier lässt sich auch eine Schicht nachtragen, ändern
 * und löschen. Überlappungen werden als Konflikt angezeigt.
 */
@Composable
fun CalendarScreen(vm: AppViewModel, state: UiState, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(LocalDate.now(zone)) }
    val breit = isWide()
    var dialogShift by remember { mutableStateOf<Shift?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var abwesenheitDialog by remember { mutableStateOf(false) }

    val daysWithShift = remember(state.dataset, month) {
        state.dataset.shifts
            .map { calc.dateOf(it.start) }
            .filter { YearMonth.from(it) == month }
            .toSet()
    }
    val overlaps = remember(state.dataset) { calc.overlaps(state.dataset.shifts, System.currentTimeMillis()) }

    ZweiSpalten(modifier, links = {
        // Monatsnavigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹", fontSize = 30.sp) }
            Text(
                Format.monthName(month),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("›", fontSize = 30.sp) }
        }

        if (overlaps.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(
                    "${overlaps.size} Schichten überschneiden sich – bitte von Hand aufräumen.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        // Wochentage
        val weekdayNames = (1..7).map {
            LocalDate.of(2024, 1, 8).plusDays((it - 1).toLong())
                .dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY)
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayNames.forEach { name ->
                Text(
                    name,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
        // Monatsraster (6 Zeilen à 7 Tage)
        val firstOfMonth = month.atDay(1)
        val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (week in 0 until 6) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (day in 0 until 7) {
                        val date = gridStart.plusDays((week * 7 + day).toLong())
                        val inMonth = YearMonth.from(date) == month
                        val marked = date in daysWithShift
                        val abwesend = !marked && state.dataset.absences.any { it.date == date.toString() }
                        val gewaehlt = date == selectedDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(if (breit) 1.6f else 1f)
                                .padding(2.dp)
                                .then(
                                    if (gewaehlt) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                                    else Modifier,
                                )
                                .background(
                                    when {
                                        marked -> MaterialTheme.colorScheme.primary
                                        abwesend && inMonth -> MaterialTheme.colorScheme.tertiaryContainer
                                        else -> Color.Transparent
                                    },
                                    shape = MaterialTheme.shapes.small,
                                )
                                .clickable { selectedDay = if (inMonth) date else selectedDay },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    marked && inMonth -> MaterialTheme.colorScheme.onPrimary
                                    abwesend && inMonth -> MaterialTheme.colorScheme.onTertiaryContainer
                                    inMonth -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                },
                            )
                        }
                    }
                }
            }
        }

    }, rechts = {
        // Schichten des gewählten Tages
        selectedDay?.let { day ->
            val shiftsOfDay = state.dataset.shifts
                .filter { calc.dateOf(it.start) == day }
                .sortedBy { it.start }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        Format.date(day.atStartOfDay(zone).toInstant().toEpochMilli(), zone),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    val abwesenheiten = state.dataset.absences.filter { it.date == day.toString() }
                    if (shiftsOfDay.isEmpty() && abwesenheiten.isEmpty()) {
                        Text("Keine Schichten an diesem Tag.", style = MaterialTheme.typography.bodyMedium)
                    }
                    abwesenheiten.forEach { a -> AbwesenheitZeile(a) { vm.deleteAbsence(a.id) } }
                    shiftsOfDay.forEach { shift ->
                        ShiftRow(
                            shift = shift,
                            onEdit = { dialogShift = shift; showDialog = true },
                            onDelete = { vm.deleteShift(shift.id) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { dialogShift = null; showDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text("Schicht nachtragen")
                    }
                    FilledTonalButton(
                        onClick = { abwesenheitDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text("Krank oder Urlaub eintragen")
                    }
                }
            }
        }
    })

    if (abwesenheitDialog) {
        AbwesenheitDialog(
            startIso = (selectedDay ?: LocalDate.now(zone)).toString(),
            hatPlan = state.dataset.settings.schedule.isNotEmpty(),
            onDismiss = { abwesenheitDialog = false },
            onSave = { von, bis, art, stunden, notiz ->
                vm.addAbsences(von, bis, art, stunden, notiz)
                abwesenheitDialog = false
            },
        )
    }

    if (showDialog) {
        ShiftDialog(
            existing = dialogShift,
            defaultDate = selectedDay ?: LocalDate.now(zone),
            onDismiss = { showDialog = false },
            onSave = { dateIso, start, end, pausen, ohneUhrzeit, endNextDay, note ->
                vm.saveShift(dialogShift, dateIso, start, end, pausen, ohneUhrzeit, endNextDay, note)
                showDialog = false
            },
        )
    }
}

@Composable
private fun ShiftRow(shift: Shift, onEdit: () -> Unit, onDelete: () -> Unit) {
    val zone = ZoneId.systemDefault()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val range = Format.time(shift.start, zone) + " – " +
                (shift.end?.let { Format.time(it, zone) } ?: "läuft")
            Text(range + "  ·  " + Format.hm(shift.workedMinutes(System.currentTimeMillis())) + " h")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (shift.origin == Origin.LIVE) "live" else "nachgetragen",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                val editedAt = shift.editedAt
                if (editedAt != null) {
                    Text(
                        " · geändert am " + Format.dateTime(editedAt, zone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            }
            val pausen = Format.breaks(shift, zone)
            Text(
                if (pausen.isEmpty()) "ohne Pause" else "Pause $pausen",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            if (shift.note.isNotBlank()) {
                Text(shift.note, style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = onEdit) { Text("Ändern") }
        TextButton(onClick = onDelete) { Text("Löschen", color = fehlbetragColor()) }
    }
}

/**
 * Dialog „Schicht nachtragen": Datum, Beginn, Ende, beliebig viele Pausen mit
 * Uhrzeit (von–bis, damit sie sich nachweisen lassen) und eine Notiz.
 */
@Composable
private fun ShiftDialog(
    existing: Shift?,
    defaultDate: LocalDate,
    onDismiss: () -> Unit,
    onSave: (
        dateIso: String, startHHMM: String, endHHMM: String,
        pausen: List<PausenEingabe>, pauseOhneUhrzeitMinuten: Int,
        endNextDay: Boolean, note: String,
    ) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    var date by remember { mutableStateOf((existing?.let { calcDate(it.start, zone) } ?: defaultDate).toString()) }
    var start by remember { mutableStateOf(existing?.let { Format.time(it.start, zone) } ?: "08:00") }
    var end by remember { mutableStateOf(existing?.end?.let { Format.time(it, zone) } ?: if (existing == null) "16:00" else "") }
    // Ende nach Mitternacht: beim Ändern automatisch erkannt, sonst ankreuzbar.
    var endNextDay by remember {
        mutableStateOf(
            existing?.let { s ->
                val e = s.end
                e != null && calcDate(e, zone).isAfter(calcDate(s.start, zone))
            } ?: false
        )
    }
    val pausen = remember {
        mutableStateListOf<PausenEingabe>().apply {
            existing?.breaks?.filter { it.start != null }?.forEach { b ->
                add(PausenEingabe(Format.time(b.start!!, zone), b.end?.let { Format.time(it, zone) } ?: ""))
            }
        }
    }
    // Ältere Einträge haben manchmal nur eine Pausenlänge ohne Uhrzeit.
    val ohneUhrzeitAlt = existing?.breaks?.sumOf { it.minutes ?: 0 } ?: 0
    var ohneUhrzeit by remember { mutableStateOf(if (ohneUhrzeitAlt > 0) ohneUhrzeitAlt.toString() else "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Schicht nachtragen" else "Schicht ändern") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = date, onValueChange = { date = it },
                    label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    de.zeiterfassung.ui.ZeitFeld("Beginn", start, { start = it }, Modifier.weight(1f), "08:00")
                    de.zeiterfassung.ui.ZeitFeld("Ende", end, { end = it }, Modifier.weight(1f), "16:00")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = endNextDay, onCheckedChange = { endNextDay = it })
                    Text("Ende erst am nächsten Tag", style = MaterialTheme.typography.bodyMedium)
                }

                Text("Pausen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (pausen.isEmpty()) {
                    Text(
                        "Keine Pause. Trag sie mit Uhrzeit ein, dann ist sie im Monatsbericht nachweisbar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
                pausen.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pause ${i + 1}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        androidx.compose.material3.IconButton(onClick = { pausen.removeAt(i) }) {
                            androidx.compose.material3.Icon(
                                androidx.compose.ui.res.painterResource(de.zeiterfassung.R.drawable.ic_delete),
                                contentDescription = "Pause ${i + 1} entfernen", tint = fehlbetragColor(),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        de.zeiterfassung.ui.ZeitFeld("von", p.von, { pausen[i] = p.copy(von = it) }, Modifier.weight(1f), "12:00")
                        de.zeiterfassung.ui.ZeitFeld("bis", p.bis, { pausen[i] = p.copy(bis = it) }, Modifier.weight(1f), "12:30")
                    }
                }
                FilledTonalButton(onClick = { pausen.add(PausenEingabe("", "")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("+ Pause hinzufügen")
                }
                if (ohneUhrzeitAlt > 0) {
                    OutlinedTextField(
                        value = ohneUhrzeit, onValueChange = { ohneUhrzeit = it },
                        label = { Text("Pause ohne Uhrzeit (Minuten)") },
                        supportingText = { Text("Von einem älteren Eintrag. Leeren, wenn du die Pause oben mit Uhrzeit einträgst.") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Notiz") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(date, start, end, pausen.toList(), ohneUhrzeit.trim().toIntOrNull() ?: 0, endNextDay, note)
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

private fun calcDate(millis: Long, zone: ZoneId): LocalDate =
    java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()