package io.github.abdelrahmanzaher74.karbona

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import io.github.abdelrahmanzaher74.karbona.core.CheckAnswer
import io.github.abdelrahmanzaher74.karbona.core.DemoCompany
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.Money
import io.github.abdelrahmanzaher74.karbona.core.Part
import io.github.abdelrahmanzaher74.karbona.core.Photo
import io.github.abdelrahmanzaher74.karbona.core.PhotoKind
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.Quantity
import io.github.abdelrahmanzaher74.karbona.core.Signature
import io.github.abdelrahmanzaher74.karbona.core.StopReason
import io.github.abdelrahmanzaher74.karbona.core.Visit
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.buildReport
import io.github.abdelrahmanzaher74.karbona.data.Account
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import io.github.abdelrahmanzaher74.karbona.data.VisitRow
import io.github.abdelrahmanzaher74.karbona.report.ReportPages
import io.github.abdelrahmanzaher74.karbona.ui.Drawing
import io.github.abdelrahmanzaher74.karbona.ui.EntryState
import io.github.abdelrahmanzaher74.karbona.ui.HistoryContent
import io.github.abdelrahmanzaher74.karbona.ui.KarbonaTheme
import io.github.abdelrahmanzaher74.karbona.ui.LocalPhotos
import io.github.abdelrahmanzaher74.karbona.ui.ReportContent
import io.github.abdelrahmanzaher74.karbona.ui.ReportState
import io.github.abdelrahmanzaher74.karbona.ui.SettingsContent
import io.github.abdelrahmanzaher74.karbona.ui.SignContent
import io.github.abdelrahmanzaher74.karbona.ui.SignInContent
import io.github.abdelrahmanzaher74.karbona.ui.TodayContent
import io.github.abdelrahmanzaher74.karbona.ui.TodayState
import io.github.abdelrahmanzaher74.karbona.ui.UnsentContent
import io.github.abdelrahmanzaher74.karbona.ui.VisitActions
import io.github.abdelrahmanzaher74.karbona.ui.VisitContent
import io.github.abdelrahmanzaher74.karbona.ui.VisitScreenState
import io.github.abdelrahmanzaher74.karbona.ui.WelcomeContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@Config(qualifiers = "ar-rEG-ldrtl-w390dp-h844dp-440dpi") class ArabicScreensTest : Screens(Language.AR, "ar")
@Config(qualifiers = "en-rUS-ldltr-w390dp-h844dp-440dpi") class EnglishScreensTest : Screens(Language.EN, "en")
@Config(qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-320dpi", fontScale = 1.6f) class LargeArabicScreensTest : Screens(Language.AR, "ar-large")
@Config(qualifiers = "en-rUS-ldltr-w360dp-h640dp-320dpi", fontScale = 1.6f) class LargeEnglishScreensTest : Screens(Language.EN, "en-large")

/** Draws every screen on the computer, checks what matters on it, and saves a picture in build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
abstract class Screens(private val language: Language, private val folder: String) {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 30)
    private val demo = DemoCompany(language, today, zone)
    private fun words(ar: String, en: String) = if (language == Language.AR) ar else en
    private fun text(id: Int, vararg values: Any) = context.getString(id, *values)

    private fun show(screen: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalPhotos provides { name, _ -> photo(name) }) { KarbonaTheme(screen) }
    }

    private fun picture(name: String) {
        // A photo is read in the background
        Thread.sleep(150)
        compose.waitForIdle()
        val screen = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val bitmap = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { screen.draw(Canvas(bitmap)) }
        save(name, bitmap)
    }

    private fun save(name: String, bitmap: Bitmap) {
        val file = File("build/screenshots/$folder/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** An air conditioner on a wall, before and after washing, and a signature. */
    private fun photo(name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(560, 420, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (name == SIGNATURE) return drawing().bitmap()
        val clean = name.startsWith("2")
        canvas.drawColor(if (clean) 0xFFB9CBD2.toInt() else 0xFFA9A79C.toInt())
        paint.color = if (clean) 0xFFF7F9FA.toInt() else 0xFFD9D3C3.toInt()
        canvas.drawRoundRect(RectF(50f, 100f, 510f, 270f), 22f, 22f, paint)
        paint.color = if (clean) 0xFF5B6B75.toInt() else 0xFF4C463B.toInt()
        canvas.drawRoundRect(RectF(80f, 225f, 480f, 248f), 8f, 8f, paint)
        paint.strokeWidth = 3f
        for (x in 90..470 step 14) canvas.drawLine(x.toFloat(), 118f, x.toFloat(), 205f, paint.apply { alpha = if (clean) 60 else 150 })
        if (!clean) for (index in 0..160) canvas.drawCircle(70f + index * 37 % 420, 112f + index * 53 % 140, 2f + index % 5, paint.apply { color = 0x885A4E3A.toInt() })
        return bitmap
    }

    private fun drawing() = Drawing().apply {
        lines += (0..60).map { Offset(0.18f + it * 0.0085f, 0.55f + 0.22f * kotlin.math.sin(it / 5.5f) * (1 - it / 90f)) }
        lines += (0..20).map { Offset(0.25f + it * 0.022f, 0.82f - it * 0.004f) }
    }

    private val home: Visit = demo.visits()[1].visit
    private val working = Work(
        state = VisitState.WORKING, leftAt = home.at - 1_500_000, startedAt = home.at + 180_000,
        checks = mapOf("filters" to CheckAnswer.OK, "indoor" to CheckAnswer.OK, "outdoor" to CheckAnswer.OK, "drain" to CheckAnswer.OK, "gas" to CheckAnswer.PROBLEM),
        readings = mapOf("pressure" to "55", "current" to "6.4"),
        notes = words("الفريون نقص تاني من الصيف. فيه تسريب عند صامولة الوحدة الخارجية واتربطت.", "Refrigerant dropped again since summer. There was a leak at the outdoor unit's nut, now tightened."),
        photos = listOf(Photo("1".repeat(64), PhotoKind.BEFORE, 1), Photo("2".repeat(64), PhotoKind.AFTER, 1)),
        parts = listOf(Part("p", words("فريون R410 نص كيلو", "R410 refrigerant, half a kilo"), Quantity.ONE, Money(45_000)), Part("q", words("مواسير نحاس متر", "Copper pipe, metre"), Quantity(150), Money(12_000))),
        labour = Money(30_000),
    )
    private val done = working.copy(
        state = VisitState.DONE, endedAt = home.at + 4_500_000, collected = Money(80_000), signature = Signature(home.customer.name, SIGNATURE),
        checks = working.checks + ("wiring" to CheckAnswer.OK), readings = working.readings + ("air" to "11"),
    )

    private fun row(work: Work, visit: Visit = home) = VisitRow(visit.id, visit.at, visit.customer.id, visit, work, if (work == Work()) 0 else 5, false)
    private val account = Account(demo.technician, demo.company, server = null, token = "", sentAt = home.at + 60_000)
    private val rows = demo.visits().map { row(it.work, it.visit) }.let { it.take(1) + row(done) + it.drop(2) }
    private val offline = TodayState(account, rows, mapOf(home.id to Unsent(text = true, photos = 2, signature = true)), online = false)

    @Test
    fun welcome() {
        var demo = 0
        show { WelcomeContent({ demo++ }, {}, {}) }
        picture("welcome")
        compose.onNodeWithText(text(R.string.open_demo)).performScrollTo().performClick()
        assertEquals(1, demo)
    }

    @Test
    fun signIn() {
        show { SignInContent(EntryState.WRONG_CODE, "", {}, { _, _ -> }) }
        val button = compose.onAllNodesWithText(text(R.string.sign_in))
        button[1].assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.office_address)).performTextReplacement("http://example.com")
        compose.onNodeWithText(text(R.string.bad_address)).assertExists()
        compose.onNodeWithText(text(R.string.office_address)).performTextReplacement("192.168.1.5:8080")
        compose.onNodeWithText(text(R.string.code)).performScrollTo().performTextReplacement("kq7m-3wtx")
        button[1].assertIsEnabled()
        picture("sign-in")
    }

    @Test
    fun todayWithoutInternet() {
        show { TodayContent(offline, today, zone, {}, {}, {}, {}) }
        compose.onNodeWithText(text(R.string.waits_for_network)).assertExists()
        picture("today-offline")
    }

    @Test
    fun todayAllSent() {
        val visits = listOf(row(Work(), home.copy(id = "late", at = home.at - 86_400_000L)), row(Work()), rows[2])
        show { TodayContent(TodayState(account, visits), today, zone, {}, {}, {}, {}) }
        compose.onNodeWithText(text(R.string.late)).assertExists()
        picture("today-sent")
    }

    @Test
    fun todaySignedOut() {
        var code = 0
        show { TodayContent(offline.copy(account = account.copy(server = "https://x.example", problem = Problem.SIGNED_OUT), online = true), today, zone, {}, {}, {}, { code++ }) }
        compose.onNodeWithText(text(R.string.new_code), substring = true).performClick()
        assertEquals(1, code)
        picture("today-signed-out")
    }

    @Test
    fun visitNew() {
        val steps = mutableListOf<String>()
        show { VisitContent(VisitScreenState(row(Work()), last = demo.past()[0]), zone, VisitActions(leave = { steps += "leave" }, start = { steps += "start" })) }
        picture("visit-new")
        compose.onNodeWithText(text(R.string.on_my_way)).performClick()
        compose.onNodeWithText(text(R.string.start_now)).performClick()
        assertEquals(listOf("leave", "start"), steps)
    }

    @Test
    fun visitWorking() {
        var work = working
        show { VisitContent(VisitScreenState(row(working), Unsent(text = true, photos = 2), demo.past()[0]), zone, VisitActions(edit = { work = it(work) })) }
        picture("visit-working")
        val filters = home.job.checks.last().words[language]
        compose.onNodeWithContentDescription("$filters: ${CheckAnswer.OK.words[language]}").performScrollTo().performClick()
        assertEquals(CheckAnswer.OK, work.checks["cooling"])
        picture("visit-checks")
        compose.onNodeWithText(text(R.string.take_after)).performScrollTo()
        picture("visit-photos")
        compose.onNodeWithText(text(R.string.labour)).performScrollTo().performTextReplacement("٣٥٠")
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(Money(35_000), work.labour)
        picture("visit-parts")
        compose.onNodeWithText(text(R.string.add_part)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.part_price)).performScrollTo().performTextReplacement("12.5.")
        compose.onNodeWithText(text(R.string.add)).assertIsNotEnabled()
        picture("visit-new-part")
        compose.onNodeWithText(text(R.string.notes_label)).performScrollTo()
        picture("visit-notes")
    }

    @Test
    fun visitStopped() {
        val stopped = working.copy(state = VisitState.STOPPED, reason = StopReason.NEEDS_PART, reasonNote = words("كباستور 35", "35 µF capacitor"))
        show { VisitContent(VisitScreenState(row(stopped), last = null), zone, VisitActions()) }
        compose.onNodeWithText(text(R.string.go_on)).assertExists()
        picture("visit-stopped")
    }

    @Test
    fun stopping() {
        var saved: Pair<StopReason, String>? = null
        show { VisitContent(VisitScreenState(row(Work())), zone, VisitActions(stop = { reason, note -> saved = reason to note })) }
        compose.onNodeWithText(text(R.string.cannot_do)).performClick()
        compose.onNodeWithText(text(R.string.stop_save)).assertIsNotEnabled()
        compose.onNodeWithText(StopReason.NOBODY.words[language]).performClick()
        picture("visit-stopping")
        compose.onNodeWithText(text(R.string.stop_save)).performClick()
        assertEquals(StopReason.NOBODY to "", saved)
    }

    @Test
    fun sign() {
        var finished: Money? = null
        val drawing = Drawing()
        show { SignContent(row(working), drawing, {}) { collected, _, bitmap, _ -> finished = collected; checkNotNull(bitmap) } }
        val button = compose.onNodeWithText(text(R.string.sign_done))
        button.assertIsNotEnabled()
        picture("sign-start")
        compose.onNodeWithText(text(R.string.paid_all)).performScrollTo().performClick()
        compose.onNodeWithTag("signature").performScrollTo().performTouchInput { swipe(centerLeft, centerRight, 300) }
        assertTrue(drawing.enough)
        drawing.lines.clear()
        drawing.lines.addAll(drawing().lines)
        compose.waitForIdle()
        picture("sign")
        button.performClick()
        assertEquals(working.total, finished)
    }

    @Test
    fun nobodySigns() {
        var why = ""
        show { SignContent(row(working), Drawing(), {}) { _, _, bitmap, text -> assertEquals(null, bitmap); why = text } }
        compose.onNodeWithText(text(R.string.will_not_sign)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.why_unsigned)).performScrollTo().performTextReplacement(words("العميل خرج", "The customer left"))
        picture("sign-nobody")
        compose.onNodeWithText(text(R.string.sign_done)).performClick()
        assertEquals(words("العميل خرج", "The customer left"), why)
    }

    @Test
    fun report() {
        val report = buildReport(demo.company, demo.technician.name, home, done, language, zone)
        val pages = ReportPages(context, report, ::photo)
        val bitmaps = List(pages.count) { pages.bitmap(it, 1190) }
        bitmaps.forEachIndexed { index, bitmap -> save("report-page-${index + 1}", bitmap) }
        show { ReportContent(ReportState(home.number, language, bitmaps, Unsent(text = true, photos = 2, signature = true)), {}, {}, {}) }
        compose.onNodeWithText(text(R.string.send_report)).assertIsEnabled()
        picture("report")
    }

    @Test
    fun reportOfAStoppedVisit() {
        val stopped = Work(VisitState.STOPPED, endedAt = home.at, reason = StopReason.NOBODY, reasonNote = words("التليفون مقفول", "The phone is off"))
        val pages = ReportPages(context, buildReport(demo.company, demo.technician.name, home, stopped, language, zone), ::photo)
        assertEquals(1, pages.count)
        save("report-stopped", pages.bitmap(0, 1190))
    }

    @Test
    fun aLongReportGoesOnToMorePages() {
        val long = done.copy(parts = (1..30).map { Part("$it", words("قطعة رقم $it باسم طويل شوية عشان السطر يكمل", "Part $it with a rather long name so that the line goes on"), Quantity.ONE, Money(1_000)) })
        val pages = ReportPages(context, buildReport(demo.company, demo.technician.name, home, long, language, zone), ::photo)
        assertTrue(pages.count >= 3)
        save("report-long-2", pages.bitmap(1, 1190))
    }

    @Test
    fun history() {
        show { HistoryContent(demo.past().take(2), zone, {}) }
        compose.onNode(hasText(demo.past()[0].work.notes)).assertExists()
        picture("history")
    }

    @Test
    fun unsent() {
        show { UnsentContent(offline, {}, {}, {}) }
        compose.onNodeWithText(text(R.string.safe_no_network)).assertExists()
        picture("unsent")
    }

    @Test
    fun settings() {
        var left = 0
        val state = offline.copy(account = account.copy(server = "http://192.168.1.5:8080"))
        show { SettingsContent(state, "1.0.0", {}, {}, { left++ }) }
        compose.onNodeWithText(text(R.string.sign_out_lost)).performScrollTo().assertExists()
        picture("settings")
        compose.onAllNodesWithText(text(R.string.sign_out)).let { it[1].performScrollTo().performClick() }
        assertEquals("asks once more", 0, left)
        compose.onNodeWithText(text(R.string.sign_out_sure)).performScrollTo().performClick()
        assertEquals(1, left)
    }

    private companion object {
        val SIGNATURE = "5".repeat(64)
    }
}
