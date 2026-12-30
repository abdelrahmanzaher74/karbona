package io.github.abdelrahmanzaher74.karbona

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.content.IntentCompat
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** The real app on a device, in Arabic, from the first screen to the report. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class WholeAppTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val shared = CopyOnWriteArrayList<Uri>()
    private var taken = 0
    private val arguments = InstrumentationRegistry.getArguments()

    /** The camera app and the share sheet belong to the phone, so the test answers for them. */
    @Before
    fun answerForOtherApps() {
        Intents.init()
        intending(hasAction(MediaStore.ACTION_IMAGE_CAPTURE)).respondWithFunction { intent ->
            val output = IntentCompat.getParcelableExtra(intent, MediaStore.EXTRA_OUTPUT, Uri::class.java)!!
            val photo = Bitmap.createBitmap(3000, 4000, Bitmap.Config.ARGB_8888)
            Canvas(photo).apply { drawColor(Color.rgb(160, 190, 200 + taken++)); drawRect(300f, 1200f, 2700f, 2200f, Paint().apply { color = Color.WHITE }) }
            compose.activity.contentResolver.openOutputStream(output)!!.use { photo.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ActivityResult(Activity.RESULT_OK, null)
        }
        intending(hasAction(Intent.ACTION_CHOOSER)).respondWithFunction { intent ->
            val send = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)!!
            shared += IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
            ActivityResult(Activity.RESULT_OK, null)
        }
    }

    @After
    fun leave() {
        Intents.release()
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 30_000)
    private fun tap(text: String) = compose.onAllNodesWithText(text).onFirst().performClick()
    private fun field(label: String) = compose.onNode(hasText(label) and hasSetTextAction())

    private fun doTheVisit() {
        waitFor("أنا في الطريق")
        tap("أنا في الطريق")
        waitFor("وصلت، نبدأ الشغل")
        tap("وصلت، نبدأ الشغل")
        waitFor("خطوات الشغل")
        for (step in listOf("غسيل الفلاتر", "تسليك الصرف")) {
            compose.onNodeWithContentDescription("$step: تمام").performScrollTo().performClick()
        }
        compose.onNodeWithText("صوّر قبل الشغل").performScrollTo().performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("قبل الشغل 1") }
        compose.onNodeWithText("صوّر بعد الشغل").performScrollTo().performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("بعد الشغل 1") }
        field("ضغط الفريون").performScrollTo().performTextReplacement("68")
        field("أجرة الشغل").performScrollTo().performTextReplacement("٣٠٠")
        field("للعميل والمكتب").performScrollTo().performTextReplacement("الفلاتر كانت مسدودة")

        tap("خلصت، العميل يمضي")
        waitFor("اتدفع كله")
        compose.onNodeWithText("اتدفع كله").performScrollTo().performClick()
        compose.onNode(hasTestTag("signature")).performScrollTo().performTouchInput { swipe(centerLeft, centerRight, 400) }
        tap("احفظ وخلّص الزيارة")
        waitFor("ابعت التقرير للعميل")
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithContentDescription(text: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aDemoVisitUntilThePdfIsShared() {
        waitFor("افتح الشركة التجريبية")
        tap("افتح الشركة التجريبية")
        waitFor("أ. سامح فؤاد")
        tap("أ. سامح فؤاد")
        waitFor("محمود السيد") // who was here last time
        doTheVisit()

        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("صفحة 1 من 1 في التقرير") || compose.onAllNodesWithContentDescription("صفحة 1 من 2 في التقرير") }
        tap("ابعت التقرير للعميل")
        compose.waitUntil(30_000) { shared.isNotEmpty() }
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "report.pdf")
        compose.activity.contentResolver.openInputStream(shared.single())!!.use { input -> file.outputStream().use(input::copyTo) }
        assertTrue("small enough to send: ${file.length()}", file.length() in 10_000..5_000_000)
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            assertTrue(pdf.pageCount in 1..2)
            keep(pdf)
        }
        keep(file)

        compose.onNodeWithContentDescription("رجوع").performClick()
        compose.onNodeWithContentDescription("رجوع").performClick()
        waitFor("كله وصل المكتب")
        compose.onNodeWithContentDescription("الإعدادات").performClick()
        waitFor("اقفل التجربة")
        compose.onAllNodesWithText("اقفل التجربة")[1].performScrollTo().performClick()
        waitFor("افتح الشركة التجريبية")
    }

    /** Needs the office on the computer that runs the emulator. Start the test with -e officeCode <code>. */
    @Test
    fun aRealOfficeGetsTheReport() {
        val code = arguments.getString("officeCode")
        assumeTrue(code != null)
        waitFor("معايا كود من المكتب")
        tap("معايا كود من المكتب")
        field("عنوان المكتب").performTextReplacement("10.0.2.2:8080")
        field("الكود").performTextReplacement(code!!)
        compose.onAllNodesWithText("دخول")[1].performClick()
        waitFor("أ. سامح فؤاد")
        tap("أ. سامح فؤاد")
        doTheVisit()
        compose.onNodeWithContentDescription("رجوع").performClick()
        compose.onNodeWithContentDescription("رجوع").performClick()
        waitFor("كله وصل المكتب")

        compose.onNodeWithContentDescription("الإعدادات").performClick()
        compose.onAllNodesWithText("خروج")[1].performScrollTo().performClick()
        compose.onNodeWithText("أيوه، خروج ومسح").performScrollTo().performClick()
        waitFor("افتح الشركة التجريبية")
        assertEquals(0, shared.size)
    }

    /** Gradle brings what is in this folder back to the computer, so a person can look at the PDF. */
    private fun output(name: String) = arguments.getString("additionalTestOutputDir")?.let { File(it).apply { mkdirs() }.resolve(name) }

    private fun keep(file: File) {
        output("report.pdf")?.let { file.copyTo(it, overwrite = true) }
    }

    private fun keep(pdf: PdfRenderer) {
        for (index in 0 until pdf.pageCount) pdf.openPage(index).use { page ->
            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            output("report-page-${index + 1}.png")?.outputStream()?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
