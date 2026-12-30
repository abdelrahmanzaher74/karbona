package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
enum class Language { AR, EN }

/** The same words in both languages. */
data class Words(val ar: String, val en: String) {
    operator fun get(language: Language) = if (language == Language.AR) ar else en
}

/** Keeps a phone number, or a number with its unit, in one piece from left to right inside Arabic text. */
fun ltr(text: String) = if (text.isEmpty()) text else "\u2066$text\u2069"

private val days = listOf(
    Words("الاثنين", "Monday"), Words("الثلاثاء", "Tuesday"), Words("الأربعاء", "Wednesday"), Words("الخميس", "Thursday"),
    Words("الجمعة", "Friday"), Words("السبت", "Saturday"), Words("الأحد", "Sunday"),
)

private val months = listOf(
    Words("يناير", "January"), Words("فبراير", "February"), Words("مارس", "March"), Words("أبريل", "April"),
    Words("مايو", "May"), Words("يونيو", "June"), Words("يوليو", "July"), Words("أغسطس", "August"),
    Words("سبتمبر", "September"), Words("أكتوبر", "October"), Words("نوفمبر", "November"), Words("ديسمبر", "December"),
)

fun dayOf(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

/** "الأربعاء 30 ديسمبر", with the year only when asked. */
fun dayText(day: LocalDate, language: Language, year: Boolean = false): String {
    val text = "${days[day.dayOfWeek.value - 1][language]} ${day.dayOfMonth} ${months[day.monthValue - 1][language]}"
    return if (year) "$text ${day.year}" else text
}

/** Keeps "10:30" and "AM" on one line. */
private const val NO_BREAK = '\u00A0'

/** "10:30 ص" or "10:30 AM". */
fun timeText(millis: Long, zone: ZoneId, language: Language): String {
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val hour = (time.hour + 11) % 12 + 1
    val half = if (time.hour < 12) Words("ص", "AM") else Words("م", "PM")
    return "$hour:${time.minute.toString().padStart(2, '0')}$NO_BREAK${half[language]}"
}

/** People type on Arabic and on English keyboards. Everything is kept with the digits 0 to 9. */
fun westernDigits(text: String) = buildString {
    for (char in text) append(
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            '٫' -> '.'
            '٬' -> ','
            else -> char
        },
    )
}
