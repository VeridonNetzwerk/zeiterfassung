package de.zeiterfassung.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import de.zeiterfassung.shared.Format

// Stil C: ruhiges Grün, weiche Flächen, runde Knöpfe.
private val StilGruen = Color(0xFF1E6B3B)
private val StilHeld = Color(0xFFCDEBD5)
private val StilKonto = Color(0xFFFFE9B8)
private val StilHintergrund = Color(0xFFF6F8F3)
private val StilText = Color(0xFF1B2A20)

private val Hell = lightColorScheme(
    primary = StilGruen,
    onPrimary = Color.White,
    primaryContainer = StilHeld,
    onPrimaryContainer = StilText,
    secondary = StilGruen,
    secondaryContainer = StilHeld,
    onSecondaryContainer = StilText,
    tertiary = Color(0xFF8A6D1B),
    tertiaryContainer = StilKonto,
    onTertiaryContainer = StilText,
    background = StilHintergrund,
    onBackground = StilText,
    surface = Color.White,
    onSurface = StilText,
    surfaceVariant = StilHeld,
    onSurfaceVariant = Color(0xFF4A5A4F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FBF7),
    surfaceContainer = Color(0xFFF1F4EE),
    surfaceContainerHigh = Color(0xFFEDF1EA),
    surfaceContainerHighest = Color(0xFFE6EBE3),
    outline = Color(0xFF7A877E),
    outlineVariant = Color(0xFFD5DDD5),
    error = Color(0xFFB3261E),
)

// Dunkel: tiefes Grünschwarz statt reinem Schwarz, gleiche Farbrollen wie hell.
private val Dunkel = darkColorScheme(
    primary = Color(0xFF8FD3A6),
    onPrimary = Color(0xFF00391E),
    primaryContainer = Color(0xFF1F5233),
    onPrimaryContainer = Color(0xFFCDEBD5),
    secondary = Color(0xFF8FD3A6),
    onSecondary = Color(0xFF00391E),
    secondaryContainer = Color(0xFF1F5233),
    onSecondaryContainer = Color(0xFFCDEBD5),
    tertiary = Color(0xFFE9C46A),
    tertiaryContainer = Color(0xFF4A3B12),
    onTertiaryContainer = Color(0xFFFFE9B8),
    background = Color(0xFF0F1511),
    onBackground = Color(0xFFDFE6DE),
    surface = Color(0xFF19211B),
    onSurface = Color(0xFFDFE6DE),
    surfaceVariant = Color(0xFF26302A),
    onSurfaceVariant = Color(0xFFBDC9BF),
    surfaceContainerLowest = Color(0xFF0B100C),
    surfaceContainerLow = Color(0xFF151C17),
    surfaceContainer = Color(0xFF19211B),
    surfaceContainerHigh = Color(0xFF212A23),
    surfaceContainerHighest = Color(0xFF2B352E),
    outline = Color(0xFF89958B),
    outlineVariant = Color(0xFF3A453D),
    error = Color(0xFFF2B8B5),
)

/** Ob gerade das dunkle Design aktiv ist (nach Einstellung, nicht nur nach System). */
val LocalIstDunkel = staticCompositionLocalOf { false }

/**
 * Material 3. [themeMode] ist "system", "hell" oder "dunkel". Dynamic Color
 * (Farben vom Hintergrundbild) ist zusätzlich umschaltbar; ohne bleibt es bei
 * der festen grünen Farbwelt.
 */
@Composable
fun ZeiterfassungTheme(themeMode: String, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dunkel = when (themeMode) {
        "hell" -> false
        "dunkel" -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dunkel) dynamicDarkColorScheme(LocalContext.current)
            else dynamicLightColorScheme(LocalContext.current)
        dunkel -> Dunkel
        else -> Hell
    }
    CompositionLocalProvider(LocalIstDunkel provides dunkel) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

/** Rot für Fehlbeträge: dunkleres Rot im hellen, helles Rot im dunklen Design. */
@Composable
fun fehlbetragColor(): Color =
    if (LocalIstDunkel.current) Color(0xFFF2B8B5) else Color(0xFFB3261E)

/** Gelb für Stunden, die aufs Überstundenkonto gehen (Balken). */
@Composable
fun kontoGelb(): Color = if (LocalIstDunkel.current) Color(0xFFE9C46A) else Color(0xFFE0B23F)

/** Lesbarer Text in der Kontofarbe. */
@Composable
fun kontoText(): Color = if (LocalIstDunkel.current) Color(0xFFE9C46A) else Color(0xFF8A6D1B)

/** Geteilter Balken: auszahlbar grün, Konto gelb (Stil C). */
data class BalkenSegments(val gruen: Float, val gelb: Float)

fun balkenAnteile(gearbeitetMinuten: Long, auszahlbarMinuten: Long): BalkenSegments {
    if (gearbeitetMinuten <= 0) return BalkenSegments(0f, 0f)
    val gesamt = gearbeitetMinuten.toFloat()
    return BalkenSegments(
        gruen = auszahlbarMinuten / gesamt,
        gelb = (gearbeitetMinuten - auszahlbarMinuten) / gesamt,
    )
}