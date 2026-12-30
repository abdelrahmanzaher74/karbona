package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.serialization.Serializable

@Serializable
data class Company(val name: String, val phone: String = "", val address: String = "")

@Serializable
data class Technician(val id: String, val name: String)

@Serializable
data class Customer(val id: String, val name: String, val phone: String = "", val address: String = "")

@Serializable
data class Device(val id: String, val name: String, val place: String = "", val serial: String = "")

/** The part of a visit that the office writes. The phone only reads it. */
@Serializable
data class Visit(
    val id: String,
    val number: Int,
    val customer: Customer,
    val device: Device? = null,
    val job: JobType = JobType.OTHER,
    /** When the customer expects the technician, in milliseconds. */
    val at: Long,
    val note: String = "",
)

@Serializable
enum class VisitState(val words: Words) {
    NEW(Words("جديدة", "New")),
    ON_THE_WAY(Words("في الطريق", "On the way")),
    WORKING(Words("شغال فيها", "Working")),
    DONE(Words("خلصت", "Done")),
    STOPPED(Words("ماكملتش", "Not finished")),
}

@Serializable
enum class StopReason(val words: Words) {
    NOBODY(Words("العميل مش موجود", "Nobody was there")),
    NEEDS_PART(Words("محتاجة قطعة غيار", "Needs a part")),
    POSTPONED(Words("العميل أجّل", "The customer postponed")),
    PRICE(Words("العميل رفض السعر", "The customer refused the price")),
    OTHER(Words("سبب تاني", "Another reason")),
}

@Serializable
enum class CheckAnswer(val words: Words) {
    OK(Words("تمام", "OK")),
    PROBLEM(Words("مشكلة", "Problem")),
}

@Serializable
enum class PhotoKind(val words: Words) {
    BEFORE(Words("قبل الشغل", "Before")),
    AFTER(Words("بعد الشغل", "After")),
}

/** [file] is the SHA-256 of the picture, which is also its name everywhere. */
@Serializable
data class Photo(val file: String, val kind: PhotoKind, val at: Long)

@Serializable
data class Part(val id: String, val name: String, val quantity: Quantity, val price: Money) {
    val total get() = quantity * price
}

@Serializable
data class Signature(val signer: String, val file: String)

/** The part of a visit that the technician writes. The office only reads it. */
@Serializable
data class Work(
    val state: VisitState = VisitState.NEW,
    val leftAt: Long? = null,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val reason: StopReason? = null,
    val reasonNote: String = "",
    val checks: Map<String, CheckAnswer> = emptyMap(),
    val readings: Map<String, String> = emptyMap(),
    val notes: String = "",
    val photos: List<Photo> = emptyList(),
    val parts: List<Part> = emptyList(),
    val labour: Money = Money.ZERO,
    val collected: Money = Money.ZERO,
    val signature: Signature? = null,
    /** Why nobody signed. Only when there is no [signature]. */
    val unsigned: String = "",
) {
    val partsTotal get() = parts.fold(Money.ZERO) { sum, part -> sum + part.total }
    val total get() = partsTotal + labour
    val left get() = total - collected

    /** True once there is work here that must not be lost, whatever the office changes. */
    val begun get() = state == VisitState.WORKING || state == VisitState.DONE || state == VisitState.STOPPED
    val over get() = state == VisitState.DONE || state == VisitState.STOPPED

    val files get() = photos.map { it.file } + listOfNotNull(signature?.file)
}

/** What a technician can do with a visit, and when. A signed report never changes, so nothing leads out of DONE. */
enum class Step(vararg val from: VisitState) {
    LEAVE(VisitState.NEW),
    START(VisitState.NEW, VisitState.ON_THE_WAY, VisitState.STOPPED),
    STOP(VisitState.NEW, VisitState.ON_THE_WAY, VisitState.WORKING),
    FINISH(VisitState.WORKING),
}

fun Work.can(step: Step) = state in step.from

private fun Work.after(step: Step, change: Work.() -> Work) = if (can(step)) change() else this

fun Work.leave(now: Long) = after(Step.LEAVE) { copy(state = VisitState.ON_THE_WAY, leftAt = now) }

fun Work.start(now: Long) = after(Step.START) {
    copy(state = VisitState.WORKING, startedAt = startedAt ?: now, endedAt = null, reason = null, reasonNote = "")
}

fun Work.stop(why: StopReason, note: String, now: Long) = after(Step.STOP) {
    copy(state = VisitState.STOPPED, reason = why, reasonNote = note.trim(), endedAt = now)
}

/** Needs a signature, or the reason why there is none. */
fun Work.finish(signature: Signature?, unsigned: String, now: Long): Work {
    if (signature == null && unsigned.isBlank()) return this
    return after(Step.FINISH) {
        copy(state = VisitState.DONE, endedAt = now, signature = signature, unsigned = if (signature == null) unsigned.trim() else "")
    }
}

/** Changes what was written during the work. Outside of it, nothing happens. */
fun Work.edit(change: Work.() -> Work) = if (state == VisitState.WORKING) change() else this

/** What the technician may have forgotten. It is said before the customer signs, but does not stop anyone. */
enum class Forgotten { CHECKS, BEFORE_PHOTO, AFTER_PHOTO, PRICE }

fun Work.forgotten(job: JobType): List<Forgotten> = buildList {
    if (job.checks.any { it.id !in checks }) add(Forgotten.CHECKS)
    if (photos.none { it.kind == PhotoKind.BEFORE }) add(Forgotten.BEFORE_PHOTO)
    if (photos.none { it.kind == PhotoKind.AFTER }) add(Forgotten.AFTER_PHOTO)
    if (total == Money.ZERO) add(Forgotten.PRICE)
}
