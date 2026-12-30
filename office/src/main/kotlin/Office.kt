package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.Arrival
import io.github.abdelrahmanzaher74.karbona.core.Change
import io.github.abdelrahmanzaher74.karbona.core.Company
import io.github.abdelrahmanzaher74.karbona.core.Customer
import io.github.abdelrahmanzaher74.karbona.core.Device
import io.github.abdelrahmanzaher74.karbona.core.JobType
import io.github.abdelrahmanzaher74.karbona.core.PastVisit
import io.github.abdelrahmanzaher74.karbona.core.SignInAnswer
import io.github.abdelrahmanzaher74.karbona.core.SignInCode
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.SyncRequest
import io.github.abdelrahmanzaher74.karbona.core.Technician
import io.github.abdelrahmanzaher74.karbona.core.Visit
import io.github.abdelrahmanzaher74.karbona.core.VisitState
import io.github.abdelrahmanzaher74.karbona.core.VisitUpdate
import io.github.abdelrahmanzaher74.karbona.core.Work
import io.github.abdelrahmanzaher74.karbona.core.arrival
import io.github.abdelrahmanzaher74.karbona.core.fileName
import io.github.abdelrahmanzaher74.karbona.core.hex
import io.github.abdelrahmanzaher74.karbona.core.karbonaJson
import io.github.abdelrahmanzaher74.karbona.core.sha256
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.ResultSet
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Something that the office should look at, because the phone and the office changed the same visit. */
enum class Flag { GIVEN_BACK, TWO_TECHNICIANS }

class OfficeVisit(val visit: Visit, val technician: Technician, val cancelled: Boolean, val flag: Flag?, val state: VisitState)

class OfficeTechnician(val technician: Technician, val signedIn: Boolean, val waitingForCode: Boolean, val seenAt: Long?)

class ReportWork(val technician: Technician, val work: Work)

class TooBig : IOException("The file is too big")

/** Everything that the office knows and decides. The web page and the phones both come here. */
class Office(folder: File, val clock: Clock = Clock.systemDefaultZone()) : AutoCloseable {
    private val files = File(folder, "files").apply { mkdirs() }
    private val database = Database(File(folder, "karbona.db"))
    private val random = SecureRandom()
    val zone: ZoneId get() = clock.zone

    // ---- Phones

    /** A code works once. The new token takes the place of the old one, so a lost phone stops working. */
    fun signIn(typed: String): SignInAnswer? = database.transaction {
        val code = SignInCode.read(typed) ?: return@transaction null
        val technician = one("SELECT id, name FROM technicians WHERE code_hash = ? AND code_until > ?", hash(code), clock.millis(), read = ::technician)
            ?: return@transaction null
        val token = hex(ByteArray(32).also(random::nextBytes))
        run("UPDATE technicians SET token_hash = ?, code_hash = NULL, code_until = NULL WHERE id = ?", hash(token), technician.id)
        SignInAnswer(token, technician, company())
    }

    fun technicianOf(token: String): String? = database.transaction {
        one("SELECT id FROM technicians WHERE token_hash = ?", hash(token)) { it.getString(1) }
            ?.also { run("UPDATE technicians SET seen_at = ? WHERE id = ?", clock.millis(), it) }
    }

    /** One transaction: either every change in the batch is saved and answered, or none of them. */
    fun sync(me: String, request: SyncRequest): SyncAnswer = database.transaction {
        val (accepted, refused) = request.changes.partition { accept(me, it) }
        val since = clock.millis() - KEPT_ON_PHONE.toMillis()
        val visits = all(
            """$VISIT WHERE v.technician = ? AND v.cancelled = 0 AND v.version > ?
               AND (? > 0 OR v.at > ? OR w.state IS NULL OR w.state NOT IN ('DONE', 'STOPPED')) ORDER BY v.at""",
            me, request.cursor, request.cursor, since,
        ) { row -> VisitUpdate(visit(row), row.getInt("revision"), row.getString("work")?.let(::work) ?: Work()) }
        val removed = all(
            """SELECT v.id FROM visits v JOIN given g ON g.visit = v.id AND g.technician = ?
               WHERE v.version > ? AND (v.technician <> ? OR v.cancelled = 1)""",
            me, request.cursor, me,
        ) { it.getString(1) }
        SyncAnswer(accepted.map(Change::id), refused.map(Change::id), version(), visits, removed, past(me, request.cursor, since), company())
    }

    private fun Database.accept(me: String, change: Change): Boolean {
        if (one("SELECT 1 FROM changes WHERE id = ?", change.id) { true } != null) return true
        val (owner, cancelled) = one(
            "SELECT v.technician, v.cancelled FROM visits v JOIN given g ON g.visit = v.id AND g.technician = ? WHERE v.id = ?", me, change.visit,
        ) { it.getString(1) to it.getBoolean(2) } ?: return false

        val json = karbonaJson.encodeToString(Work.serializer(), change.work)
        // Every change is kept here as it came, also the ones that lose below
        run("INSERT INTO changes VALUES (?, ?, ?, ?, ?, ?)", change.id, change.visit, me, change.revision, json, clock.millis())
        val known = one("SELECT revision FROM works WHERE visit = ? AND technician = ?", change.visit, me) { it.getInt(1) }
        if (known != null && change.revision <= known) return true
        run(
            """INSERT INTO works VALUES (?, ?, ?, ?, ?, ?)
               ON CONFLICT DO UPDATE SET revision = excluded.revision, state = excluded.state, work = excluded.work, version = excluded.version""",
            change.visit, me, change.revision, change.work.state.name, json, nextVersion(),
        )
        val otherHasBegun = owner != me && one("SELECT work FROM works WHERE visit = ? AND technician = ?", change.visit, owner) { work(it.getString(1)).begun } == true
        when (arrival(owner == me, cancelled, change.work, otherHasBegun)) {
            Arrival.NORMAL, Arrival.TOO_LATE -> Unit
            Arrival.KEEP_BOTH -> run("UPDATE visits SET flag = ? WHERE id = ?", Flag.TWO_TECHNICIANS.name, change.visit)
            Arrival.GIVE_BACK -> run(
                "UPDATE visits SET technician = ?, cancelled = 0, flag = ?, version = ? WHERE id = ?", me, Flag.GIVEN_BACK.name, nextVersion(), change.visit,
            )
        }
        return true
    }

    /** What others did for the customers this technician is going to. Photos and signatures stay at the office. */
    private fun Database.past(me: String, cursor: Long, since: Long): List<PastVisit> = all(
        """SELECT v.*, c.name AS c_name, c.phone, c.address, d.name AS d_name, d.place, d.serial, w.work, t.name AS t_name
           FROM works w JOIN visits v ON v.id = w.visit JOIN customers c ON c.id = v.customer LEFT JOIN devices d ON d.id = v.device
           JOIN technicians t ON t.id = w.technician
           WHERE w.state IN ('DONE', 'STOPPED') AND (w.technician <> ? OR v.at <= ?)
           AND EXISTS (SELECT 1 FROM visits m WHERE m.customer = v.customer AND m.technician = ? AND m.cancelled = 0
                       AND m.at > ? AND (m.version > ? OR w.version > ?))
           ORDER BY v.at DESC LIMIT 500""",
        me, since, me, since, cursor, cursor,
    ) { row -> PastVisit(visit(row), row.getString("t_name"), work(row.getString("work")).copy(photos = emptyList(), signature = null)) }

    /** The name is the fingerprint of the content, so a broken upload cannot pass and a second one changes nothing. */
    fun saveFile(name: String, content: InputStream): Boolean {
        require(fileName.matches(name))
        val part = Files.createTempFile(files.toPath(), "part", null)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            Files.newOutputStream(part).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = content.read(buffer)
                    if (read < 0) break
                    size += read
                    if (size > MAX_FILE) throw TooBig()
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
            }
            if (hex(digest.digest()) != name) return false
            Files.move(part, File(files, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            return true
        } finally {
            Files.deleteIfExists(part)
        }
    }

    fun file(name: String): File? = if (fileName.matches(name)) File(files, name).takeIf(File::exists) else null

    // ---- The office page

    fun company(): Company = database.transaction { setting("company")?.let { karbonaJson.decodeFromString(Company.serializer(), it) } ?: Company("") }

    fun saveCompany(company: Company) = database.transaction { setSetting("company", karbonaJson.encodeToString(Company.serializer(), company)) }

    fun passwordHash(): String? = database.transaction { setting("password") }
    fun savePasswordHash(hash: String) = database.transaction { setSetting("password", hash) }

    fun technicians(): List<OfficeTechnician> = database.transaction {
        all("SELECT id, name, token_hash, code_hash, code_until, seen_at FROM technicians ORDER BY name") { row ->
            OfficeTechnician(
                technician(row), row.getString("token_hash") != null,
                row.getString("code_hash") != null && row.getLong("code_until") > clock.millis(), row.getLong("seen_at").takeIf { it > 0 },
            )
        }
    }

    fun addTechnician(name: String): Technician = database.transaction {
        Technician(newId(), name).also { run("INSERT INTO technicians (id, name) VALUES (?, ?)", it.id, it.name) }
    }

    /** Only the hash is saved, so the code can be read once, right after it is made. */
    fun newCode(technician: String): String? = database.transaction {
        val code = SignInCode.make(random)
        val until = clock.millis() + CODE_LIFE.toMillis()
        code.takeIf { run("UPDATE technicians SET code_hash = ?, code_until = ? WHERE id = ?", hash(code), until, technician) == 1 }
    }

    fun signOut(technician: String) = database.transaction {
        run("UPDATE technicians SET token_hash = NULL, code_hash = NULL, code_until = NULL WHERE id = ?", technician)
    }

    fun customers(search: String = ""): List<Customer> = database.transaction {
        val like = "%${search.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")}%"
        all("SELECT * FROM customers WHERE name LIKE ? ESCAPE '\\' OR phone LIKE ? ESCAPE '\\' ORDER BY name LIMIT 200", like, like, read = ::customer)
    }

    fun customer(id: String): Customer? = database.transaction { one("SELECT * FROM customers WHERE id = ?", id, read = ::customer) }

    fun addCustomer(name: String, phone: String, address: String): Customer = database.transaction {
        Customer(newId(), name, phone, address).also { run("INSERT INTO customers VALUES (?, ?, ?, ?)", it.id, name, phone, address) }
    }

    fun saveCustomer(customer: Customer) = database.transaction {
        run("UPDATE customers SET name = ?, phone = ?, address = ? WHERE id = ?", customer.name, customer.phone, customer.address, customer.id)
        run("UPDATE visits SET version = ? WHERE customer = ?", nextVersion(), customer.id)
    }

    fun devices(customer: String): List<Device> = database.transaction { all("SELECT * FROM devices WHERE customer = ? ORDER BY name", customer, read = ::device) }

    fun addDevice(customer: String, name: String, place: String, serial: String): Device = database.transaction {
        Device(newId(), name, place, serial).also { run("INSERT INTO devices VALUES (?, ?, ?, ?, ?)", it.id, customer, name, place, serial) }
    }

    fun addVisit(customer: String, device: String?, job: JobType, at: Long, note: String, technician: String): String = database.transaction {
        val id = newId()
        val number = one("SELECT MAX(number) FROM visits") { it.getInt(1) }?.takeIf { it > 0 }?.plus(1) ?: FIRST_NUMBER
        run(
            "INSERT INTO visits (id, number, customer, device, job, at, note, technician, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            id, number, customer, device, job.name, at, note, technician, nextVersion(),
        )
        run("INSERT INTO given VALUES (?, ?)", id, technician)
        id
    }

    /** False when the report is already there, because what the customer signed must stay as it was. */
    fun changeVisit(id: String, at: Long, note: String, technician: String): Boolean = database.transaction {
        if (visitState(id) == VisitState.DONE) return@transaction false
        run("UPDATE visits SET at = ?, note = ?, technician = ?, flag = NULL, version = ? WHERE id = ?", at, note, technician, nextVersion(), id)
        run("INSERT OR IGNORE INTO given VALUES (?, ?)", id, technician)
        true
    }

    fun cancelVisit(id: String, cancelled: Boolean): Boolean = database.transaction {
        if (visitState(id) == VisitState.DONE) return@transaction false
        run("UPDATE visits SET cancelled = ?, flag = NULL, version = ? WHERE id = ?", if (cancelled) 1 else 0, nextVersion(), id) == 1
    }

    fun visitsOn(day: LocalDate): List<OfficeVisit> = database.transaction {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        all("$VISIT WHERE v.at >= ? AND v.at < ? ORDER BY v.at", from, to, read = ::officeVisit)
    }

    /** Older visits that nobody finished, and the ones where the phone and the office did not agree. */
    fun visitsToLookAt(today: LocalDate): List<OfficeVisit> = database.transaction {
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        all("$VISIT WHERE v.cancelled = 0 AND (v.flag IS NOT NULL OR v.at < ? AND (w.state IS NULL OR w.state <> 'DONE')) ORDER BY v.at LIMIT 100", start, read = ::officeVisit)
    }

    fun visitsOf(customer: String): List<OfficeVisit> = database.transaction { all("$VISIT WHERE v.customer = ? ORDER BY v.at DESC LIMIT 200", customer, read = ::officeVisit) }

    fun visit(id: String): OfficeVisit? = database.transaction { one("$VISIT WHERE v.id = ?", id, read = ::officeVisit) }

    /** Usually one. Two when two technicians went. */
    fun works(visit: String): List<ReportWork> = database.transaction {
        all("SELECT t.id, t.name, w.work FROM works w JOIN technicians t ON t.id = w.technician WHERE w.visit = ? ORDER BY w.version", visit) { row ->
            ReportWork(technician(row), work(row.getString("work")))
        }
    }

    override fun close() = database.close()

    // ---- Rows

    private fun Database.visitState(id: String): VisitState? = one("$VISIT WHERE v.id = ?", id, read = ::officeVisit)?.state

    private fun Database.setting(name: String) = one("SELECT value FROM settings WHERE name = ?", name) { it.getString(1) }
    private fun Database.setSetting(name: String, value: String) = run("INSERT INTO settings VALUES (?, ?) ON CONFLICT DO UPDATE SET value = excluded.value", name, value)
    private fun Database.version() = setting("version")?.toLong() ?: 0
    private fun Database.nextVersion() = (version() + 1).also { setSetting("version", it.toString()) }

    private fun newId() = UUID.randomUUID().toString()
    private fun hash(secret: String) = sha256(secret.toByteArray())
    private fun work(json: String) = karbonaJson.decodeFromString(Work.serializer(), json)
    private fun technician(row: ResultSet) = Technician(row.getString("id"), row.getString("name"))
    private fun customer(row: ResultSet) = Customer(row.getString("id"), row.getString("name"), row.getString("phone"), row.getString("address"))
    private fun device(row: ResultSet) = Device(row.getString("id"), row.getString("name"), row.getString("place"), row.getString("serial"))

    private fun visit(row: ResultSet) = Visit(
        id = row.getString("id"), number = row.getInt("number"),
        customer = Customer(row.getString("customer"), row.getString("c_name"), row.getString("phone"), row.getString("address")),
        device = row.getString("device")?.let { Device(it, row.getString("d_name"), row.getString("place"), row.getString("serial")) },
        job = JobType.entries.find { it.name == row.getString("job") } ?: JobType.OTHER, at = row.getLong("at"), note = row.getString("note"),
    )

    private fun officeVisit(row: ResultSet) = OfficeVisit(
        visit(row), Technician(row.getString("technician"), row.getString("t_name")), row.getBoolean("cancelled"),
        row.getString("flag")?.let(Flag::valueOf), row.getString("state")?.let(VisitState::valueOf) ?: VisitState.NEW,
    )

    companion object {
        const val MAX_FILE = 8L * 1024 * 1024
        private const val FIRST_NUMBER = 1001
        private val CODE_LIFE = Duration.ofDays(7)
        private val KEPT_ON_PHONE = Duration.ofDays(30)

        /** A visit with the work of the technician it belongs to now. */
        private const val VISIT = """
            SELECT v.*, c.name AS c_name, c.phone, c.address, d.name AS d_name, d.place, d.serial, t.name AS t_name, w.revision, w.state, w.work
            FROM visits v JOIN customers c ON c.id = v.customer LEFT JOIN devices d ON d.id = v.device
            JOIN technicians t ON t.id = v.technician LEFT JOIN works w ON w.visit = v.id AND w.technician = v.technician"""
    }
}
