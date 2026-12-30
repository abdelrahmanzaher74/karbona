package io.github.abdelrahmanzaher74.karbona.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReportTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private val demo = DemoCompany(Language.AR, LocalDate.of(2026, 12, 30), cairo)
    private val home = demo.visits()[1].visit
    private val file = "a".repeat(64)
    private val work = Work(
        state = VisitState.DONE, startedAt = home.at, endedAt = home.at + 75 * 60_000,
        checks = mapOf("filters" to CheckAnswer.OK, "gas" to CheckAnswer.PROBLEM),
        readings = mapOf("pressure" to "68", "current" to " "),
        notes = "اتغير الكباستور",
        photos = listOf(Photo("1".repeat(64), PhotoKind.AFTER, 1), Photo("2".repeat(64), PhotoKind.BEFORE, 1)),
        parts = listOf(Part("p", "كباستور 35", Quantity(200), Money(12_050))),
        labour = Money(30_000), collected = Money(50_000), signature = Signature("سامح فؤاد", file),
    )

    private fun report(work: Work, language: Language = Language.AR) = buildReport(demo.company, "ياسر", home, work, language, cairo)

    @Test
    fun hasEverythingInOrder() {
        val report = report(work)
        assertEquals(
            listOf("الزيارة", "اللي اتعمل", "القياسات", "ملاحظات الفني", "قبل الشغل", "بعد الشغل", "قطع الغيار", "الحساب", "إمضا العميل"),
            report.sections.map { it.title },
        )
        val visit = (report.sections[0] as Section.Lines).lines.associate { it.label to it.value }
        assertEquals("الأربعاء 30 ديسمبر 2026", visit["التاريخ"])
        assertEquals("10:30 ص لحد 11:45 ص", visit["الوقت"]?.replace('\u00A0', ' '))
        assertEquals("سبليت 1.5 حصان، أوضة المعيشة", visit["الجهاز"])
        assertEquals(listOf(Line("ضغط الفريون", ltr("68 PSI"))), (report.sections[2] as Section.Lines).lines)
        assertEquals(listOf(listOf("كباستور 35", "2", "120.50", "241")), (report.sections[6] as Section.Parts).rows)
        assertEquals(listOf("241 ج.م", "300 ج.م", "541 ج.م", "500 ج.م", "41 ج.م"), (report.sections[7] as Section.Amounts).lines.map { it.value })
        assertEquals(file, (report.sections[8] as Section.Sign).file)
        assertTrue(report.finished)
    }

    /** The report must never look better than the work was. */
    @Test
    fun saysWhatWasNotChecked() {
        val rows = report(work).sections.filterIsInstance<Section.Checks>().single().rows
        assertEquals(JobType.AC_SERVICE.checks.size, rows.size)
        assertEquals(listOf("تمام", "مشكلة"), rows.filter { it.answer != null }.map { it.answerText })
        assertTrue(rows.filter { it.answer == null }.all { it.answerText == "ماتراجعش" })
    }

    @Test
    fun saysThatNobodySigned() {
        val sign = report(work.copy(signature = null, unsigned = "العميل خرج")).sections.last() as Section.Sign
        assertEquals("من غير إمضا: العميل خرج", sign.name)
        assertEquals(null, sign.file)
    }

    @Test
    fun aVisitThatWasNotFinishedSaysWhy() {
        val report = report(Work().stop(StopReason.NOBODY, "التليفون مقفول", home.at))
        assertFalse(report.finished)
        assertEquals("ماكملتش", report.stamp)
        assertEquals(listOf(Section.Text("ليه ماكملتش", "العميل مش موجود\nالتليفون مقفول")), report.sections.drop(1))
    }

    @Test
    fun hasNoArabicLabelsInEnglish() {
        val english = DemoCompany(Language.EN, LocalDate.of(2026, 12, 30), cairo)
        for (update in english.visits()) {
            val text = buildReport(english.company, english.technician.name, update.visit, update.work, Language.EN, cairo).toString()
            assertFalse(text, text.any { it in '\u0600'..'\u06ff' })
        }
    }

    @Test
    fun hoursNearNoonAndMidnight() {
        fun at(hour: Int) = LocalDate.of(2026, 1, 1).atTime(hour, 5).atZone(cairo).toInstant().toEpochMilli()
        assertEquals(listOf("12:05 AM", "11:05 AM", "12:05 PM", "1:05 PM"), listOf(0, 11, 12, 13).map { timeText(at(it), cairo, Language.EN).replace('\u00A0', ' ') })
    }
}
