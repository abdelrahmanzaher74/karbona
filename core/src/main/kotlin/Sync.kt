package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Newer offices and older phones must understand each other, so unknown fields and job types are not an error. */
val karbonaJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = false
}

/**
 * One saved change, waiting to go to the office. The [id] is made on the phone.
 *
 * What is inside a change never changes. If the technician writes more while it is being sent, that is a new change with a
 * new id and a higher [revision], so an answer about the old one can never hide the new one.
 */
@Serializable
data class Change(val id: String, val visit: String, val revision: Int, val work: Work)

@Serializable
data class SyncRequest(val cursor: Long, val changes: List<Change> = emptyList())

@Serializable
data class SyncAnswer(
    /** Changes that are safe at the office. Only these leave the outbox. */
    val accepted: List<String> = emptyList(),
    /** Changes that the office can never accept, for example for a visit it does not have. */
    val refused: List<String> = emptyList(),
    val cursor: Long = 0,
    val visits: List<VisitUpdate> = emptyList(),
    /** Visits that were cancelled or given to someone else. */
    val removed: List<String> = emptyList(),
    val past: List<PastVisit> = emptyList(),
    val company: Company? = null,
)

@Serializable
data class VisitUpdate(val visit: Visit, val revision: Int = 0, val work: Work = Work())

/** What was done for the same customer before, and by whom. */
@Serializable
data class PastVisit(val visit: Visit, val technician: String, val work: Work)

@Serializable
data class SignInRequest(val code: String)

@Serializable
data class SignInAnswer(val token: String, val technician: Technician, val company: Company)

/** What the phone knows about a visit. [away] is set when the office took it back after the work had begun. */
data class LocalVisit(val visit: Visit, val revision: Int = 0, val work: Work = Work(), val away: Boolean = false)

/**
 * The office owns the visit and the technician owns the work, so most changes never meet.
 * The office's copy of the work is used only when it is newer than the phone's, for example on a new phone.
 */
fun merge(local: LocalVisit?, update: VisitUpdate, waiting: Boolean): LocalVisit = when {
    local == null || (!waiting && update.revision > local.revision) -> LocalVisit(update.visit, update.revision, update.work)
    else -> local.copy(visit = update.visit, away = false)
}

/** The office took the visit back. It leaves the phone only if no work would be lost. */
fun takenBack(local: LocalVisit): LocalVisit? = if (local.work.begun) local.copy(away = true) else null

class FileToSend(val name: String, val file: File)

/** The phone's own database. Each function is one transaction. */
interface PhoneStore {
    suspend fun cursor(): Long
    suspend fun waitingChanges(limit: Int): List<Change>

    /** Takes the accepted changes out of the outbox and saves what is new, all or nothing. */
    suspend fun save(answer: SyncAnswer)

    /** The oldest file that the office does not have, leaving out the names in [except]. */
    suspend fun nextFile(except: Set<String> = emptySet()): FileToSend?
    suspend fun fileSent(name: String)
}

/** The way to the office. Every function throws an [OfficeProblem] when it does not work. */
interface OfficeLink {
    suspend fun sync(request: SyncRequest): SyncAnswer

    /** Sending the same file again is fine. */
    suspend fun sendFile(file: FileToSend)
}

enum class Problem { NO_ANSWER, SIGNED_OUT, OFFICE_ERROR }

class OfficeProblem(val problem: Problem, cause: Throwable? = null) : Exception(problem.name, cause)

/**
 * Sends the outbox and brings what is new.
 *
 * It can stop at any line, because the phone died or the network did, and the next run repeats the last step.
 * Repeating is safe: the office ignores a change id it has seen, and a file is stored under its own fingerprint.
 * The text goes before the photos, so the office can read the report on a weak connection.
 * A photo that does not get through waits for the next run and does not hold back the ones behind it.
 */
class Sync(private val store: PhoneStore, private val office: OfficeLink) {
    suspend fun run(): Problem? = try {
        do {
            val changes = store.waitingChanges(BATCH)
            val answer = office.sync(SyncRequest(store.cursor(), changes))
            // An office that says nothing about a change would keep this loop going for ever
            if (changes.any { it.id !in answer.accepted && it.id !in answer.refused }) throw OfficeProblem(Problem.OFFICE_ERROR)
            store.save(answer)
        } while (changes.size == BATCH)
        sendFiles()
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (problem: OfficeProblem) {
        problem.problem
    }

    private suspend fun sendFiles(): Problem? {
        val failed = mutableSetOf<String>()
        var problem: OfficeProblem? = null
        while (true) {
            val file = store.nextFile(failed) ?: return problem?.problem
            try {
                office.sendFile(file)
                store.fileSent(file.name)
            } catch (again: OfficeProblem) {
                // Two failures mean that the network or the office is gone, not that one photo is bad
                if (problem != null || again.problem == Problem.SIGNED_OUT) throw again
                problem = again
                failed += file.name
            }
        }
    }

    companion object {
        const val BATCH = 20
    }
}
