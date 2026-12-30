package io.github.abdelrahmanzaher74.karbona.data

import androidx.room.withTransaction
import io.github.abdelrahmanzaher74.karbona.core.Change
import io.github.abdelrahmanzaher74.karbona.core.FileToSend
import io.github.abdelrahmanzaher74.karbona.core.Money
import io.github.abdelrahmanzaher74.karbona.core.Photo
import io.github.abdelrahmanzaher74.karbona.core.PhotoKind
import io.github.abdelrahmanzaher74.karbona.core.PhoneStore
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.Signature
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.edit
import io.github.abdelrahmanzaher74.karbona.core.finish
import io.github.abdelrahmanzaher74.karbona.core.merge
import io.github.abdelrahmanzaher74.karbona.core.takenBack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What the office does not have yet. */
data class Unsent(val text: Boolean = false, val photos: Int = 0, val signature: Boolean = false, val refused: Boolean = false)

private class NewFile(val name: String, val signature: Boolean)

/** Everything the technician writes is saved here first, together with a line in the outbox. The network comes later. */
@Singleton
class PhoneData @Inject constructor(
    private val database: KarbonaDatabase,
    private val dao: KarbonaDao,
    private val photos: PhotoFiles,
    private val clock: Clock,
) : PhoneStore {
    val account = dao.watchAccount()
    val visits = dao.watchVisits()

    /** For each visit: what is still only on this phone. */
    val unsent: Flow<Map<String, Unsent>> = combine(dao.watchOutbox(), dao.watchWaitingFiles()) { changes, files ->
        (changes.map { it.visit } + files.map { it.visit }).distinct().associateWith { visit ->
            Unsent(
                text = changes.any { it.visit == visit && !it.refused },
                photos = files.count { it.visit == visit && !it.signature },
                signature = files.any { it.visit == visit && it.signature },
                refused = changes.any { it.visit == visit && it.refused },
            )
        }
    }

    fun visit(id: String) = dao.watchVisit(id)
    fun visitsOf(customer: String) = dao.watchVisitsOf(customer)
    fun past(customer: String) = dao.watchPast(customer)
    suspend fun accountNow() = dao.account()

    /** Returns false when nothing changed, for example after a second tap on the same button. */
    suspend fun change(visit: String, change: Work.(now: Long) -> Work): Boolean = database.withTransaction { changeRow(visit, null, change) }

    /** False when nothing was added, for example because this visit already has the same picture. */
    suspend fun addPhoto(visit: String, kind: PhotoKind, name: String): Boolean = database.withTransaction {
        changeRow(visit, NewFile(name, signature = false)) { now -> edit { if (name in files) this else copy(photos = photos + Photo(name, kind, now)) } }
    }

    /** The signature, the money and the end of the visit are saved together or not at all. */
    suspend fun finish(visit: String, collected: Money, signer: String, signature: String?, unsigned: String): Boolean = database.withTransaction {
        changeRow(visit, signature?.let { NewFile(it, signature = true) }) { now ->
            edit { copy(collected = collected) }.finish(signature?.let { Signature(signer.trim(), it) }, unsigned, now)
        }
    }

    suspend fun removePhoto(visit: String, name: String) {
        val unused = database.withTransaction {
            val changed = changeRow(visit, null) { edit { copy(photos = photos.filterNot { it.file == name }) } }
            // Another visit may have the same picture from the gallery
            (changed && dao.visitsWithFile(name) == 0).also { if (it) dao.deleteFile(name) }
        }
        if (unused) photos.file(name).delete()
    }

    private suspend fun changeRow(visit: String, newFile: NewFile?, change: Work.(now: Long) -> Work): Boolean {
        val row = dao.visit(visit) ?: return false
        val now = clock.millis()
        val work = row.work.change(now)
        if (work == row.work) return false
        val revision = row.revision + 1
        newFile?.let { dao.add(FileRow(it.name, visit, it.signature, now)) }
        dao.save(row.copy(work = work, revision = revision))
        // The new change holds everything the older one had
        dao.dropOlder(visit)
        dao.add(OutboxRow(UUID.randomUUID().toString(), visit, revision, work, now))
        return true
    }

    // ---- Signing in and out

    /** False when someone else's work is still waiting on this phone. Then nothing changes, because their work would be lost. */
    suspend fun start(account: Account, first: SyncAnswer? = null): Boolean {
        val started = database.withTransaction {
            val now = dao.account()
            if (now != null && !now.demo && now.server == account.server && now.technician.id == account.technician.id) {
                // The same technician again, with a new code. Unsent work is still here and can go now
                dao.save(account)
                true
            } else if (now != null && !now.demo && dao.unsentLines() > 0) {
                false
            } else {
                clearRows()
                dao.save(account)
                true
            }
        }
        if (started) first?.let { save(it) }
        return started
    }

    /** Forgets everything. The screen asks first when something was not sent. */
    suspend fun leave() {
        database.withTransaction { clearRows() }
        photos.deleteAll()
    }

    private fun clearRows() = listOf("account", "visits", "outbox", "files", "past").forEach { database.openHelper.writableDatabase.execSQL("DELETE FROM $it") }

    suspend fun remember(problem: Problem?) = database.withTransaction {
        dao.account()?.let { dao.save(it.copy(problem = problem, sentAt = if (problem == null) clock.millis() else it.sentAt)) }
    }

    // ---- What Sync needs

    override suspend fun cursor() = dao.account()?.cursor ?: 0

    override suspend fun waitingChanges(limit: Int) = dao.waitingChanges(limit).map { Change(it.id, it.visit, it.revision, it.work) }

    override suspend fun save(answer: SyncAnswer) = database.withTransaction {
        val account = dao.account() ?: return@withTransaction
        dao.deleteChanges(answer.accepted)
        dao.refuseChanges(answer.refused)
        for (update in answer.visits) {
            val local = dao.visit(update.visit.id)?.local()
            dao.save(VisitRow(merge(local, update, waiting = dao.waitingFor(update.visit.id) > 0)))
        }
        for (id in answer.removed) {
            val local = dao.visit(id)?.local() ?: continue
            takenBack(local)?.let { dao.save(VisitRow(it)) } ?: dao.deleteVisit(id)
        }
        dao.savePast(answer.past.map { PastRow("${it.visit.id} ${it.technician}", it.visit.customer.id, it.visit.at, it) })
        dao.save(account.copy(cursor = answer.cursor, company = answer.company ?: account.company))
    }

    override suspend fun nextFile(except: Set<String>): FileToSend? {
        while (true) {
            val row = dao.nextFile(except) ?: return null
            val file = photos.file(row.name)
            if (file.exists()) return FileToSend(row.name, file)
            dao.deleteFile(row.name) // should not happen, and must not block the photos behind it
        }
    }

    override suspend fun fileSent(name: String) = dao.fileSent(name)
}

/** Late first, then today, then the coming days. Finished work of older days is only in the history. */
class Days(val late: List<VisitRow>, val today: List<VisitRow>, val coming: List<VisitRow>)

fun List<VisitRow>.byDay(startOfToday: Long, startOfTomorrow: Long) = Days(
    late = filter { it.at < startOfToday && it.work.state != VisitState.DONE },
    today = filter { it.at in startOfToday..<startOfTomorrow },
    coming = filter { it.at >= startOfTomorrow },
)
