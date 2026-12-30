package io.github.abdelrahmanzaher74.karbona.core

import java.time.ZoneId

/** One line of the report: what it is, and its value. */
data class Line(val label: String, val value: String)

/** What the customer gets, before anyone draws it. The phone makes a PDF of it and the office page shows it in the browser. */
data class Report(
    val language: Language,
    val company: Company,
    val title: String,
    val number: String,
    val stamp: String,
    val finished: Boolean,
    val sections: List<Section>,
)

sealed interface Section {
    val title: String

    data class Lines(override val title: String, val lines: List<Line>) : Section
    data class Checks(override val title: String, val rows: List<Row>) : Section {
        data class Row(val text: String, val answer: CheckAnswer?, val answerText: String)
    }
    data class Text(override val title: String, val text: String) : Section
    data class Parts(override val title: String, val columns: List<String>, val rows: List<List<String>>) : Section
    data class Amounts(override val title: String, val lines: List<Line>) : Section
    data class Photos(override val title: String, val files: List<String>) : Section
    data class Sign(override val title: String, val name: String, val file: String?) : Section
}

private object Label {
    val title = Words("تقرير زيارة", "Visit report")
    val visit = Words("الزيارة", "Visit")
    val customer = Words("العميل", "Customer")
    val phone = Words("التليفون", "Phone")
    val address = Words("العنوان", "Address")
    val job = Words("نوع الشغل", "Job")
    val device = Words("الجهاز", "Device")
    val serial = Words("رقم الجهاز", "Serial number")
    val technician = Words("الفني", "Technician")
    val date = Words("التاريخ", "Date")
    val time = Words("الوقت", "Time")
    val until = Words("لحد", "to")
    val why = Words("ليه ماكملتش", "Why it was not finished")
    val checks = Words("اللي اتعمل", "What was done")
    val notChecked = Words("ماتراجعش", "Not checked")
    val readings = Words("القياسات", "Readings")
    val notes = Words("ملاحظات الفني", "Technician's notes")
    val parts = Words("قطع الغيار", "Parts")
    val part = Words("القطعة", "Part")
    val quantity = Words("العدد", "Quantity")
    val price = Words("السعر", "Price")
    val sum = Words("الإجمالي", "Total")
    val account = Words("الحساب", "Payment")
    val labour = Words("أجرة الشغل", "Labour")
    val collected = Words("المدفوع", "Paid")
    val left = Words("الباقي", "Still to pay")
    val signature = Words("إمضا العميل", "Customer's signature")
    val unsigned = Words("من غير إمضا", "Not signed")
}

fun buildReport(company: Company, technician: String, visit: Visit, work: Work, language: Language, zone: ZoneId): Report {
    fun say(words: Words) = words[language]
    fun lines(vararg lines: Pair<Words, String>) = lines.filter { it.second.isNotBlank() }.map { Line(it.first[language], it.second) }

    val from = work.startedAt ?: work.endedAt ?: visit.at
    val to = work.endedAt?.takeIf { work.startedAt != null }
    val sections = buildList {
        add(
            Section.Lines(
                say(Label.visit),
                lines(
                    Label.customer to visit.customer.name,
                    Label.phone to ltr(visit.customer.phone),
                    Label.address to visit.customer.address,
                    Label.job to say(visit.job.words),
                    Label.device to listOfNotNull(visit.device?.name, visit.device?.place).filter(String::isNotBlank).joinToString(if (language == Language.AR) "، " else ", "),
                    Label.serial to ltr(visit.device?.serial.orEmpty()),
                    Label.date to dayText(dayOf(from, zone), language, year = true),
                    Label.time to timeText(from, zone, language) + to?.let { " ${say(Label.until)} ${timeText(it, zone, language)}" }.orEmpty(),
                    Label.technician to technician,
                ),
            ),
        )
        if (work.state == VisitState.STOPPED && work.reason != null) {
            add(Section.Text(say(Label.why), listOf(say(work.reason.words), work.reasonNote).filter(String::isNotBlank).joinToString("\n")))
        }
        if (work.checks.isNotEmpty() || work.state == VisitState.DONE) {
            add(
                Section.Checks(
                    say(Label.checks),
                    visit.job.checks.map { line ->
                        val answer = work.checks[line.id]
                        Section.Checks.Row(say(line.words), answer, answer?.words?.get(language) ?: say(Label.notChecked))
                    },
                ),
            )
        }
        val readings = visit.job.readings.mapNotNull { line ->
            work.readings[line.id]?.takeIf(String::isNotBlank)?.let { Line(say(line.words), ltr("$it ${line.unit}".trim())) }
        }
        if (readings.isNotEmpty()) add(Section.Lines(say(Label.readings), readings))
        if (work.notes.isNotBlank()) add(Section.Text(say(Label.notes), work.notes.trim()))
        for (kind in PhotoKind.entries) {
            val files = work.photos.filter { it.kind == kind }.map { it.file }
            if (files.isNotEmpty()) add(Section.Photos(say(kind.words), files))
        }
        if (work.parts.isNotEmpty()) {
            add(
                Section.Parts(
                    say(Label.parts),
                    listOf(say(Label.part), say(Label.quantity), say(Label.price), say(Label.sum)),
                    work.parts.map { listOf(it.name, it.quantity.number(), it.price.number(), it.total.number()) },
                ),
            )
        }
        if (work.total != Money.ZERO || work.collected != Money.ZERO) {
            add(
                Section.Amounts(
                    say(Label.account),
                    listOfNotNull(
                        (Label.parts to work.partsTotal).takeIf { work.parts.isNotEmpty() },
                        (Label.labour to work.labour).takeIf { work.labour != Money.ZERO },
                        Label.sum to work.total,
                        Label.collected to work.collected,
                        (Label.left to work.left).takeIf { work.left > Money.ZERO },
                    ).map { (label, amount) -> Line(say(label), amount.text(language)) },
                ),
            )
        }
        if (work.signature != null) {
            add(Section.Sign(say(Label.signature), work.signature.signer, work.signature.file))
        } else if (work.unsigned.isNotBlank()) {
            add(Section.Sign(say(Label.signature), "${say(Label.unsigned)}: ${work.unsigned}", null))
        }
    }
    return Report(language, company, say(Label.title), visit.number.toString(), say(work.state.words), work.state == VisitState.DONE, sections)
}
