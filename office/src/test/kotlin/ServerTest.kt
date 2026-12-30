package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.JobType
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.SyncRequest
import io.github.abdelrahmanzaher74.karbona.core.karbonaJson
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDate

/** The office page and the phone's address over a real connection. */
class ServerTest {
    @get:Rule val folder = TemporaryFolder()

    private lateinit var office: Office
    private lateinit var server: Server
    private lateinit var password: String
    private val client = HttpClient.newHttpClient()

    @Before
    fun open() {
        office = Office(folder.root)
        password = Doors.newPassword(office)
        server = Server(office, 0).start()
    }

    @After
    fun close() {
        server.close()
        office.close()
    }

    private val home get() = "http://localhost:${server.port}"

    private fun ask(path: String, session: String? = null, method: String = "GET", body: String = "", origin: String? = home, token: String? = null): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI(home + path)).method(method, HttpRequest.BodyPublishers.ofString(body))
        session?.let { request.header("Cookie", "session=$it") }
        origin?.let { request.header("Origin", it) }
        token?.let { request.header("Authorization", "Bearer $it") }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun form(vararg fields: Pair<String, String>) = fields.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }

    private fun signIn(): String {
        val answer = ask("/login", method = "POST", body = form("password" to password.lowercase()))
        assertEquals(303, answer.statusCode())
        return answer.headers().firstValue("Set-Cookie").get().substringAfter("session=").substringBefore(';')
    }

    @Test
    fun nothingIsShownWithoutThePassword() {
        office.addCustomer("سامح فؤاد", "0199", "")
        for (path in listOf("/", "/customers", "/technicians", "/company", "/files/" + "a".repeat(64))) {
            val answer = ask(path)
            assertTrue(path, "password" in answer.body() && "سامح" !in answer.body())
        }
        assertEquals(403, ask("/customers", method = "POST", body = form("name" to "x")).statusCode())
        assertEquals(403, ask("/login", method = "POST", body = form("password" to "wrong")).statusCode())
        assertEquals(1, office.customers().size)
    }

    @Test
    fun anotherSiteCannotPressTheButtons() {
        val session = signIn()
        for (origin in listOf("https://evil.example", "null", null)) {
            assertEquals(403, ask("/customers", session, "POST", form("name" to "x"), origin).statusCode())
        }
        assertTrue(office.customers().isEmpty())
    }

    @Test
    fun theOfficeAddsAVisitAndTheTechnicianGetsIt() {
        val session = signIn()
        val page = ask("/technicians", session, "POST", form("do" to "add", "name" to "ياسر")).body()
        val code = Regex("<b dir=ltr>([A-Z2-9-]+)</b>").find(page)!!.groupValues[1]
        val technician = office.technicians().single().technician.id

        val next = ask("/customers", session, "POST", form("name" to "سامح", "phone" to "0199 555 0111", "address" to "مصر الجديدة")).headers().firstValue("Location").get()
        assertEquals(200, ask(next, session).statusCode())
        val today = LocalDate.now().toString()
        val added = ask(
            next, session, "POST",
            form("job" to JobType.AC_SERVICE.name, "day" to today, "time" to "10:30", "technician" to technician, "device" to "new", "device_name" to "سبليت", "note" to "بيبرد ضعيف"),
        )
        assertEquals(303, added.statusCode())
        assertTrue("سامح" in ask("/", session).body())

        val signedIn = ask("/api/sign-in", method = "POST", body = """{"code":"$code"}""", origin = null)
        val token = Regex(""""token":"([0-9a-f]{64})"""").find(signedIn.body())!!.groupValues[1]
        val answer = ask("/api/sync", method = "POST", body = karbonaJson.encodeToString(SyncRequest.serializer(), SyncRequest(0)), origin = null, token = token)
        val visit = karbonaJson.decodeFromString(SyncAnswer.serializer(), answer.body()).visits.single().visit
        assertEquals(listOf("سامح", "سبليت", "بيبرد ضعيف"), listOf(visit.customer.name, visit.device?.name, visit.note))
        assertEquals(200, ask("/visits/${visit.id}", session).statusCode())
        assertEquals(401, ask("/api/sync", method = "POST", body = "{}", token = "0".repeat(64)).statusCode())
        assertEquals(400, ask("/api/sync", method = "POST", body = "{broken", token = token).statusCode())
    }

    @Test
    fun textFromPeopleIsNeverPartOfThePage() {
        val session = signIn()
        val bad = "<script>alert('\"x&\")</script>"
        val customer = office.addCustomer(bad, bad, bad)
        val device = office.addDevice(customer.id, bad, bad, bad)
        val visit = office.addVisit(customer.id, device.id, JobType.OTHER, System.currentTimeMillis(), bad, office.addTechnician(bad).id)
        office.saveCompany(office.company().copy(name = bad, phone = bad, address = bad))
        for (path in listOf("/", "/customers", "/customers?search=%3Cscript%3E", "/customers/${customer.id}", "/customers/${customer.id}/visit", "/visits/$visit", "/technicians", "/company")) {
            val answer = ask(path, session)
            assertEquals(path, 200, answer.statusCode())
            assertFalse(path, "<script>alert" in answer.body())
            assertTrue(path, "&lt;script&gt;alert" in answer.body())
        }
    }

    @Test
    fun guessingIsSlow() {
        repeat(10) { assertEquals(403, ask("/api/sign-in", method = "POST", body = """{"code":"AAAABBBB"}""").statusCode()) }
        assertEquals(429, ask("/api/sign-in", method = "POST", body = """{"code":"AAAABBBB"}""").statusCode())
        assertEquals("also for the page", 403, ask("/login", method = "POST", body = form("password" to password)).statusCode())
    }

    @Test
    fun aHugeUploadIsStopped() {
        val token = office.signIn(office.newCode(office.addTechnician("ياسر").id)!!)!!.token
        val status = runCatching { ask("/api/files/" + "a".repeat(64), method = "PUT", body = "x".repeat(9 * 1024 * 1024), token = token).statusCode() }.getOrDefault(413)
        assertEquals(413, status)
        assertEquals(0, folder.root.resolve("files").list()!!.size)
    }

    @Test
    fun theDemoCompanyIsReadyToTry() {
        val code = fillWithDemo(office)!!
        assertEquals(3, office.sync(office.signIn(code)!!.technician.id, SyncRequest(0)).visits.size)
        assertEquals("never fills an office that is in use", null, fillWithDemo(office))
    }
}
