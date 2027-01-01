package de.zeiterfassung.ui.screens

import de.zeiterfassung.shared.tr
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
    var euroInput by remember(month) { mutableStateOf(summary.receivedCents?.let { Format.moneyInput(it) } ?: "") }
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
                Format.monthName(month) + if (summary.closed) "" else "  ·  " + tr("still running"),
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
                Text(tr("Paid out"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = euroInput, onValueChange = { euroInput = it },
                    label = { Text(tr("Amount ({0})", Format.currencySymbol)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                de.zeiterfassung.ui.DatumFeld(tr("Date"), dateInput, { dateInput = it }, Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = noteInput, onValueChange = { noteInput = it },
                    label = { Text(tr("Note")) }, modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { vm.savePayment(month.toString(), euroInput.ifBlank { null }, dateInput, noteInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(if (summary.receivedCents != null) tr("Change payment") else tr("Add payment"))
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
                Text(tr("Shifts"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (shifts.isEmpty()) {
                    Text(tr("No shifts in this month."), style = MaterialTheme.typography.bodyMedium)
                }
                shifts.forEach { shift ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                Format.date(shift.start, zone) + "  ·  " + Format.time(shift.start, zone) +
                                    " – " + (shift.end?.let { Format.time(it, zone) } ?: tr("running")),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val pausen = Format.breaks(shift, zone)
                            Text(
                                if (pausen.isEmpty()) tr("without break") else tr("Break {0}", pausen),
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

/** Auszahlbar grün, Konto gelb, grau fehlt noch bis zur Grenze. */
@Composable
internal fun StundenBalken(summary: MonthSummary) {
    val offen = (summary.capMinutes ?: 0) - summary.totalMinutes
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
    ) {
        // Compose erlaubt kein weight(0): leere Teile werden weggelassen.
        val gruen = minOf(summary.totalMinutes, summary.payableMinutes)
        if (gruen > 0) Box(Modifier.weight(gruen.toFloat()).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        if (summary.toAccountMinutes > 0) Box(Modifier.weight(summary.toAccountMinutes.toFloat()).fillMaxHeight().background(kontoGelb()))
        if (offen > 0) Spacer(Modifier.weight(offen.toFloat()))
    }
}

@Composable
private fun Summary(summary: MonthSummary, calc: Calculator) {
    val gruen = MaterialTheme.colorScheme.primary

    Text(
        tr("Worked: {0} h", Format.hm(summary.workedMinutes)),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    if (summary.absenceMinutes > 0) {
        val teile = listOfNotNull(
            summary.sickDays.takeIf { it > 0 }?.let { tr("Sick days: {0}", it) },
            summary.vacationDays.takeIf { it > 0 }?.let { tr("Vacation days: {0}", it) },
            summary.holidayDays.takeIf { it > 0 }?.let { tr("Holidays: {0}", it) },
        )
        Text(
            tr("Plus {0} h ({1}) · total {2} h", Format.hm(summary.absenceMinutes), teile.joinToString(", "), Format.hm(summary.totalMinutes)),
            style = MaterialTheme.typography.bodyMedium,
            color = kontoText(),
        )
    }
    Spacer(Modifier.height(8.dp))

    StundenBalken(summary)
    Spacer(Modifier.height(4.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            tr("{0} h payable", Format.hm(summary.payableMinutes)),
            style = MaterialTheme.typography.bodySmall,
            color = gruen,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (summary.toAccountMinutes < 0) tr("Minus hours: {0} h", Format.hm(-summary.toAccountMinutes))
            else tr("{0} h to overtime", Format.hm(summary.toAccountMinutes)),
            style = MaterialTheme.typography.bodySmall,
            color = kontoText(),
        )
    }
    val cap = summary.capMinutes
    if (cap != null) {
        Text(
            tr("Limit: {0} h per month", Format.hm(cap)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
    }

    Spacer(Modifier.height(10.dp))
    HorizontalDivider()
    Spacer(Modifier.height(10.dp))

    val expectedText = summary.expectedCents?.let { Format.money(it) } ?: tr("unknown (no wage rule or amount)")
    Text(tr("Expected: {0}", expectedText), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (summary.wageType == WageType.SALARY) {
        Text(tr("Monthly salary: the difference is only shown as an amount."), style = MaterialTheme.typography.bodySmall)
    }

    Spacer(Modifier.height(6.dp))
    val receivedText = summary.receivedCents?.let { Format.money(it) } ?: tr("not entered")
    Text(summary.receivedDate?.let { tr("Paid out: {0} on {1}", receivedText, Format.isoDate(it)) } ?: tr("Paid out: {0}", receivedText))

    val missing = summary.missingMinutes
    summary.differenceCents?.let { diff ->
        Spacer(Modifier.height(6.dp))
        val negative = diff < 0
        Text(
            buildString {
                append(tr("Difference: {0}", Format.money(diff)))
                if (negative && missing != null) append(" · ").append(tr("{0} h short", Format.hm(missing)))
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (negative) fehlbetragColor() else MaterialTheme.colorScheme.primary,
        )
    }
}

private fun euroText(cents: Long): String =
    (cents / 100).toString() + "," + "%02d".format(cents % 100)