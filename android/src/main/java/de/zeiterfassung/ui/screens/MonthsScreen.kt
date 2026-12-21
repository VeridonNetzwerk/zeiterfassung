package de.zeiterfassung.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.MonthSummary
import de.zeiterfassung.shared.WageType
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.UiState
import de.zeiterfassung.ui.ZweiSpalten
import de.zeiterfassung.ui.fehlbetragColor
import de.zeiterfassung.ui.kontoGelb
import de.zeiterfassung.ui.kontoText
import java.time.YearMonth
import java.time.ZoneId

/**
 * Monate: Monat mit Pfeilen wechseln. Oben die Zusammenfassung mit dem
 * geteilten Balken (auszahlbar grün, Konto gelb), dem erwarteten Betrag und
 * der Differenz (rot, mit Stunden). Darunter „Ausgezahlt" und die Schichten.
 */
@Composable
fun MonthsScreen(vm: AppViewModel, state: UiState, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val now = System.currentTimeMillis()
    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    val summary = calc.month(state.dataset, month, now)
    val shifts = state.dataset.shifts
        .filter { calc.monthOf(it) == month }
        .sortedBy { it.start }

    // Eingabefelder für „Ausgezahlt"
    var euroInput by remember(month) { mutableStateOf(summary.receivedCents?.let { euroText(it) } ?: "") }
    var dateInput by remember(month) { mutableStateOf(summary.receivedDate ?: "") }
    var noteInput by remember(month) { mutableStateOf(summary.paymentNote) }

    ZweiSpalten(modifier, links = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹", fontSize = 30.sp) }
            Text(
                Format.monthName(month) + if (summary.closed) "" else "  ·  läuft noch",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("›", fontSize = 30.sp) }
        }


        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp)) {
                Summary(summary, calc)
            }
        }


        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ausgezahlt", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = euroInput, onValueChange = { euroInput = it },
                    label = { Text("Betrag (€)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dateInput, onValueChange = { dateInput = it },
                    label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteInput, onValueChange = { noteInput = it },
                    label = { Text("Notiz") }, modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { vm.savePayment(month.toString(), euroInput.ifBlank { null }, dateInput, noteInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(if (summary.receivedCents != null) "Auszahlung ändern" else "Auszahlung eintragen")
                }
            }
        }


    }, rechts = {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Schichten", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (shifts.isEmpty()) {
                    Text("Keine Schichten in diesem Monat.", style = MaterialTheme.typography.bodyMedium)
                }
                shifts.forEach { shift ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                Format.date(shift.start, zone) + "  ·  " + Format.time(shift.start, zone) +
                                    " – " + (shift.end?.let { Format.time(it, zone) } ?: "läuft"),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val pausen = Format.breaks(shift, zone)
                            Text(
                                if (pausen.isEmpty()) "ohne Pause" else "Pause $pausen",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            )
                        }
                        Text(
                            Format.hm(shift.workedMinutes(now)) + " h",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    })
}

@Composable
private fun Summary(summary: MonthSummary, calc: Calculator) {
    val gruen = MaterialTheme.colorScheme.primary
    val gelb = kontoGelb()

    Text(
        "Gearbeitet: " + Format.hm(summary.workedMinutes) + " h",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    if (summary.absenceMinutes > 0) {
        val teile = listOfNotNull(
            summary.sickDays.takeIf { it > 0 }?.let { "$it ${if (it == 1) "Tag" else "Tage"} krank" },
            summary.vacationDays.takeIf { it > 0 }?.let { "$it ${if (it == 1) "Tag" else "Tage"} Urlaub" },
        )
        Text(
            "Dazu " + Format.hm(summary.absenceMinutes) + " h (" + teile.joinToString(", ") + ") · zusammen " +
                Format.hm(summary.totalMinutes) + " h",
            style = MaterialTheme.typography.bodyMedium,
            color = kontoText(),
        )
    }
    Spacer(Modifier.height(8.dp))

    // Geteilter Balken: auszahlbar grün, Konto gelb
    // Compose erlaubt kein weight(0): leere Teile werden weggelassen, ohne
    // Stunden zeigt der Balken nur die graue Fläche.
    val gesamt = summary.totalMinutes.coerceAtLeast(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
    ) {
        if (summary.payableMinutes > 0) {
            Box(Modifier.weight(summary.payableMinutes.toFloat() / gesamt).fillMaxHeight().background(gruen))
        }
        if (summary.toAccountMinutes > 0) {
            Box(Modifier.weight(summary.toAccountMinutes.toFloat() / gesamt).fillMaxHeight().background(gelb))
        }
    }
    Spacer(Modifier.height(4.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            Format.hm(summary.payableMinutes) + " h auszahlbar",
            style = MaterialTheme.typography.bodySmall,
            color = gruen,
            modifier = Modifier.weight(1f),
        )
        Text(
            Format.hm(summary.toAccountMinutes) + " h aufs Konto",
            style = MaterialTheme.typography.bodySmall,
            color = kontoText(),
        )
    }
    val cap = summary.capMinutes
    if (cap != null) {
        Text(
            "Grenze: " + Format.hm(cap) + " h pro Monat",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
    }

    Spacer(Modifier.height(10.dp))
    HorizontalDivider()
    Spacer(Modifier.height(10.dp))

    val expectedText = summary.expectedCents?.let { Format.euro(it) } ?: "noch offen (keine Lohnregel bzw. kein Betrag)"
    Text("Zu erwarten: " + expectedText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (summary.wageType == WageType.SALARY) {
        Text("Monatsgehalt – Differenz nur in €.", style = MaterialTheme.typography.bodySmall)
    }

    Spacer(Modifier.height(6.dp))
    val receivedText = summary.receivedCents?.let { Format.euro(it) } ?: "nicht eingetragen"
    Text("Ausgezahlt: " + receivedText + (summary.receivedDate?.let { " am " + it } ?: ""))

    val missing = summary.missingMinutes
    summary.differenceCents?.let { diff ->
        Spacer(Modifier.height(6.dp))
        val negative = diff < 0
        Text(
            buildString {
                append("Differenz: ")
                append(Format.euro(diff))
                if (negative && missing != null) {
                    append("  (fehlen ")
                    append(Format.hm(missing))
                    append(" h)")
                }
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (negative) fehlbetragColor() else MaterialTheme.colorScheme.primary,
        )
    }
}

private fun euroText(cents: Long): String =
    (cents / 100).toString() + "," + "%02d".format(cents % 100)