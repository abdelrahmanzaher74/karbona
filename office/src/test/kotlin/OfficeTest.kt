package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.Change
import io.github.abdelrahmanzaher74.karbona.core.JobType
import io.github.abdelrahmanzaher74.karbona.core.Photo
import io.github.abdelrahmanzaher74.karbona.core.PhotoKind
import io.github.abdelrahmanzaher74.karbona.core.StopReason
import io.github.abdelrahmanzaher74.karbona.core.SyncRequest
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.finish
import io.github.abdelrahmanzaher74.karbona.core.leave
import io.github.abdelrahmanzaher74.karbona.core.sha256
import io.github.abdelrahmanzaher74.karbona.core.start
import io.github.abdelrahmanzaher74.karbona.core.stop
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
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class OfficeTest {
    @get:Rule val folder = TemporaryFolder()

    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 30)
    private var now: Clock = Clock.fixed(today.atTime(9, 0).atZone(zone).toInstant(), zone)
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = this@OfficeTest.zone
        override fun withZone(zone: ZoneId) = this
        override fun instant(): Instant = now.instant()
    }
    private lateinit var office: Office
    private lateinit var yasser: String
    private lateinit var mahmoud: String
    private lateinit var visit: String

    @Before
    fun open() {
        office = Office(folder.root, clock)
        yasser = office.addTechnician("ياسر").id
        mahmoud = office.addTechnician("محمود").id
        val customer = office.addCustomer("سامح", "0199 555 0111", "مصر الجديدة")
        val device = office.addDevice(customer.id, "سبليت", "الصالة", "SP-1")
        visit = office.addVisit(customer.id, device.id, JobType.AC_SERVICE, clock.millis(), "", yasser)
    }

    @After fun close() = office.close()

    private val working = Work().start(1)
    private val done = working.finish(null, "خرج", 2)
    private fun send(who: String, vararg changes: Change, cursor: Long = 0) = office.sync(who, SyncRequest(cursor, changes.toList()))
    private fun later(time: Duration) { now = Clock.fixed(now.instant() + time, zone) }

    @Test
    fun theSameBatchTwiceIsOneReport() {
        val batch = arrayOf(Change("a", visit, 1, working), Change("b", visit, 2, done))
        val first = send(yasser, *batch)
        val second = send(yasser, *batch)
        assertEquals(listOf("a", "b"), first.accepted)
        assertEquals(listOf("a", "b"), second.accepted)
        assertEquals("the second one changed nothing", first.cursor, second.cursor)
        assertEquals(done, office.works(visit).single().work)
    }

    @Test
    fun anOlderChangeThatArrivesLateDoesNotWin() {
        send(yasser, Change("b", visit, 2, done))
        assertEquals(listOf("a"), send(yasser, Change("a", visit, 1, working)).accepted)
        assertEquals(done, office.works(visit).single().work)
    }

    @Test
    fun aPhoneHearsOnlyWhatIsNew() {
        val first = send(yasser)
        assertEquals(listOf(visit), first.visits.map { it.visit.id })
        assertTrue(send(yasser, cursor = first.cursor).visits.isEmpty())
        office.changeVisit(visit, clock.millis() + 1, "الدور الرابع", yasser)
        assertEquals("الدور الرابع", send(yasser, cursor = first.cursor).visits.single().visit.note)
        assertTrue("others do not see it", send(mahmoud).visits.isEmpty())
    }

    @Test
    fun aNewPhoneGetsTheWorkBack() {
        send(yasser, Change("a", visit, 7, working))
        val update = send(yasser).visits.single()
        assertEquals(7 to working, update.revision to update.work)
    }

    @Test
    fun givenToSomeoneElseBeforeAnyWork() {
        val cursor = send(yasser).cursor
        office.changeVisit(visit, clock.millis(), "", mahmoud)
        val answer = send(yasser, Change("a", visit, 1, Work().leave(1)), cursor = cursor)
        assertEquals(listOf("a"), answer.accepted)
        assertEquals(listOf(visit), answer.removed)
        assertEquals(mahmoud, office.visit(visit)!!.technician.id)
        assertEquals(listOf(visit), send(mahmoud).visits.map { it.visit.id })
    }

    @Test
    fun workDoneWithoutInternetBringsTheVisitBack() {
        val yassersCursor = send(yasser).cursor
        office.changeVisit(visit, clock.millis(), "", mahmoud)
        val mahmoudsCursor = send(mahmoud).cursor
        val answer = send(yasser, Change("a", visit, 1, done), cursor = yassersCursor)
        assertTrue(answer.removed.isEmpty())
        assertEquals(listOf(visit), answer.visits.map { it.visit.id })
        assertEquals(yasser to Flag.GIVEN_BACK, office.visit(visit)!!.let { it.technician.id to it.flag })
        assertEquals(listOf(visit), send(mahmoud, cursor = mahmoudsCursor).removed)
    }

    @Test
    fun workOnACancelledVisitBringsItBack() {
        office.cancelVisit(visit, true)
        send(yasser, Change("a", visit, 1, done))
        assertEquals(false to Flag.GIVEN_BACK, office.visit(visit)!!.let { it.cancelled to it.flag })
    }

    @Test
    fun twoTechniciansWorkedAndBothReportsStay() {
        office.changeVisit(visit, clock.millis(), "", mahmoud)
        send(mahmoud, Change("m", visit, 1, working))
        send(yasser, Change("y", visit, 1, done))
        assertEquals(mahmoud to Flag.TWO_TECHNICIANS, office.visit(visit)!!.let { it.technician.id to it.flag })
        assertEquals(setOf(yasser, mahmoud), office.works(visit).map { it.technician.id }.toSet())
    }

    @Test
    fun aSignedReportCannotBeChangedByTheOffice() {
        send(yasser, Change("a", visit, 1, done))
        assertFalse(office.changeVisit(visit, 5, "", mahmoud))
        assertFalse(office.cancelVisit(visit, true))
    }

    @Test
    fun nobodyCanWriteOnAVisitThatWasNeverTheirs() {
        val answer = send(mahmoud, Change("a", visit, 1, done), Change("b", "no such visit", 1, done))
        assertEquals(listOf("a", "b"), answer.refused)
        assertTrue(office.works(visit).isEmpty())
    }

    @Test
    fun theNextTechnicianSeesWhatWasDoneLastTime() {
        val stopped = working.copy(notes = "الفريون ناقص", photos = listOf(Photo("f".repeat(64), PhotoKind.BEFORE, 1))).stop(StopReason.NEEDS_PART, "كباستور", 3)
        send(yasser, Change("a", visit, 1, stopped))
        val old = office.visit(visit)!!.visit
        assertTrue("nothing before a visit there", send(mahmoud).past.isEmpty())

        office.addVisit(old.customer.id, old.device!!.id, JobType.AC_SERVICE, clock.millis() + 1, "", mahmoud)
        val answer = send(mahmoud)
        val past = answer.past.single()
        assertEquals("ياسر", past.technician)
        assertEquals("الفريون ناقص" to VisitState.STOPPED, past.work.notes to past.work.state)
        assertEquals(old.device, past.visit.device)
        assertTrue("photos stay at the office", past.work.photos.isEmpty())
        assertTrue("only once", send(mahmoud, cursor = answer.cursor).past.isEmpty())
    }

    @Test
    fun aCodeWorksOnceAndNotForEver() {
        val code = office.newCode(yasser)!!
        val token = office.signIn(code.lowercase())!!.token
        assertEquals(yasser, office.technicianOf(token))
        assertNull("used", office.signIn(code))

        val late = office.newCode(yasser)!!
        later(Duration.ofDays(8))
        assertNull("too old", office.signIn(late))

        val newPhone = office.signIn(office.newCode(yasser)!!)!!.token
        assertNull("the old phone is out", office.technicianOf(token))
        assertEquals(yasser, office.technicianOf(newPhone))
        office.signOut(yasser)
        assertNull(office.technicianOf(newPhone))
    }

    @Test
    fun aFileMustBeWhatItsNameSays() {
        val bytes = ByteArray(300_000) { it.toByte() }
        val name = sha256(bytes)
        assertFalse(office.saveFile(name, bytes.copyOf(299_999).inputStream()))
        assertNull(office.file(name))
        repeat(2) { assertTrue(office.saveFile(name, bytes.inputStream())) }
        assertEquals(300_000L, office.file(name)!!.length())
        assertNull(office.file("../karbona.db"))
        assertEquals("no broken parts are left", 1, folder.root.resolve("files").list()!!.size)
    }

    @Test
    fun everythingIsStillThereAfterARestart() {
        send(yasser, Change("a", visit, 1, done))
        office.close()
        office = Office(folder.root, clock)
        assertEquals(done, office.works(visit).single().work)
        assertNotNull(office.visitsOn(today).single())
    }

    @Test
    fun oldVisitsThatNobodyFinishedAreShown() {
        assertTrue(office.visitsToLookAt(today).isEmpty())
        assertEquals(listOf(visit), office.visitsToLookAt(today.plusDays(1)).map { it.visit.id })
        send(yasser, Change("a", visit, 1, done))
        assertTrue(office.visitsToLookAt(today.plusDays(1)).isEmpty())
    }
}
