package de.zeiterfassung.shared

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegionTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val calc = Calculator(zone)
    private fun t(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    @AfterTest
    fun reset() {
        I18n.use("en")
        Format.use("en", "US", "USD")
    }

    @Test
    fun `every language has every text with the same placeholders`() {
        val placeholders = Regex("\\{\\d\\}")
        val keys = I18n.load("de").keys
        assertTrue(keys.size > 400)
        for (lang in I18n.LANGUAGES.keys - "en") {
            val texts = I18n.load(lang)
            assertEquals(keys, texts.keys, lang)
            for ((k, v) in texts) {
                assertTrue(v.isNotBlank(), "$lang: $k")
                assertEquals(placeholders.findAll(k).map { it.value }.sorted().toList(), placeholders.findAll(v).map { it.value }.sorted().toList(), "$lang: $k -> $v")
            }
        }
    }

    @Test
    fun `every country has a valid currency and readable holidays`() {
        assertTrue(Countries.all.size > 240)
        for ((code, c) in Countries.all) {
            java.util.Currency.getInstance(c.currency)
            assertTrue(c.firstDay in 1..7 && c.weekend.all { it in 1..7 }, code)
            Countries.holidays(code, c.regions.keys.firstOrNull().orEmpty())
        }
    }

    @Test
    fun `holidays depend on the region`() {
        val epiphany = LocalDate.of(2027, 1, 6)
        assertNotNull(Countries.holidays("DE", "BY")[epiphany])
        assertNull(Countries.holidays("DE", "BE")[epiphany])
        assertNull(Countries.holidays("DE", "")[epiphany])
        assertNotNull(Countries.holidays("DE", "")[LocalDate.of(2026, 12, 25)])
        assertNotNull(Countries.holidays("US", "")[LocalDate.of(2026, 7, 4)])
    }

    @Test
    fun `users from before the country setting stay on Germany and Euro`() {
        val old = Dataset(shifts = listOf(Shift("a", t("2026-12-01T08:00"), t("2026-12-01T16:00"))))
        assertEquals("DE" to "EUR", Region.resolve(old, Locale.US).let { it.country to it.currency })
        assertEquals("US" to "USD", Region.resolve(Dataset(), Locale.US).let { it.country to it.currency })
        assertTrue(Dataset().isEmpty)
    }

    @Test
    fun `formats follow language and country`() {
        Format.use("de", "DE", "EUR")
        assertEquals("1.234,50\u00a0€", Format.money(123450))
        assertEquals("21.12.2026", Format.date(LocalDate.of(2026, 12, 21)))
        Format.use("en", "US", "USD")
        assertEquals("$1,234.50", Format.money(123450))
        assertEquals("12/21/2026", Format.date(LocalDate.of(2026, 12, 21)))
        assertEquals("4:30\u00a0PM", Format.clock("16:30"))
        Format.use("ja", "JP", "JPY")
        assertEquals("1234", Format.moneyInput(123400))
        assertEquals("2026年12月", Format.monthName(YearMonth.of(2026, 12)))
        // Traditional script stays, whatever the country is.
        Format.use("zh-TW", "DE", "EUR")
        assertEquals("Hant", Format.locale.script)
        assertEquals("zh-TW", I18n.match(Locale.forLanguageTag("zh-Hant-HK")))
        for (lang in I18n.LANGUAGES.keys) {
            Format.use(lang, "DE", "EUR")
            Format.longDay(LocalDate.of(2026, 12, 21))
            assertTrue("2026" !in Format.longDay(LocalDate.of(2026, 12, 21)), lang)
        }
    }

    @Test
    fun `amounts are read with either decimal separator`() {
        assertEquals(1420, Format.parseMoney("14,20"))
        assertEquals(1420, Format.parseMoney("14.20"))
        assertEquals(123450, Format.parseMoney("1.234,50"))
        assertEquals(123450, Format.parseMoney("1,234.50"))
        assertEquals(123400, Format.parseMoney("1,234"))
        assertNull(Format.parseMoney("abc"))
    }

    // December 25, 2026 is a Friday, December 26 a Saturday.
    private val plan = AppSettings(country = "DE", schedule = listOf(WorkDay(5, "08:00", "14:00")), holidaysPaidFrom = "2026-12-01")

    @Test
    fun `paid holidays count only on scheduled days without another entry`() {
        val now = t("2026-12-20T10:00")
        val ds = Dataset(settings = plan)
        val month = calc.month(ds.withPaidHolidays(calc, now), YearMonth.of(2026, 12), now)
        assertEquals(1, month.holidayDays)
        assertEquals(360, month.absenceMinutes)
        val worked = ds.copy(shifts = listOf(Shift("a", t("2026-12-25T08:00"), t("2026-12-25T10:00"))))
        assertEquals(0, calc.month(worked.withPaidHolidays(calc, now), YearMonth.of(2026, 12), now).holidayDays)
        assertEquals(0, Dataset(settings = plan.copy(holidaysPaidFrom = "")).withPaidHolidays(calc, now).absences.size)
        assertEquals(0, Dataset(settings = plan.copy(holidaysPaidFrom = "2026-12-26")).withPaidHolidays(calc, now).absences.size)
    }

    @Test
    fun `a holiday entered by hand is kept and replaces the automatic one`() {
        val now = t("2026-12-20T10:00")
        val own = Absence("x", "2026-12-25", AbsenceKind.HOLIDAY, 300)
        val record = SyncRecord(RecordTypes.ABSENCE, "x", ZJson.encodeToJsonElement(Absence.serializer(), own), 1)
        val ds = Dataset.fromRecords(listOf(record)).copy(settings = plan)
        val month = calc.month(ds.withPaidHolidays(calc, now), YearMonth.of(2026, 12), now)
        assertEquals(1, month.holidayDays)
        assertEquals(300, month.absenceMinutes)
        assertTrue(!own.automatic && Dataset(settings = plan).withPaidHolidays(calc, now).absences.single().automatic)
    }

    @Test
    fun `no reminder on a public holiday`() {
        val ds = Dataset(settings = plan)
        assertNull(calc.missedShift(ds, t("2026-12-25T10:00")))
        assertNotNull(calc.missedShift(ds, t("2026-12-18T10:00")))
    }

    @Test
    fun `the week starts on the day of the country`() {
        // Sunday, December 20: a new week in the US, the same week in Germany.
        val shifts = listOf(Shift("a", t("2026-12-19T08:00"), t("2026-12-19T10:00")))
        val now = t("2026-12-20T12:00")
        assertEquals(120, calc.weekMinutes(Dataset(shifts, settings = AppSettings(country = "DE")), now))
        assertEquals(0, calc.weekMinutes(Dataset(shifts, settings = AppSettings(country = "US")), now))
    }
}
