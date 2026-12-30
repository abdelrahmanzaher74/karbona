package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules of sending, with a phone and an office that live in memory. The app tests repeat this with real databases. */
class SyncTest {
    private val visit = Visit("v1", 1, Customer("c1", "سامح"), at = 0)

    private class Phone(val visits: MutableMap<String, LocalVisit>) : PhoneStore {
        val outbox = mutableListOf<Change>()
        val files = mutableListOf<String>()
        val refused = mutableListOf<String>()
        var cursor = 0L
        private var made = 0

        fun write(visit: String, change: Work.() -> Work) {
            val before = visits.getValue(visit)
            val after = before.copy(work = before.work.change(), revision = before.revision + 1)
            visits[visit] = after
            outbox.removeAll { it.visit == visit }
            outbox += Change("change-${++made}", visit, after.revision, after.work)
        }

        override suspend fun cursor() = cursor
        override suspend fun waitingChanges(limit: Int) = outbox.take(limit)
        override suspend fun save(answer: SyncAnswer) {
            outbox.removeAll { it.id in answer.accepted || it.id in answer.refused }
            refused += answer.refused
            answer.visits.forEach { update -> visits[update.visit.id] = merge(visits[update.visit.id], update, outbox.any { it.visit == update.visit.id }) }
            answer.removed.forEach { id -> visits[id]?.let { local -> takenBack(local)?.let { visits[id] = it } ?: visits.remove(id) } }
            cursor = answer.cursor
        }
        override suspend fun nextFile(except: Set<String>) = files.firstOrNull { it !in except }?.let { FileToSend(it, File(it)) }
        override suspend fun fileSent(name: String) { files -= name }
    }

    private class Office : OfficeLink {
        val seen = mutableListOf<Change>()
        val files = mutableListOf<String>()
        var updates = emptyList<VisitUpdate>()
        var removed = emptyList<String>()
        var up = true
        var cutBeforeAnswer = false
        var duringSync: () -> Unit = {}

        override suspend fun sync(request: SyncRequest): SyncAnswer {
            if (!up) throw OfficeProblem(Problem.NO_ANSWER)
            request.changes.filter { change -> seen.none { it.id == change.id } }.forEach { seen += it }
            duringSync()
            if (cutBeforeAnswer) throw OfficeProblem(Problem.NO_ANSWER)
            return SyncAnswer(request.changes.map { it.id }, cursor = request.cursor + 1, visits = updates, removed = removed)
        }

        override suspend fun sendFile(file: FileToSend) {
            if (!up) throw OfficeProblem(Problem.NO_ANSWER)
            files += file.name
            if (cutBeforeAnswer) throw OfficeProblem(Problem.NO_ANSWER)
        }
    }

    private val phone = Phone(mutableMapOf("v1" to LocalVisit(visit)))
    private val office = Office()
    private val sync = Sync(phone, office)

    @Test
    fun theAnswerIsLostAndTheSameChangeGoesAgain() = runTest {
        phone.write("v1") { start(1) }
        office.cutBeforeAnswer = true
        repeat(3) { assertEquals(Problem.NO_ANSWER, sync.run()) }
        assertEquals("still waiting on the phone", 1, phone.outbox.size)
        assertEquals("only once at the office", 1, office.seen.size)

        office.cutBeforeAnswer = false
        assertNull(sync.run())
        assertTrue(phone.outbox.isEmpty())
        assertEquals(1, office.seen.size)
    }

    @Test
    fun theOfficeIsDownForADay() = runTest {
        office.up = false
        phone.write("v1") { start(1) }
        repeat(96) { hour ->
            phone.write("v1") { edit { copy(notes = "سطر $hour") } }
            assertEquals(Problem.NO_ANSWER, sync.run())
        }
        phone.files += listOf("a", "b")
        office.up = true
        assertNull(sync.run())
        assertEquals("سطر 95", office.seen.single().work.notes)
        assertEquals(listOf("a", "b"), office.files)
        assertTrue(phone.outbox.isEmpty() && phone.files.isEmpty())
    }

    @Test
    fun oneBadPhotoDoesNotHoldBackTheOthers() = runTest {
        phone.files += listOf("bad", "a", "b")
        val picky = object : OfficeLink by office {
            override suspend fun sendFile(file: FileToSend) = if (file.name == "bad") throw OfficeProblem(Problem.OFFICE_ERROR) else office.sendFile(file)
        }
        repeat(2) { assertEquals(Problem.OFFICE_ERROR, Sync(phone, picky).run()) }
        assertEquals(listOf("a", "b"), office.files)
        assertEquals("it still waits, and the screen still says so", listOf("bad"), phone.files)
    }

    /** The answer is about the old text. It must not take the new text out of the outbox. */
    @Test
    fun writingWhileItIsBeingSent() = runTest {
        phone.write("v1") { start(1) }
        office.updates = listOf(VisitUpdate(visit, 1, Work().start(1)))
        office.duringSync = { office.duringSync = {}; phone.write("v1") { edit { copy(notes = "الجديد") } } }
        assertNull(sync.run())
        assertEquals("الجديد", phone.outbox.single().work.notes)
        assertEquals("الجديد", phone.visits.getValue("v1").work.notes)
        assertNull(sync.run())
        assertEquals(listOf("", "الجديد"), office.seen.map { it.work.notes })
    }

    @Test
    fun sendsMoreThanOneBatch() = runTest {
        repeat(45) { phone.visits["x$it"] = LocalVisit(visit.copy(id = "x$it")); phone.write("x$it") { leave(1) } }
        assertNull(sync.run())
        assertEquals(45, office.seen.size)
        assertTrue(phone.outbox.isEmpty())
    }

    @Test
    fun anOfficeThatSkipsAChangeIsAProblemAndNothingIsLost() = runTest {
        phone.write("v1") { start(1) }
        val silent = object : OfficeLink by office {
            override suspend fun sync(request: SyncRequest) = SyncAnswer(cursor = 9)
        }
        assertEquals(Problem.OFFICE_ERROR, Sync(phone, silent).run())
        assertEquals(1, phone.outbox.size)
        assertEquals(0L, phone.cursor)
    }

    @Test
    fun officeChangesTheTimeWhileTheTechnicianWrites() = runTest {
        phone.write("v1") { start(1) }
        office.updates = listOf(VisitUpdate(visit.copy(at = 500), 0, Work()))
        sync.run()
        val now = phone.visits.getValue("v1")
        assertEquals(500, now.visit.at)
        assertEquals(VisitState.WORKING, now.work.state)
    }

    @Test
    fun aCancelledVisitLeavesThePhoneOnlyWhenNothingIsLost() = runTest {
        phone.visits["v2"] = LocalVisit(visit.copy(id = "v2"), work = Work().leave(1))
        phone.write("v1") { start(1) }
        office.removed = listOf("v1", "v2")
        sync.run()
        assertTrue(phone.visits.getValue("v1").away)
        assertFalse("v2" in phone.visits)
    }

    @Test
    fun aNewPhoneGetsTheWorkThatWasSentBefore() {
        val update = VisitUpdate(visit, 7, Work().start(1))
        assertEquals(LocalVisit(visit, 7, update.work), merge(null, update, waiting = false))
        val older = LocalVisit(visit, 3, Work())
        assertEquals(7, merge(older, update, waiting = false).revision)
        assertEquals("unsent work on this phone wins", 3, merge(older, update, waiting = true).revision)
    }
}
