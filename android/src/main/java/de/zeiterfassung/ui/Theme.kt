package de.zeiterfassung.ui

import de.zeiterfassung.shared.tr
import de.zeiterfassung.shared.trKey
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
import androidx.compose.ui.graphics.lerp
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

/**
 * Eine Akzentfarbe zur Auswahl unter „Design". Hell: [hell] und [hellFlaeche]
 * (Container), dunkel: [dunkel] und [dunkelFlaeche]. Grün ist das Original.
 */
data class Akzent(
    val id: String,
    val name: String,
    val hell: Color,
    val hellFlaeche: Color,
    val dunkel: Color,
    val dunkelFlaeche: Color,
)

val AKZENTE = listOf(
    Akzent("gruen", trKey("Green"), Color(0xFF1E6B3B), Color(0xFFCDEBD5), Color(0xFF8FD3A6), Color(0xFF1F5233)),
    Akzent("petrol", trKey("Petrol"), Color(0xFF00686D), Color(0xFFC3EBEC), Color(0xFF7FD3D6), Color(0xFF0B4F53)),
    Akzent("blau", trKey("Blue"), Color(0xFF1F5CA6), Color(0xFFD5E3F8), Color(0xFF9EC3F3), Color(0xFF1C4372)),
    Akzent("lila", trKey("Purple"), Color(0xFF6747A6), Color(0xFFE5DBF8), Color(0xFFCBB7F5), Color(0xFF47317C)),
    Akzent("beere", trKey("Berry"), Color(0xFFA42F57), Color(0xFFF8D8E2), Color(0xFFF3A8C0), Color(0xFF762342)),
    Akzent("orange", trKey("Orange"), Color(0xFF9C4E0B), Color(0xFFFBDFC6), Color(0xFFF4B37C), Color(0xFF6B380C)),
)

/** Farben vom Hintergrundbild (ab Android 12). */
const val AKZENT_DYNAMISCH = "dynamisch"

private fun hellSchema(a: Akzent) = if (a.id == "gruen") Hell else Hell.copy(
    primary = a.hell,
    primaryContainer = a.hellFlaeche,
    secondary = a.hell,
    secondaryContainer = a.hellFlaeche,
    surfaceVariant = a.hellFlaeche,
    onSurfaceVariant = lerp(Color(0xFF4A4F4C), a.hell, 0.25f),
    onBackground = lerp(Color(0xFF1C1D1C), a.hell, 0.12f),
    onSurface = lerp(Color(0xFF1C1D1C), a.hell, 0.12f),
    onPrimaryContainer = lerp(Color(0xFF1C1D1C), a.hell, 0.25f),
    onSecondaryContainer = lerp(Color(0xFF1C1D1C), a.hell, 0.25f),
    background = lerp(Color(0xFFF7F7F6), a.hellFlaeche, 0.22f),
    surfaceContainerLow = lerp(Color(0xFFFAFAFA), a.hellFlaeche, 0.12f),
    surfaceContainer = lerp(Color(0xFFF3F3F2), a.hellFlaeche, 0.25f),
    surfaceContainerHigh = lerp(Color(0xFFEFEFEE), a.hellFlaeche, 0.30f),
    surfaceContainerHighest = lerp(Color(0xFFE8E8E7), a.hellFlaeche, 0.35f),
    outline = lerp(Color(0xFF7C807D), a.hell, 0.15f),
    outlineVariant = lerp(Color(0xFFD9DBD9), a.hellFlaeche, 0.4f),
)

private fun dunkelSchema(a: Akzent) = if (a.id == "gruen") Dunkel else Dunkel.copy(
    primary = a.dunkel,
    onPrimary = lerp(Color.Black, a.dunkelFlaeche, 0.6f),
    primaryContainer = a.dunkelFlaeche,
    onPrimaryContainer = a.hellFlaeche,
    secondary = a.dunkel,
    onSecondary = lerp(Color.Black, a.dunkelFlaeche, 0.6f),
    secondaryContainer = a.dunkelFlaeche,
    onSecondaryContainer = a.hellFlaeche,
    background = lerp(Color(0xFF111312), a.dunkelFlaeche, 0.18f),
    surface = lerp(Color(0xFF1A1C1B), a.dunkelFlaeche, 0.22f),
    surfaceVariant = lerp(Color(0xFF282B29), a.dunkelFlaeche, 0.3f),
    onSurfaceVariant = lerp(Color(0xFFC2C6C3), a.dunkel, 0.2f),
    surfaceContainerLowest = lerp(Color(0xFF0C0E0D), a.dunkelFlaeche, 0.12f),
    surfaceContainerLow = lerp(Color(0xFF161817), a.dunkelFlaeche, 0.18f),
    surfaceContainer = lerp(Color(0xFF1A1C1B), a.dunkelFlaeche, 0.22f),
    surfaceContainerHigh = lerp(Color(0xFF222523), a.dunkelFlaeche, 0.26f),
    surfaceContainerHighest = lerp(Color(0xFF2C2F2D), a.dunkelFlaeche, 0.3f),
    outlineVariant = lerp(Color(0xFF3C403D), a.dunkelFlaeche, 0.35f),
)

/** Vorschaufarbe für die Auswahl: die Akzentfarbe im aktuellen Design. */
fun akzentVorschau(id: String, dunkel: Boolean): Color =
    (AKZENTE.firstOrNull { it.id == id } ?: AKZENTE[0]).let { if (dunkel) it.dunkel else it.hell }

/** Ob gerade das dunkle Design aktiv ist (nach Einstellung, nicht nur nach System). */
val LocalIstDunkel = staticCompositionLocalOf { false }

/**
 * Material 3. [themeMode] ist "system", "hell" oder "dunkel". [akzent] ist die id
 * aus [AKZENTE] oder [AKZENT_DYNAMISCH] (Farben vom Hintergrundbild).
 */
@Composable
fun ZeiterfassungTheme(themeMode: String, akzent: String, content: @Composable () -> Unit) {
    val dunkel = when (themeMode) {
        "hell" -> false
        "dunkel" -> true
        else -> isSystemInDarkTheme()
    }
    val farbe = AKZENTE.firstOrNull { it.id == akzent } ?: AKZENTE[0]
    val colorScheme = when {
        akzent == AKZENT_DYNAMISCH && Build.VERSION.SDK_INT >= 31 ->
            if (dunkel) dynamicDarkColorScheme(LocalContext.current)
            else dynamicLightColorScheme(LocalContext.current)
        dunkel -> dunkelSchema(farbe)
        else -> hellSchema(farbe)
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