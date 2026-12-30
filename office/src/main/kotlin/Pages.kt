package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.CheckAnswer
import io.github.abdelrahmanzaher74.karbona.core.Company
import io.github.abdelrahmanzaher74.karbona.core.Customer
import io.github.abdelrahmanzaher74.karbona.core.JobType
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.Line
import io.github.abdelrahmanzaher74.karbona.core.Report
import io.github.abdelrahmanzaher74.karbona.core.Section
import io.github.abdelrahmanzaher74.karbona.core.SignInCode
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.buildReport
import io.github.abdelrahmanzaher74.karbona.core.dayOf
import io.github.abdelrahmanzaher74.karbona.core.dayText
import io.github.abdelrahmanzaher74.karbona.core.timeText
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class Request(val path: String, val post: Boolean, private val fields: Map<String, String>, val english: Boolean) {
    operator fun get(name: String) = fields[name].orEmpty()
    val language get() = if (english) Language.EN else Language.AR
    fun say(ar: String, en: String) = if (english) en else ar
}

sealed interface Answer {
    class Page(val html: String, val status: Int = 200) : Answer
    class Go(val to: String) : Answer
}

/** Text from people goes through here before it reaches a page. */
fun esc(text: String) = buildString {
    for (char in text) when (char) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(char)
    }
}

/** The office page. Plain forms, so it works in any browser. */
class Pages(private val office: Office) {
    fun answer(request: Request): Answer {
        val parts = request.path.trim('/').split('/')
        val id = parts.getOrNull(1).orEmpty()
        return when (parts[0]) {
            "" -> Answer.Page(visits(request))
            "visits" -> if (request.post) saveVisit(request, id) else visit(request, id)
            "customers" -> when {
                id.isEmpty() && request.post -> addCustomer(request)
                id.isEmpty() -> Answer.Page(customers(request))
                parts.getOrNull(2) == "visit" -> if (request.post) addVisit(request, id) else newVisit(request, id)
                request.post -> saveCustomer(request, id)
                else -> customer(request, id)
            }
            "technicians" -> if (request.post) technicianAction(request) else Answer.Page(technicians(request))
            "company" -> if (request.post) saveCompany(request) else Answer.Page(company(request))
            else -> null
        } ?: Answer.Page(frame(request, request.say("مش موجودة", "Not found"), "<p>${request.say("الصفحة دي مش موجودة.", "There is no such page.")}</p>"), 404)
    }

    // ---- Visits

    private fun visits(request: Request): String {
        val today = LocalDate.now(office.clock)
        val day = runCatching { LocalDate.parse(request["day"]) }.getOrDefault(today)
        val visits = office.visitsOn(day)
        val shown = visits.map { it.visit.id }.toSet()
        val lookAt = if (day == today) office.visitsToLookAt(today).filter { it.visit.id !in shown } else emptyList()
        val title = if (day == today) request.say("زيارات النهارده", "Today's visits") else dayText(day, request.language)
        return frame(
            request, title, refresh = true,
            body = """
            <nav class="days">
              <a href="/?day=${day.minusDays(1)}">${request.say("اليوم اللي قبله", "Day before")}</a>
              <form><input type="date" name="day" value="$day" aria-label="${request.say("اليوم", "Day")}"><button>${request.say("اعرض", "Show")}</button></form>
              <a href="/?day=${day.plusDays(1)}">${request.say("اليوم اللي بعده", "Day after")}</a>
              <a class="button" href="/customers">${request.say("زيارة جديدة", "New visit")}</a>
            </nav>
            ${if (visits.isEmpty()) "<p class=empty>${request.say("مفيش زيارات في اليوم ده.", "No visits on this day.")}</p>" else list(request, visits, withDay = false)}
            ${if (lookAt.isEmpty()) "" else "<h2>${request.say("محتاجة حد يبص عليها", "Needs a look")}</h2>" + list(request, lookAt, withDay = true)}""",
        )
    }

    private fun list(request: Request, visits: List<OfficeVisit>, withDay: Boolean) = visits.joinToString("", "<ul class=visits>", "</ul>") { item ->
        val visit = item.visit
        val day = if (withDay) dayText(dayOf(visit.at, office.zone), request.language) + request.say("، ", ", ") else ""
        """<li><a href="/visits/${esc(visit.id)}">
          <span class="time">$day${timeText(visit.at, office.zone, request.language)}</span>
          <strong>${esc(visit.customer.name)}</strong>
          <span>${esc(visit.job.words[request.language])}</span>
          <span class="who">${esc(item.technician.name)}</span>
          ${stamp(request, item)}${item.flag?.let { "<em class=flag>${flagText(request, it)}</em>" }.orEmpty()}
        </a></li>"""
    }

    private fun stamp(request: Request, item: OfficeVisit) =
        if (item.cancelled) "<b class='stamp stopped'>${request.say("ملغية", "Cancelled")}</b>"
        else "<b class='stamp ${item.state.name.lowercase()}'>${item.state.words[request.language]}</b>"

    private fun flagText(request: Request, flag: Flag) = when (flag) {
        Flag.GIVEN_BACK -> request.say(
            "الفني كان اشتغل فيها قبل ما التغيير يوصله، فرجعت له.", "The technician had worked on it before your change arrived, so it went back to them.",
        )
        Flag.TWO_TECHNICIANS -> request.say("اتنين فنيين اشتغلوا فيها. التقريرين محفوظين.", "Two technicians worked on it. Both reports are kept.")
    }

    private fun visit(request: Request, id: String): Answer? {
        val item = office.visit(id) ?: return null
        val visit = item.visit
        val works = office.works(id)
        val at = Instant.ofEpochMilli(visit.at).atZone(office.zone)
        val closed = item.state == VisitState.DONE
        val reports = works.filter { it.work.begun || it.technician.id == item.technician.id }.ifEmpty { listOf(ReportWork(item.technician, Work())) }
        val change = if (closed) "" else """
            <details class="sheet noprint"><summary>${request.say("غيّر الزيارة", "Change the visit")}</summary>
            <form method="post">
              <div class="row">${field(request.say("اليوم", "Day"), "day", at.toLocalDate().toString(), "date")}${field(request.say("الساعة", "Time"), "time", "%02d:%02d".format(at.hour, at.minute), "time")}</div>
              ${technicianChoice(request, item.technician.id)}
              ${area(request.say("ملاحظة للفني", "Note for the technician"), "note", visit.note)}
              <button>${request.say("احفظ التغيير", "Save the change")}</button>
              <button name="cancel" value="${if (item.cancelled) "no" else "yes"}" class="quiet">${if (item.cancelled) request.say("رجّع الزيارة", "Bring the visit back") else request.say("الغي الزيارة", "Cancel the visit")}</button>
            </form></details>"""
        return Answer.Page(
            frame(
                request, "${request.say("زيارة رقم", "Visit")} ${visit.number}",
                """
                ${item.flag?.let { "<p class=notice>${flagText(request, it)}</p>" }.orEmpty()}
                ${if (item.cancelled) "<p class=notice>${request.say("الزيارة دي ملغية.", "This visit is cancelled.")}</p>" else ""}
                <p class="noprint actions"><a href="/customers/${esc(visit.customer.id)}">${request.say("كل زيارات العميل", "All visits of this customer")}</a>
                ${if (works.any { it.work.over }) "<button type=button id=print>${request.say("اطبع التقرير", "Print the report")}</button>" else ""}</p>
                ${if (visit.note.isBlank()) "" else "<p class='notice noprint'>${esc(visit.note)}</p>"}
                $change
                ${reports.joinToString("") { report(request, buildReport(office.company(), it.technician.name, visit, it.work, request.language, office.zone), it.work.state) }}
                <script src="/static/print.js"></script>""",
            ),
        )
    }

    private fun report(request: Request, report: Report, state: VisitState): String {
        fun lines(lines: List<Line>, kind: String) = lines.joinToString("", "<dl class=$kind>", "</dl>") { "<div><dt>${esc(it.label)}</dt><dd>${esc(it.value)}</dd></div>" }
        val sections = report.sections.joinToString("") { section ->
            val body = when (section) {
                is Section.Lines -> lines(section.lines, "lines")
                is Section.Amounts -> lines(section.lines, "amounts")
                is Section.Text -> "<p class=written>${esc(section.text)}</p>"
                is Section.Checks -> section.rows.joinToString("", "<ul class=checks>", "</ul>") { row ->
                    val kind = when (row.answer) { CheckAnswer.OK -> "ok"; CheckAnswer.PROBLEM -> "problem"; null -> "none" }
                    "<li class=$kind><span>${esc(row.text)}</span><b>${esc(row.answerText)}</b></li>"
                }
                is Section.Parts -> "<table><tr>${section.columns.joinToString("") { "<th>${esc(it)}</th>" }}</tr>" +
                    section.rows.joinToString("") { row -> "<tr>${row.joinToString("") { "<td>${esc(it)}</td>" }}</tr>" } + "</table>"
                is Section.Photos -> section.files.joinToString("", "<div class=photos>", "</div>") { photo(request, it, section.title) }
                is Section.Sign -> "<p class=written>${esc(section.name)}</p>" + section.file?.let { "<div class=signature>${photo(request, it, section.title)}</div>" }.orEmpty()
            }
            "<section${if (section is Section.Photos) " class=shots" else ""}><h3>${esc(section.title)}</h3>$body</section>"
        }
        return """<article class="sheet report"><header><div><strong>${esc(report.company.name)}</strong><bdi dir="ltr">${esc(report.company.phone)}</bdi></div>
            <div class="number">${esc(report.title)} <b>${esc(report.number)}</b></div><b class="stamp ${state.name.lowercase()}">${esc(report.stamp)}</b></header>$sections</article>"""
    }

    /** The text arrives before the photos, so a photo can still be on its way. */
    private fun photo(request: Request, name: String, title: String) =
        if (office.file(name) != null) "<a href='/files/${esc(name)}'><img src='/files/${esc(name)}' alt='${esc(title)}'></a>"
        else "<span class=coming>${request.say("لسه ماوصلتش من موبايل الفني", "Not here yet from the technician's phone")}</span>"

    private fun saveVisit(request: Request, id: String): Answer? {
        val visit = office.visit(id) ?: return null
        val saved = if (request["cancel"].isNotEmpty()) office.cancelVisit(id, request["cancel"] == "yes") else {
            val at = time(request) ?: return wrong(request, request.say("اليوم أو الساعة مش مظبوطين.", "The day or the time is not right."))
            office.changeVisit(id, at, request["note"], technician(request) ?: visit.technician.id)
        }
        return if (saved) Answer.Go("/visits/$id") else wrong(request, request.say("الزيارة خلصت والعميل مضى، فمش بتتغير.", "The visit is done and signed, so it cannot change."))
    }

    // ---- Customers

    private fun customers(request: Request) = frame(
        request, request.say("الزيارة لمين؟", "Who is the visit for?"),
        """
        <form class="search"><input name="search" value="${esc(request["search"])}" placeholder="${request.say("اسم العميل أو تليفونه", "Customer name or phone")}" aria-label="${request.say("بحث", "Search")}"><button>${request.say("دوّر", "Search")}</button></form>
        ${office.customers(request["search"]).joinToString("", "<ul class=visits>", "</ul>") { "<li><a href='/customers/${esc(it.id)}/visit'><strong>${esc(it.name)}</strong><span dir=ltr>${esc(it.phone)}</span><span>${esc(it.address)}</span></a></li>" }}
        <form method="post" class="sheet"><h2>${request.say("عميل جديد", "New customer")}</h2>${customerFields(request, null)}<button>${request.say("احفظ وكمّل", "Save and go on")}</button></form>""",
    )

    private fun customerFields(request: Request, customer: Customer?) =
        field(request.say("الاسم", "Name"), "name", customer?.name.orEmpty(), needed = true) +
            field(request.say("التليفون", "Phone"), "phone", customer?.phone.orEmpty(), "tel") +
            field(request.say("العنوان", "Address"), "address", customer?.address.orEmpty())

    private fun addCustomer(request: Request): Answer {
        if (request["name"].isBlank()) return wrong(request, request.say("اكتب اسم العميل.", "Write the customer's name."))
        return Answer.Go("/customers/${office.addCustomer(request["name"], request["phone"], request["address"]).id}/visit")
    }

    private fun saveCustomer(request: Request, id: String): Answer? {
        val customer = office.customer(id) ?: return null
        if (request["name"].isBlank()) return wrong(request, request.say("اكتب اسم العميل.", "Write the customer's name."))
        office.saveCustomer(customer.copy(name = request["name"], phone = request["phone"], address = request["address"]))
        return Answer.Go("/customers/$id")
    }

    private fun customer(request: Request, id: String): Answer? {
        val customer = office.customer(id) ?: return null
        val devices = office.devices(id)
        return Answer.Page(
            frame(
                request, customer.name,
                """
                <a class="button" href="/customers/${esc(id)}/visit">${request.say("زيارة جديدة", "New visit")}</a>
                ${list(request, office.visitsOf(id), withDay = true)}
                ${if (devices.isEmpty()) "" else devices.joinToString("", "<h2>${request.say("الأجهزة", "Devices")}</h2><ul>", "</ul>") { "<li>${esc(listOf(it.name, it.place, it.serial).filter(String::isNotBlank).joinToString(" · "))}</li>" }}
                <details class="sheet"><summary>${request.say("غيّر بيانات العميل", "Change the customer's details")}</summary><form method="post">${customerFields(request, customer)}<button>${request.say("احفظ", "Save")}</button></form></details>""",
            ),
        )
    }

    private fun newVisit(request: Request, id: String): Answer? {
        val customer = office.customer(id) ?: return null
        val back = "${request.say("زيارة جديدة", "New visit")}: ${customer.name}"
        if (office.technicians().isEmpty()) {
            return Answer.Page(frame(request, back, "<p>${request.say("ضيف فني الأول.", "Add a technician first.")}</p><a class=button href='/technicians'>${request.say("الفنيين", "Technicians")}</a>"))
        }
        val devices = office.devices(id).joinToString("") { "<option value='${esc(it.id)}'>${esc("${it.name} ${it.place}".trim())}</option>" }
        return Answer.Page(
            frame(
                request, back,
                """
                <form method="post" class="sheet">
                  <label>${request.say("نوع الشغل", "Job")}<select name="job">${JobType.entries.joinToString("") { "<option value=${it.name}>${it.words[request.language]}</option>" }}</select></label>
                  <div class="row">${field(request.say("اليوم", "Day"), "day", LocalDate.now(office.clock).toString(), "date", true)}${field(request.say("الساعة", "Time"), "time", "10:00", "time", true)}</div>
                  ${technicianChoice(request, "")}
                  <label>${request.say("الجهاز", "Device")}<select name="device">$devices<option value="">${request.say("من غير جهاز محدد", "No particular device")}</option><option value="new"${if (devices.isEmpty()) " selected" else ""}>${request.say("جهاز جديد، اكتبه تحت", "A new device, written below")}</option></select></label>
                  <div class="row newdevice">${field(request.say("الجهاز الجديد", "New device"), "device_name", "")}${field(request.say("مكانه", "Where it is"), "device_place", "")}${field(request.say("رقمه", "Serial number"), "device_serial", "")}</div>
                  ${area(request.say("ملاحظة للفني", "Note for the technician"), "note", "")}
                  <button>${request.say("ابعتها للفني", "Send to the technician")}</button>
                </form>""",
            ),
        )
    }

    private fun addVisit(request: Request, id: String): Answer? {
        val customer = office.customer(id) ?: return null
        val at = time(request) ?: return wrong(request, request.say("اليوم أو الساعة مش مظبوطين.", "The day or the time is not right."))
        val technician = technician(request) ?: return wrong(request, request.say("اختار فني.", "Choose a technician."))
        val job = JobType.entries.find { it.name == request["job"] } ?: JobType.OTHER
        val device = when (val chosen = request["device"]) {
            "new" -> request["device_name"].takeIf(String::isNotBlank)?.let { office.addDevice(customer.id, it, request["device_place"], request["device_serial"]).id }
            else -> office.devices(customer.id).find { it.id == chosen }?.id
        }
        office.addVisit(customer.id, device, job, at, request["note"], technician)
        return Answer.Go("/?day=${request["day"]}")
    }

    // ---- Technicians and the company

    private fun technicians(request: Request, code: Pair<String, String>? = null) = frame(
        request, request.say("الفنيين", "Technicians"),
        """
        ${code?.let { (name, code) -> "<div class='sheet code'><h2>${request.say("كود دخول", "Sign-in code for")} ${esc(name)}</h2><b dir=ltr>${SignInCode.show(code)}</b><p>${request.say("اكتبه في التطبيق على موبايل الفني. بيشتغل مرة واحدة خلال 7 أيام، ومش هيظهر تاني. لو كان داخل من موبايل قديم، القديم هيقف.", "Type it in the app on the technician's phone. It works once, within 7 days, and is not shown again. A phone that was signed in before stops working.")}</p></div>" }.orEmpty()}
        ${office.technicians().joinToString("", "<ul class=visits>", "</ul>") { item -> """<li><div>
          <strong>${esc(item.technician.name)}</strong>
          <span>${technicianState(request, item)}</span>
          <form method="post"><input type="hidden" name="id" value="${esc(item.technician.id)}"><button name="do" value="code">${request.say("كود جديد", "New code")}</button>
          ${if (item.signedIn) "<button name=do value=out class=quiet>${request.say("خرّج موبايله", "Sign the phone out")}</button>" else ""}</form></div></li>""" }}
        <form method="post" class="sheet"><h2>${request.say("فني جديد", "New technician")}</h2>${field(request.say("الاسم", "Name"), "name", "", needed = true)}<button name="do" value="add">${request.say("ضيف واعمل كود", "Add and make a code")}</button></form>""",
    )

    private fun technicianState(request: Request, item: OfficeTechnician) = when {
        item.signedIn -> item.seenAt?.let { "${request.say("آخر اتصال", "Last heard from")} ${dayText(dayOf(it, office.zone), request.language)} ${timeText(it, office.zone, request.language)}" }
            ?: request.say("دخل على الموبايل", "Signed in")
        item.waitingForCode -> request.say("لسه ماكتبش الكود", "Has not typed the code yet")
        else -> request.say("مش داخل على موبايل", "Not signed in on a phone")
    }

    private fun technicianAction(request: Request): Answer? {
        if (request["do"] == "add") {
            if (request["name"].isBlank()) return wrong(request, request.say("اكتب اسم الفني.", "Write the technician's name."))
            val technician = office.addTechnician(request["name"])
            return Answer.Page(technicians(request, technician.name to office.newCode(technician.id)!!))
        }
        val technician = office.technicians().find { it.technician.id == request["id"] }?.technician ?: return null
        if (request["do"] == "code") return Answer.Page(technicians(request, technician.name to office.newCode(technician.id)!!))
        if (request["do"] == "out") office.signOut(technician.id)
        return Answer.Go("/technicians")
    }

    private fun company(request: Request): String {
        val company = office.company()
        return frame(
            request, request.say("بيانات الشركة", "Company details"),
            """<form method="post" class="sheet"><p>${request.say("بتظهر في أول كل تقرير.", "Shown at the top of every report.")}</p>
            ${field(request.say("الاسم", "Name"), "name", company.name, needed = true)}${field(request.say("التليفون", "Phone"), "phone", company.phone, "tel")}${field(request.say("العنوان", "Address"), "address", company.address)}
            <button>${request.say("احفظ", "Save")}</button></form>""",
        )
    }

    private fun saveCompany(request: Request): Answer {
        office.saveCompany(Company(request["name"], request["phone"], request["address"]))
        return Answer.Go("/")
    }

    // ---- Shared parts

    fun login(request: Request, wrong: Boolean, closed: Boolean) = frame(
        request, request.say("مكتب كربونة", "Karbona office"), menu = false,
        body = """<form method="post" action="/login" class="sheet">
            ${if (wrong) "<p class=notice>${request.say("كلمة السر غلط.", "Wrong password.")}</p>" else ""}
            ${if (closed) "<p class=notice>${request.say("محاولات كتير غلط. جرّب بعد دقيقة.", "Too many wrong tries. Try again in a minute.")}</p>" else ""}
            ${field(request.say("كلمة سر المكتب", "Office password"), "password", "", "password", true)}
            <button>${request.say("ادخل", "Sign in")}</button>
            <p>${request.say("ظهرت في شاشة الكمبيوتر أول ما السيرفر اشتغل. لو ضاعت، شغّله بـ", "It was shown on the computer when the server first started. If it is lost, start it with")} <code>--new-password</code></p></form>""",
    )

    private fun wrong(request: Request, text: String) =
        Answer.Page(frame(request, request.say("محتاج تصليح", "Needs a fix"), "<p class=notice>${esc(text)}</p><p>${request.say("ارجع للصفحة اللي فاتت وصلّحها.", "Go back to the last page and fix it.")}</p>"), 400)

    private fun time(request: Request): Long? = runCatching {
        LocalDateTime.of(LocalDate.parse(request["day"]), LocalTime.parse(request["time"])).atZone(office.zone).toInstant().toEpochMilli()
    }.getOrNull()

    private fun technician(request: Request): String? = office.technicians().find { it.technician.id == request["technician"] }?.technician?.id

    private fun technicianChoice(request: Request, chosen: String) =
        "<label>${request.say("الفني", "Technician")}<select name=technician>" + office.technicians().joinToString("") {
            "<option value='${esc(it.technician.id)}'${if (it.technician.id == chosen) " selected" else ""}>${esc(it.technician.name)}</option>"
        } + "</select></label>"

    private fun field(label: String, name: String, value: String, type: String = "text", needed: Boolean = false) =
        "<label>${esc(label)}<input type=$type name=$name value=\"${esc(value)}\"${if (needed) " required" else ""}${if (type == "tel") " dir=ltr" else ""}></label>"

    private fun area(label: String, name: String, value: String) = "<label>${esc(label)}<textarea name=$name rows=3>${esc(value)}</textarea></label>"

    private fun frame(request: Request, title: String, body: String, menu: Boolean = true, refresh: Boolean = false): String {
        val links = listOf("/" to request.say("الزيارات", "Visits"), "/technicians" to request.say("الفنيين", "Technicians"), "/company" to request.say("الشركة", "Company"))
        val name = office.company().name.ifBlank { request.say("مكتب كربونة", "Karbona office") }
        return """<!doctype html>
<html lang="${request.say("ar", "en")}" dir="${request.say("rtl", "ltr")}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
${if (refresh) "<meta http-equiv=\"refresh\" content=\"60\">" else ""}<title>${esc(title)}</title><link rel="stylesheet" href="/static/office.css"></head><body>
<header class="top noprint"><strong>${esc(name)}</strong>
<nav>${if (menu) links.joinToString("") { (to, text) -> "<a href='$to'${if (request.path == to) " aria-current=page" else ""}>$text</a>" } else ""}<a href="/lang?to=${request.say("en", "ar")}&amp;back=${esc(if (menu) request.path else "/")}" lang="${request.say("en", "ar")}">${request.say("English", "العربية")}</a>
${if (menu) "<form method=post action='/logout'><button class=quiet>${request.say("خروج", "Sign out")}</button></form>" else ""}</nav></header>
<main><h1 class="noprint">${esc(title)}</h1>$body</main></body></html>"""
    }
}
