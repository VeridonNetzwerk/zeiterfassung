package de.zeiterfassung.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.zeiterfassung.R
import de.zeiterfassung.security.ServerUrlCheck
import de.zeiterfassung.shared.Calculator
import de.zeiterfassung.shared.Format
import de.zeiterfassung.shared.WageRule
import de.zeiterfassung.shared.WageType
import de.zeiterfassung.ui.AppViewModel
import de.zeiterfassung.ui.KartenAbstand
import de.zeiterfassung.ui.UiState
import de.zeiterfassung.ui.fehlbetragColor
import de.zeiterfassung.ui.isWide
import java.time.LocalDate
import java.time.ZoneId

/** Die Unterseiten von „Mehr". */
private enum class Seite(val titel: String) {
    KONTO("Überstundenkonto"),
    LOHN("Lohn & Auszahlungsgrenze"),
    PLAN("Arbeitszeiten & Pause"),
    SERVER("Server & Anmeldung"),
    ALLGEMEIN("Arbeitgeber & Erinnerung"),
    DARSTELLUNG("Design"),
}

/**
 * Mehr: eine kurze Liste mit je einer Zeile Zusammenfassung. Ein Tipp öffnet
 * die Unterseite. Quer stehen Liste und Unterseite nebeneinander.
 */
@Composable
fun MoreScreen(vm: AppViewModel, state: UiState, modifier: Modifier = Modifier) {
    val breit = isWide()
    var seite by rememberSaveable { mutableStateOf<Seite?>(null) }
    val angezeigt = seite ?: if (breit) Seite.KONTO else null

    if (!breit) BackHandler(enabled = seite != null) { seite = null }

    if (breit) {
        Row(
            modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
            ) {
                Liste(state, ausgewaehlt = angezeigt) { seite = it }
            }
            Column(
                Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(KartenAbstand),
            ) {
                angezeigt?.let { Unterseite(it, vm, state, zurueck = null) }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(KartenAbstand),
        ) {
            if (angezeigt == null) Liste(state, ausgewaehlt = null) { seite = it }
            else Unterseite(angezeigt, vm, state, zurueck = { seite = null })
        }
    }
}

// ---------------------------------------------------------------- Liste

@Composable
private fun ColumnScope.Liste(state: UiState, ausgewaehlt: Seite?, waehle: (Seite) -> Unit) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val now = System.currentTimeMillis()
    val dataset = state.dataset
    val regel = aktuelleRegel(dataset.wages)

    SyncHinweis(state)
    Gruppe {
        Eintrag(
            Seite.KONTO,
            Format.signedHm(calc.overtimePreview(dataset, now)) + " h inklusive laufendem Monat",
            ausgewaehlt, waehle,
        )
        Trenner()
        Eintrag(
            Seite.LOHN,
            regel?.let { regelText(it) } ?: "Noch nicht eingerichtet",
            ausgewaehlt, waehle, warnung = regel == null,
        )
        Trenner()
        Eintrag(Seite.PLAN, planText(dataset.settings), ausgewaehlt, waehle)
    }
    Text(
        "Einstellungen",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
    )
    Gruppe {
        Eintrag(
            Seite.DARSTELLUNG,
            when (state.themeMode) { "hell" -> "Hell"; "dunkel" -> "Dunkel"; else -> "Wie das Handy" } + " · " +
                (de.zeiterfassung.ui.AKZENTE.firstOrNull { it.id == state.accent }?.name ?: "Farben vom Hintergrundbild"),
            ausgewaehlt, waehle,
        )
        Trenner()
        Eintrag(
            Seite.SERVER,
            if (state.loggedIn) "Angemeldet · letzter Sync " +
                (state.lastSyncAt?.let { Format.dateTime(it, zone) } ?: "noch nie")
            else "Nicht angemeldet",
            ausgewaehlt, waehle, warnung = !state.loggedIn,
        )
        Trenner()
        Eintrag(
            Seite.ALLGEMEIN,
            dataset.settings.employerName.ifBlank { "Arbeitgeber" } +
                " · Erinnerung nach " + dataset.settings.reminderHours + " h",
            ausgewaehlt, waehle,
        )
    }
}

@Composable
private fun Gruppe(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(vertical = 6.dp), content = content)
    }
}

@Composable
private fun Trenner() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 20.dp),
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
)

@Composable
private fun Eintrag(
    seite: Seite,
    zusammenfassung: String,
    ausgewaehlt: Seite?,
    waehle: (Seite) -> Unit,
    warnung: Boolean = false,
) {
    val aktiv = ausgewaehlt == seite
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { waehle(seite) }
            .then(
                if (aktiv) Modifier.padding(horizontal = 6.dp) else Modifier,
            )
            .padding(horizontal = if (aktiv) 14.dp else 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                seite.titel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (aktiv) FontWeight.Bold else FontWeight.Medium,
                color = if (aktiv) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                zusammenfassung,
                style = MaterialTheme.typography.bodyMedium,
                color = if (warnung) fehlbetragColor() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
        }
        Icon(
            painterResource(R.drawable.ic_chevron), contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
        )
    }
}

// ---------------------------------------------------------------- Unterseiten

@Composable
private fun ColumnScope.Unterseite(seite: Seite, vm: AppViewModel, state: UiState, zurueck: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (zurueck != null) {
            IconButton(onClick = zurueck) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = "Zurück")
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(seite.titel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
    when (seite) {
        Seite.KONTO -> KontoSeite(vm, state)
        Seite.LOHN -> LohnSeite(vm, state)
        Seite.PLAN -> PlanSeite(vm, state)
        Seite.SERVER -> ServerSeite(vm, state)
        Seite.ALLGEMEIN -> AllgemeinSeite(vm, state)
        Seite.DARSTELLUNG -> DarstellungSeite(vm, state)
    }
}

@Composable
private fun Abschnitt(titel: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (titel != null) {
                Text(titel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun Hinweis(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
)

// ---------- Überstundenkonto

@Composable
private fun KontoSeite(vm: AppViewModel, state: UiState) {
    val zone = ZoneId.systemDefault()
    val calc = remember { Calculator(zone) }
    val now = System.currentTimeMillis()
    val dataset = state.dataset
    var dialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Stand", style = MaterialTheme.typography.labelLarge)
            val stand = calc.overtimeBalance(dataset, now)
            Text(
                Format.signedHm(stand) + " h",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (stand < 0) fehlbetragColor() else MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                "Mit dem laufenden Monat: " + Format.signedHm(calc.overtimePreview(dataset, now)) + " h",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    FilledTonalButton(onClick = { dialog = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
        Text("Buchung eintragen")
    }

    Abschnitt("Bewegungen") {
        val bewegungen = calc.accountMovements(dataset, now)
        if (bewegungen.isEmpty()) {
            Hinweis("Noch nichts gebucht. Überstunden kommen automatisch dazu, sobald ein Monat über der Grenze abgeschlossen ist.")
        }
        bewegungen.reversed().forEachIndexed { i, b ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(b.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        b.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                Text(
                    Format.signedHm(b.minutes) + " h",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (b.minutes < 0) fehlbetragColor() else MaterialTheme.colorScheme.primary,
                )
                if (b.adjustmentId != null) {
                    TextButton(onClick = { vm.deleteAdjustment(b.adjustmentId!!) }) {
                        Text("Löschen", color = fehlbetragColor())
                    }
                }
            }
        }
    }

    if (dialog) {
        var datum by remember { mutableStateOf(LocalDate.now().toString()) }
        var stunden by remember { mutableStateOf("") }
        var notiz by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Buchung eintragen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hinweis("Zum Beispiel −7:00, wenn Stunden extra ausgezahlt oder als Freizeit genommen wurden.")
                    OutlinedTextField(stunden, { stunden = it }, label = { Text("Stunden (z. B. −7 oder 2:30)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(datum, { datum = it }, label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(notiz, { notiz = it }, label = { Text("Notiz") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { vm.saveAdjustment(datum, stunden, notiz); dialog = false }) { Text("Eintragen") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Abbrechen") } },
        )
    }
}

// ---------- Lohn

private fun aktuelleRegel(regeln: List<WageRule>): WageRule? {
    val heute = LocalDate.now().toString()
    return regeln.filter { it.validFrom <= heute }.maxByOrNull { it.validFrom }
        ?: regeln.minByOrNull { it.validFrom }
}

private fun regelText(r: WageRule): String =
    (if (r.type == WageType.HOURLY) Format.euro(r.amountCents) + " pro Stunde" else Format.euro(r.amountCents) + " im Monat") +
        " · bis " + Format.hm(r.capMinutes) + " h"

@Composable
private fun LohnSeite(vm: AppViewModel, state: UiState) {
    var dialog by remember { mutableStateOf(false) }
    val regeln = state.dataset.wages.sortedByDescending { it.validFrom }
    val aktuell = aktuelleRegel(regeln)

    if (aktuell != null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("Gilt gerade", style = MaterialTheme.typography.labelLarge)
                Text(
                    if (aktuell.type == WageType.HOURLY) Format.euro(aktuell.amountCents) + " / h"
                    else Format.euro(aktuell.amountCents) + " / Monat",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Bis " + Format.hm(aktuell.capMinutes) + " h im Monat werden ausgezahlt, der Rest geht aufs Konto.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    } else {
        Abschnitt {
            Hinweis("Trag deinen Stundenlohn oder dein Gehalt ein, dann rechnet die App aus, was pro Monat kommen müsste.")
        }
    }

    FilledTonalButton(onClick = { dialog = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
        Text(if (aktuell == null) "Lohn eintragen" else "Neuen Lohn ab Datum eintragen")
    }

    if (regeln.isNotEmpty()) {
        Abschnitt("Verlauf") {
            regeln.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("ab " + r.validFrom, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            regelText(r),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        )
                    }
                    TextButton(onClick = { vm.deleteWageRule(r.id) }) { Text("Löschen", color = fehlbetragColor()) }
                }
            }
        }
    }

    if (dialog) {
        var datum by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
        var stundenlohn by remember { mutableStateOf(aktuell?.type != WageType.SALARY) }
        var betrag by remember { mutableStateOf("") }
        var grenze by remember { mutableStateOf(aktuell?.let { (it.capMinutes / 60).toString() } ?: "35") }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Lohn eintragen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = stundenlohn, onClick = { stundenlohn = true }, label = { Text("Stundenlohn") })
                        FilterChip(selected = !stundenlohn, onClick = { stundenlohn = false }, label = { Text("Monatsgehalt") })
                    }
                    OutlinedTextField(
                        betrag, { betrag = it },
                        label = { Text(if (stundenlohn) "Euro pro Stunde" else "Euro pro Monat") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        grenze, { grenze = it },
                        label = { Text("Höchstens ausgezahlt (Stunden im Monat)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(datum, { datum = it }, label = { Text("Gilt ab (JJJJ-MM-TT)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveWageRule(datum, if (stundenlohn) WageType.HOURLY else WageType.SALARY, betrag, grenze)
                    dialog = false
                }) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Abbrechen") } },
        )
    }
}

// ---------- Server

@Composable
private fun ServerSeite(vm: AppViewModel, state: UiState) {
    val zone = ZoneId.systemDefault()
    var adresse by remember { mutableStateOf(state.serverUrl) }
    LaunchedEffect(state.serverUrl) { if (state.serverUrl.isNotBlank()) adresse = state.serverUrl }

    if (state.loggedIn) {
        Abschnitt {
            Text("Verbunden mit", style = MaterialTheme.typography.labelLarge)
            Text(state.serverUrl, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Hinweis(
                "Letzter Sync: " + (state.lastSyncAt?.let { Format.dateTime(it, zone) } ?: "noch nie") +
                    if (state.outboxCount > 0) " · ${state.outboxCount} Änderungen warten" else "",
            )
            state.lastSyncError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = fehlbetragColor()) }
            Button(onClick = vm::syncNow, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
                Text("Jetzt synchronisieren")
            }
        }
    } else {
        var benutzer by remember { mutableStateOf("") }
        var passwort by remember { mutableStateOf("") }
        Abschnitt {
            Hinweis("Melde dich mit dem Konto an, das du im Webinterface angelegt hast. Danach gleicht die App alles automatisch ab, sobald der Server erreichbar ist.")
            OutlinedTextField(
                adresse, { adresse = it },
                label = { Text("Server-Adresse") },
                placeholder = { Text("http://100.x.y.z:15648") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            if (adresse.isNotBlank() && ServerUrlCheck.needsWarning(adresse)) {
                Text(
                    "Diese Adresse ist weder HTTPS noch im Heimnetz oder Tailscale. Andere könnten mitlesen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = fehlbetragColor(),
                )
            }
            OutlinedTextField(benutzer, { benutzer = it }, label = { Text("Benutzername") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                passwort, { passwort = it },
                label = { Text("Passwort") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Button(
                onClick = { vm.login(adresse.trim(), benutzer.trim(), passwort) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = CircleShape,
            ) { Text("Anmelden") }
        }
    }
}

// ---------- Arbeitgeber & Erinnerung

@Composable
private fun AllgemeinSeite(vm: AppViewModel, state: UiState) {
    val settings = state.dataset.settings
    var arbeitgeber by remember(settings.employerName) { mutableStateOf(settings.employerName) }
    var erinnerung by remember(settings.reminderHours) { mutableStateOf(settings.reminderHours.toString()) }
    Abschnitt {
        OutlinedTextField(arbeitgeber, { arbeitgeber = it }, label = { Text("Arbeitgeber") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Hinweis("Steht im PDF-Monatsbericht.")
        OutlinedTextField(
            erinnerung, { erinnerung = it },
            label = { Text("Erinnern nach … Stunden") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Hinweis("Wenn eine Schicht so lange läuft, fragt die App nach, ob du das Ausstempeln vergessen hast.")
        Button(
            onClick = { vm.saveSettings(arbeitgeber, erinnerung) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = CircleShape,
        ) { Text("Speichern") }
    }
}

// ---------- Darstellung

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DarstellungSeite(vm: AppViewModel, state: UiState) {
    Abschnitt("Helligkeit") {
        val optionen = listOf("system" to "Wie Handy", "hell" to "Hell", "dunkel" to "Dunkel")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            optionen.forEachIndexed { i, (wert, text) ->
                SegmentedButton(
                    selected = state.themeMode == wert,
                    onClick = { vm.setThemeMode(wert) },
                    shape = SegmentedButtonDefaults.itemShape(i, optionen.size),
                ) { Text(text, maxLines = 1) }
            }
        }
        Hinweis("„Wie Handy“ folgt dem dunklen Design deines Handys automatisch.")
    }
    Abschnitt("Farbe") {
        val dunkel = de.zeiterfassung.ui.LocalIstDunkel.current
        val optionen = de.zeiterfassung.ui.AKZENTE.map { Triple(it.id, it.name, if (dunkel) it.dunkel else it.hell) } +
            if (android.os.Build.VERSION.SDK_INT >= 31) listOf(
                Triple(de.zeiterfassung.ui.AKZENT_DYNAMISCH, "Hintergrundbild", MaterialTheme.colorScheme.primary)
            ) else emptyList()
        optionen.chunked(4).forEach { reihe ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                reihe.forEach { (id, name, farbe) ->
                    val gewaehlt = state.accent == id
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable { vm.setAccent(id) }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(farbe)
                                .then(if (gewaehlt) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (gewaehlt) Icon(
                                painterResource(R.drawable.ic_check), contentDescription = "Gewählt",
                                tint = if (dunkel) Color.Black else Color.White,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                repeat(4 - reihe.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) Hinweis("„Hintergrundbild“ übernimmt die Farben deines Handy-Hintergrunds.")
    }
}

// ---------- Arbeitszeiten & Pause

private fun planText(s: de.zeiterfassung.shared.AppSettings): String {
    val tage = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
    val plan = if (s.schedule.isEmpty()) "Kein Arbeitsplan" else s.schedule.sortedBy { it.day }.joinToString(", ") { tage[it.day - 1] }
    val pause = if (s.autoBreakMinutes > 0) " · ${s.autoBreakMinutes} min Pause" else ""
    return plan + pause
}

@Composable
private fun PlanSeite(vm: AppViewModel, state: UiState) {
    val settings = state.dataset.settings
    // Je Wochentag: aktiv, von, bis. Neu geladen, wenn sich der gespeicherte Plan ändert.
    val aktiv = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>().apply { (1..7).forEach { d -> put(d, settings.schedule.any { it.day == d }) } } }
    val von = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, String>().apply { (1..7).forEach { d -> put(d, settings.schedule.firstOrNull { it.day == d }?.start ?: "") } } }
    val bis = remember(settings.schedule) { androidx.compose.runtime.mutableStateMapOf<Int, String>().apply { (1..7).forEach { d -> put(d, settings.schedule.firstOrNull { it.day == d }?.end ?: "") } } }
    var pause by remember(settings.autoBreakMinutes) { mutableStateOf(if (settings.autoBreakMinutes > 0) settings.autoBreakMinutes.toString() else "") }
    var ab by remember(settings.autoBreakAfterMinutes) { mutableStateOf(if (settings.autoBreakAfterMinutes > 0) Format.hm(settings.autoBreakAfterMinutes.toLong()) else "") }
    var nachfragen by remember(settings.missedShiftReminder) { mutableStateOf(settings.missedShiftReminder) }

    Abschnitt("Normale Arbeitszeiten") {
        Hinweis("Trag ein, wann du normalerweise arbeitest. Ist dann nach 15 Minuten nichts gestempelt, fragt die App nach.")
        (1..7).forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(Format.weekdayName(d), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = aktiv[d] == true, onCheckedChange = { an ->
                    aktiv[d] = an
                    if (an && von[d].isNullOrBlank()) {
                        // Vom letzten aktiven Tag übernehmen, damit man nicht alles neu tippt.
                        val vorlage = (d - 1 downTo 1).firstOrNull { aktiv[it] == true }
                        von[d] = vorlage?.let { von[it] } ?: "08:00"
                        bis[d] = vorlage?.let { bis[it] } ?: "16:30"
                    }
                })
            }
            if (aktiv[d] == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    de.zeiterfassung.ui.ZeitFeld("von", von[d] ?: "", { von[d] = it }, Modifier.weight(1f))
                    de.zeiterfassung.ui.ZeitFeld("bis", bis[d] ?: "", { bis[d] = it }, Modifier.weight(1f))
                }
            }
            if (d == 7) Hinweis("Sonntags ist in Deutschland Arbeit nur in Ausnahmen erlaubt, z. B. in Gastronomie oder Pflege.")
            if (d < 7) Trenner()
        }
    }
    Abschnitt("Pause automatisch abziehen") {
        Hinweis("Wenn du keine Pause stempelst, zieht die App beim Ausstempeln diese Pause ab. Sie steht dann als „automatisch“ im Nachweis.")
        OutlinedTextField(
            pause, { pause = it.filter(Char::isDigit).take(3) },
            label = { Text("Pause in Minuten") }, placeholder = { Text("z. B. 30, leer = aus") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            ab, { ab = it },
            label = { Text("Erst ab Schichtlänge (Stunden)") }, placeholder = { Text("leer = immer, z. B. 6") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Hinweis("Gesetzlich gilt: ab 6 Stunden mindestens 30 Minuten, ab 9 Stunden 45 Minuten.")
    }
    Abschnitt {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Nachfragen, wenn nichts gestempelt ist", style = MaterialTheme.typography.bodyLarge)
                Hinweis("Mit Knöpfen für Standardzeit, Krank und Urlaub.")
            }
            Spacer(Modifier.size(12.dp))
            Switch(checked = nachfragen, onCheckedChange = { nachfragen = it })
        }
    }
    Button(
        onClick = {
            vm.saveSchedule(
                (1..7).filter { aktiv[it] == true }.associateWith { (von[it] ?: "") to (bis[it] ?: "") },
                pause, ab, nachfragen,
            )
        },
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = CircleShape,
    ) { Text("Speichern") }
}
