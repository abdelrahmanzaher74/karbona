package io.github.abdelrahmanzaher74.karbona

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.abdelrahmanzaher74.karbona.core.CheckAnswer
import io.github.abdelrahmanzaher74.karbona.core.JobType
import io.github.abdelrahmanzaher74.karbona.core.Money
import io.github.abdelrahmanzaher74.karbona.core.PhotoKind
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.Sync
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.edit
import io.github.abdelrahmanzaher74.karbona.core.leave
import io.github.abdelrahmanzaher74.karbona.core.start
import io.github.abdelrahmanzaher74.karbona.data.Account
import io.github.abdelrahmanzaher74.karbona.data.HttpOffice
import io.github.abdelrahmanzaher74.karbona.data.KarbonaDatabase
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import io.github.abdelrahmanzaher74.karbona.data.PhotoFiles
import io.github.abdelrahmanzaher74.karbona.data.SignInResult
import io.github.abdelrahmanzaher74.karbona.data.Unsent
import io.github.abdelrahmanzaher74.karbona.di.officeClient
import io.github.abdelrahmanzaher74.karbona.office.Office
import io.github.abdelrahmanzaher74.karbona.office.Server
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.concurrent.CountDownLatch
import kotlin.random.Random

/** The phone's real database and the office's real server, with a connection that breaks where it hurts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class SendingTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var office: Office
    private lateinit var server: Server
    private lateinit var database: KarbonaDatabase
    private lateinit var data: PhoneData
    private lateinit var visit: String
    private lateinit var technician: String
    private val photos = PhotoFiles(context)

    /** What the connection does to an answer, after the office has already done its part. */
    private var onAnswer: () -> Unit = {}

    /** A network that answers a photo with its own page and never passes it on. */
    private var hotel = false
    private val client = officeClient().newBuilder().addInterceptor(Interceptor { chain ->
        if (hotel && chain.request().method == "PUT") {
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("<html>Welcome</html>".toResponseBody()).build()
        } else {
            chain.proceed(chain.request()).also { onAnswer() }
        }
    }).build()

    @Before
    fun open() = runBlocking {
        office = Office(folder.root)
        server = Server(office, 0).start()
        technician = office.addTechnician("ياسر").id
        val customer = office.addCustomer("سامح فؤاد", "0199 555 0111", "مصر الجديدة")
        visit = office.addVisit(customer.id, null, JobType.AC_SERVICE, System.currentTimeMillis(), "بيبرد ضعيف", technician)
        openPhone()
        signIn(technician)
        assertNull(send())
    }

    @After
    fun close() {
        database.close()
        server.close()
        office.close()
    }

    private fun openPhone() {
        database = Room.databaseBuilder(context, KarbonaDatabase::class.java, "test.db").build()
        data = PhoneData(database, database.dao(), photos, Clock.systemUTC())
    }

    private fun link(token: String) = HttpOffice(client, "http://localhost:${server.port}", token)

    private suspend fun signIn(technician: String): Boolean {
        val result = link("").signIn(office.newCode(technician)!!) as SignInResult.Open
        return data.start(Account(result.answer.technician, result.answer.company, "http://localhost:${server.port}", result.answer.token))
    }

    private suspend fun send(): Problem? = Sync(data, link(data.accountNow()!!.token)).run()
    private suspend fun row(id: String = visit) = data.visit(id).first()
    private suspend fun unsent() = data.unsent.first()

    private fun picture(color: Int): Uri {
        val file = File(folder.newFolder(), "photo.jpg")
        file.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private suspend fun workAndFinish() {
        data.change(visit) { leave(it) }
        data.change(visit) { start(it) }
        data.change(visit) { edit { copy(checks = mapOf("gas" to CheckAnswer.OK), labour = Money(30_000)) } }
        assertTrue(data.addPhoto(visit, PhotoKind.BEFORE, photos.keep(picture(Color.RED))!!))
        assertTrue(data.addPhoto(visit, PhotoKind.AFTER, photos.keep(picture(Color.GREEN))!!))
        val signature = photos.keepSignature(Bitmap.createBitmap(90, 45, Bitmap.Config.ARGB_8888))
        assertTrue(data.finish(visit, Money(30_000), "سامح فؤاد", signature, ""))
    }

    private fun assertOneFullReport() {
        val report = office.works(visit).single().work
        assertEquals(VisitState.DONE, report.state)
        assertEquals(Money(30_000), report.collected)
        assertEquals(3, report.files.size)
        report.files.forEach { assertNotNull("$it is at the office", office.file(it)) }
    }

    @Test
    fun aWholeVisitWithoutInternetArrivesLater() = runBlocking {
        workAndFinish()
        assertEquals(mapOf(visit to Unsent(text = true, photos = 2, signature = true)), unsent())
        assertTrue(office.works(visit).isEmpty())

        assertNull(send())
        assertOneFullReport()
        assertTrue(unsent().isEmpty())
        assertEquals("the phone keeps it too", VisitState.DONE, row()!!.work.state)
    }

    @Test
    fun theConnectionIsCutBeforeEveryAnswer() = runBlocking {
        workAndFinish()
        onAnswer = { throw IOException("cut") }
        repeat(3) { assertEquals(Problem.NO_ANSWER, send()) }
        assertEquals("nothing left the outbox without an answer", Unsent(text = true, photos = 2, signature = true), unsent()[visit])
        assertEquals("but the office already has it, once", 1, office.works(visit).size)

        // From here about half of the answers are lost
        val luck = Random(3)
        onAnswer = { if (luck.nextBoolean()) throw IOException("cut") }
        var runs = 0
        while (send() != null) assertTrue("it ends", ++runs < 40)
        assertOneFullReport()
        assertTrue(unsent().isEmpty())
    }

    @Test
    fun theAppIsKilledInTheMiddleOfSending() = runBlocking {
        workAndFinish()
        val officeHasIt = CompletableDeferred<Unit>()
        val never = CountDownLatch(1)
        onAnswer = { officeHasIt.complete(Unit); never.await() }
        val sending = launch(Dispatchers.IO) { send() }
        officeHasIt.await()
        // The office has saved the change and the phone does not know it. Now everything in memory is gone
        database.close()
        sending.cancel()
        never.countDown()
        sending.cancelAndJoin()

        onAnswer = {}
        openPhone()
        assertEquals("still in the outbox after the restart", true, unsent()[visit]?.text)
        assertNull(send())
        assertOneFullReport()
        assertTrue(unsent().isEmpty())
    }

    @Test
    fun theOfficeIsDownForADay() = runBlocking {
        val port = server.port
        server.close()
        workAndFinish()
        repeat(10) { assertEquals(Problem.NO_ANSWER, send()) }
        server = Server(office, port).start()
        assertNull(send())
        assertOneFullReport()
    }

    @Test
    fun aPageOfTheNetworkIsNotTheOffice() = runBlocking {
        workAndFinish()
        hotel = true
        assertEquals(Problem.OFFICE_ERROR, send())
        assertEquals(Unsent(photos = 2, signature = true), unsent()[visit])
        hotel = false
        assertNull(send())
        assertOneFullReport()
    }

    @Test
    fun aNewPhoneGetsTheVisitWithTheWork() = runBlocking {
        workAndFinish()
        send()
        data.leave()
        assertNull(row())
        assertTrue(signIn(technician))
        assertNull(send())
        assertEquals(VisitState.DONE, row()!!.work.state)
        assertTrue("nothing to send back", unsent().isEmpty())
    }

    @Test
    fun aSignedOutPhoneKeepsItsWorkUntilTheNextCode() = runBlocking {
        workAndFinish()
        office.signOut(technician)
        assertEquals(Problem.SIGNED_OUT, send())
        assertTrue(unsent().isNotEmpty())

        val other = office.addTechnician("محمود").id
        assertFalse("someone else cannot take the phone over", signIn(other))
        assertTrue(unsent().isNotEmpty())
        assertEquals(VisitState.DONE, row()!!.work.state)

        assertTrue(signIn(technician))
        assertNull(send())
        assertOneFullReport()
    }

    @Test
    fun aVisitGivenToSomeoneElseLeavesOnlyWhenItWasNotTouched() = runBlocking {
        val other = office.addTechnician("محمود").id
        val second = office.addVisit(office.customers().single().id, null, JobType.OTHER, System.currentTimeMillis(), "", technician)
        send()
        assertNotNull(row(second))
        data.change(visit) { start(it) }
        office.changeVisit(visit, System.currentTimeMillis(), "", other)
        office.changeVisit(second, System.currentTimeMillis(), "", other)
        assertNull(send())
        assertNull(row(second))
        assertFalse("the visit came back to who worked on it", row()!!.away)
        assertEquals(technician, office.visit(visit)!!.technician.id)
    }

    @Test
    fun aRemovedPhotoIsNotSent() = runBlocking {
        data.change(visit) { start(it) }
        val name = photos.keep(picture(Color.BLUE))!!
        data.addPhoto(visit, PhotoKind.BEFORE, name)
        data.removePhoto(visit, name)
        assertEquals(0, unsent()[visit]!!.photos)
        assertNull(send())
        assertNull(office.file(name))
        assertFalse(photos.file(name).exists())
    }

    @Test
    fun theSamePictureInTwoVisits() = runBlocking {
        val second = office.addVisit(row()!!.customer, null, JobType.OTHER, System.currentTimeMillis(), "", technician)
        assertNull(send())
        val name = photos.keep(picture(Color.BLUE))!!
        for (id in listOf(visit, second)) {
            data.change(id) { start(it) }
            assertTrue(data.addPhoto(id, PhotoKind.BEFORE, photos.keep(picture(Color.BLUE))!!))
            assertFalse("only once in a visit", data.addPhoto(id, PhotoKind.AFTER, name))
        }
        data.removePhoto(second, name)
        assertTrue("the first visit still needs it", photos.file(name).exists())
        assertNull(send())
        assertNotNull(office.file(name))
        data.removePhoto(visit, name)
        assertFalse(photos.file(name).exists())
    }

    @Test
    fun aPhotoIsMadeSmallAndLosesItsPlace() = runBlocking {
        val large = File(folder.newFolder(), "large.jpg")
        large.outputStream().use { Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        androidx.exifinterface.media.ExifInterface(large).apply { setLatLong(30.05, 31.25); setAttribute("Orientation", "6"); saveAttributes() }
        val kept = photos.file(photos.keep(Uri.fromFile(large))!!)
        val exif = androidx.exifinterface.media.ExifInterface(kept)
        assertNull(exif.latLong)
        val size = android.graphics.BitmapFactory.decodeFile(kept.path)
        assertTrue("turned upright and at most 1600: ${size.width} x ${size.height}", size.height in 1500..1600 && size.width < size.height)
        assertNull("a broken picture is not kept", photos.keep(Uri.fromFile(folder.newFile("empty.jpg"))))
    }
}
