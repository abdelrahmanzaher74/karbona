package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.DemoCompany
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.core.SignInCode
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.LocalDate
import kotlin.system.exitProcess

private const val HELP = """
Karbona office

  --port 8080          where to listen
  --data office-data   the folder for the database and the photos
  --demo               fills an empty office with an invented company, and shows a sign-in code for its technician
  --new-password       makes a new password for the office page
"""

fun main(args: Array<String>) {
    if ("--help" in args) return println(HELP)
    fun value(name: String, usual: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) } ?: usual
    // Without a limit, a phone that hangs up in the middle would keep a thread for ever
    System.setProperty("sun.net.httpserver.maxReqTime", "300")
    System.setProperty("sun.net.httpserver.maxRspTime", "300")

    val folder = File(value("--data", "office-data")).absoluteFile.apply { mkdirs() }
    val office = Office(folder)
    val server = try {
        Server(office, value("--port", "8080").toInt())
    } catch (error: Exception) {
        System.err.println("Could not start: ${error.message}. Try another --port.")
        exitProcess(1)
    }
    Runtime.getRuntime().addShutdownHook(Thread { server.close(); office.close() })

    val code = if ("--demo" in args) fillWithDemo(office) else null
    val password = if (office.passwordHash() == null || "--new-password" in args) Doors.newPassword(office) else null
    server.start()

    println("\nThe Karbona office is running. Press Ctrl+C to stop it.\n")
    println("  On this computer:   http://localhost:${server.port}")
    addresses().forEach { println("  On the same Wi-Fi:  http://$it:${server.port}") }
    if (password != null) println("  Office password:    $password   (shown only now, so write it down)")
    if (code != null) println("  Code for the phone: ${SignInCode.show(code)}")
    println("  Saved in:           $folder\n")
}

/** The same company that the app shows without an office. Null when the office already has something in it. */
fun fillWithDemo(office: Office): String? {
    if (office.technicians().isNotEmpty() || office.customers().isNotEmpty()) return null
    val demo = DemoCompany(Language.AR, LocalDate.now(office.clock), office.zone)
    office.saveCompany(demo.company)
    val technician = office.addTechnician(demo.technician.name)
    demo.visits().filterNot { it.work.over }.forEach { (visit) ->
        val customer = office.addCustomer(visit.customer.name, visit.customer.phone, visit.customer.address)
        val device = visit.device?.let { office.addDevice(customer.id, it.name, it.place, it.serial) }
        office.addVisit(customer.id, device?.id, visit.job, visit.at, visit.note, technician.id)
    }
    return office.newCode(technician.id)
}

private fun addresses(): List<String> = NetworkInterface.getNetworkInterfaces().asSequence()
    .filter { it.isUp && !it.isLoopback && !it.isVirtual }
    .flatMap { it.inetAddresses.asSequence() }
    .filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { it.hostAddress }.toList()
