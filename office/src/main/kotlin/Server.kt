package io.github.abdelrahmanzaher74.karbona.office

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.abdelrahmanzaher74.karbona.core.SignInAnswer
import io.github.abdelrahmanzaher74.karbona.core.SignInRequest
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.SyncRequest
import io.github.abdelrahmanzaher74.karbona.core.fileName
import io.github.abdelrahmanzaher74.karbona.core.karbonaJson
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The address of the office: what the phones ask for is under /api, everything else is the web page. */
class Server(private val office: Office, port: Int) : AutoCloseable {
    private val doors = Doors(office)
    private val pages = Pages(office)
    private val threads = Executors.newFixedThreadPool(8)
    private val http = HttpServer.create(InetSocketAddress(port), 0).apply {
        executor = threads
        createContext("/") { exchange -> exchange.use(::handle) }
    }

    val port: Int get() = http.address.port

    fun start() = apply { http.start() }

    override fun close() {
        http.stop(0)
        threads.shutdown()
        threads.awaitTermination(5, TimeUnit.SECONDS)
    }

    private fun handle(exchange: HttpExchange) {
        try {
            val path = exchange.requestURI.path
            when {
                path.startsWith("/api/") -> phone(exchange, path.removePrefix("/api/"))
                path.startsWith("/static/") -> exchange.static(path.removePrefix("/static/"))
                else -> browser(exchange, path)
            }
        } catch (_: TooBig) {
            exchange.reply(413)
        } catch (_: SerializationException) {
            exchange.reply(400)
        } catch (error: Exception) {
            System.err.println("${exchange.requestMethod} ${exchange.requestURI.path}: $error")
            runCatching { exchange.reply(500) }
        }
    }

    // ---- Phones

    private fun phone(exchange: HttpExchange, path: String) {
        if (path == "sign-in" && exchange.requestMethod == "POST") {
            if (doors.closed) return exchange.reply(429)
            val answer = office.signIn(exchange.json(SignInRequest.serializer()).code)
            if (answer == null) doors.wrong()
            return if (answer == null) exchange.reply(403) else exchange.reply(200, karbonaJson.encodeToString(SignInAnswer.serializer(), answer), JSON)
        }
        val token = exchange.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")
        val technician = token?.let(office::technicianOf) ?: return exchange.reply(401)
        when {
            path == "sync" && exchange.requestMethod == "POST" ->
                exchange.reply(200, karbonaJson.encodeToString(SyncAnswer.serializer(), office.sync(technician, exchange.json(SyncRequest.serializer()))), JSON)
            path.startsWith("files/") && exchange.requestMethod == "PUT" && fileName.matches(path.removePrefix("files/")) ->
                exchange.reply(if (office.saveFile(path.removePrefix("files/"), exchange.requestBody)) 204 else 400)
            else -> exchange.reply(404)
        }
    }

    private fun <T> HttpExchange.json(type: DeserializationStrategy<T>): T = karbonaJson.decodeFromString(type, body(MAX_JSON))

    // ---- The office page

    private fun browser(exchange: HttpExchange, path: String) {
        val english = exchange.cookie("lang") == "en"
        exchange.responseHeaders.apply {
            set("Content-Security-Policy", "default-src 'none'; style-src 'self'; font-src 'self'; img-src 'self'; script-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'")
            set("X-Content-Type-Options", "nosniff")
            set("Referrer-Policy", "same-origin")
            set("Cache-Control", "no-store")
        }
        val post = exchange.requestMethod == "POST"
        if (post && !exchange.fromThisPage()) return exchange.reply(403)
        val request = Request(path, post, form(exchange.requestURI.rawQuery.orEmpty()) + if (post) form(exchange.body(MAX_FORM)) else emptyMap(), english)

        val session = exchange.cookie("session")
        when {
            path == "/lang" -> exchange.redirect(request["back"].takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/", "lang=${if (request["to"] == "en") "en" else "ar"}; Path=/; Max-Age=31536000; SameSite=Strict")
            path == "/login" && post -> doors.open(request["password"]).let { new ->
                if (new == null) exchange.page(pages.login(request, wrong = !doors.closed, closed = doors.closed), 403)
                else exchange.redirect("/", "session=$new; Path=/; HttpOnly; SameSite=Strict")
            }
            !doors.isOpen(session) -> exchange.page(pages.login(request, wrong = false, closed = false), if (path == "/") 200 else 403)
            path == "/logout" && post -> { doors.close(session); exchange.redirect("/") }
            path.startsWith("/files/") -> picture(exchange, office.file(path.removePrefix("/files/")))
            else -> when (val answer = pages.answer(request)) {
                is Answer.Page -> exchange.page(answer.html, answer.status)
                is Answer.Go -> exchange.redirect(answer.to)
            }
        }
    }

    private fun picture(exchange: HttpExchange, file: File?) {
        val head = file?.inputStream()?.use { it.readNBytes(4) } ?: return exchange.reply(404)
        val type = when {
            head.size == 4 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() -> "image/jpeg"
            head.size == 4 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() -> "image/png"
            else -> return exchange.reply(404)
        }
        exchange.responseHeaders.set("Content-Type", type)
        exchange.responseHeaders.set("Cache-Control", "private, max-age=31536000, immutable")
        exchange.sendResponseHeaders(200, file.length())
        file.inputStream().use { it.copyTo(exchange.responseBody) }
    }

    /** A form on another site must not be able to press buttons here. */
    private fun HttpExchange.fromThisPage(): Boolean {
        val origin = requestHeaders.getFirst("Origin") ?: return false
        return origin.substringAfter("://") == requestHeaders.getFirst("Host")
    }

    private fun HttpExchange.static(name: String) {
        val type = STATIC[name] ?: return reply(404)
        val bytes = Server::class.java.getResourceAsStream("/static/$name")?.use { it.readBytes() } ?: return reply(404)
        responseHeaders.set("Content-Type", type)
        responseHeaders.set("Cache-Control", "max-age=3600")
        sendResponseHeaders(200, bytes.size.toLong())
        responseBody.write(bytes)
    }

    private fun HttpExchange.cookie(name: String): String? =
        requestHeaders["Cookie"].orEmpty().flatMap { it.split(';') }.map(String::trim).firstOrNull { it.startsWith("$name=") }?.substringAfter('=')

    private fun HttpExchange.body(most: Int): String {
        val bytes = requestBody.readNBytes(most + 1)
        if (bytes.size > most) throw TooBig()
        return bytes.decodeToString()
    }

    private fun form(text: String): Map<String, String> = text.split('&').filter { '=' in it }.associate { pair ->
        val (name, value) = pair.split('=', limit = 2).map { URLDecoder.decode(it, Charsets.UTF_8) }
        name to value.trim()
    }

    private fun HttpExchange.page(html: String, status: Int = 200) = reply(status, html, "text/html; charset=utf-8")

    private fun HttpExchange.redirect(to: String, cookie: String? = null) {
        cookie?.let { responseHeaders.add("Set-Cookie", it) }
        responseHeaders.set("Location", to)
        reply(303)
    }

    private fun HttpExchange.reply(status: Int, text: String = "", type: String? = null) {
        val bytes = text.encodeToByteArray()
        type?.let { responseHeaders.set("Content-Type", it) }
        sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) responseBody.write(bytes)
    }

    private companion object {
        const val JSON = "application/json"
        const val MAX_JSON = 4 * 1024 * 1024
        const val MAX_FORM = 64 * 1024
        val STATIC = mapOf(
            "office.css" to "text/css; charset=utf-8", "print.js" to "text/javascript; charset=utf-8",
            "alexandria_regular.ttf" to "font/ttf", "alexandria_bold.ttf" to "font/ttf", "changa_bold.ttf" to "font/ttf",
        )
    }
}
