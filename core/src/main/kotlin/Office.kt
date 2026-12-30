package io.github.abdelrahmanzaher74.karbona.core

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

/** What the office does when work arrives for a visit that was cancelled or given to someone else in the meantime. */
enum class Arrival {
    /** The visit still belongs to this technician. */
    NORMAL,

    /** The work was already done, so the visit goes back to who did it. */
    GIVE_BACK,

    /** Two technicians worked on it. Both reports are kept, and the office decides. */
    KEEP_BOTH,

    /** Nothing was done yet, so the office's decision stays. */
    TOO_LATE,
}

fun arrival(mine: Boolean, cancelled: Boolean, work: Work, otherHasBegun: Boolean): Arrival = when {
    mine && !cancelled -> Arrival.NORMAL
    !work.begun -> Arrival.TOO_LATE
    otherHasBegun -> Arrival.KEEP_BOTH
    else -> Arrival.GIVE_BACK
}

/** The code that the office gives to a technician. No letters or digits that look alike. */
object SignInCode {
    private const val LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 8

    fun make(random: SecureRandom = SecureRandom()) = String(CharArray(LENGTH) { LETTERS[random.nextInt(LETTERS.length)] })

    fun show(code: String) = code.chunked(4).joinToString("-")

    /** What someone typed, without spaces, dashes or small letters. Null when it cannot be a code. */
    fun read(typed: String): String? =
        westernDigits(typed).uppercase().filter { it.isLetterOrDigit() }.takeIf { code -> code.length == LENGTH && code.all { it in LETTERS } }
}

fun sha256(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

val fileName = Regex("[0-9a-f]{64}")

/**
 * The address of the office computer, as a technician types it. Null when it cannot be used.
 *
 * Plain http is allowed only inside a building, where the address is a private one. Over the internet it must be https,
 * because the reports hold people's names, phones and signatures.
 */
fun officeAddress(typed: String): String? {
    val text = westernDigits(typed).trim().trimEnd('/')
    val withScheme = if ("://" in text) text else if (isPrivate(text.substringBefore('/').substringBeforeLast(':'))) "http://$text" else "https://$text"
    val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
    val host = uri.host?.takeIf { '.' in it || it == "localhost" } ?: return null
    if (uri.userInfo != null || uri.query != null || uri.fragment != null || uri.path.orEmpty().trim('/').isNotEmpty()) return null
    val safe = uri.scheme == "https" || uri.scheme == "http" && isPrivate(host)
    return if (safe) withScheme else null
}

private fun isPrivate(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".local")) return true
    val parts = host.split('.').map { it.toIntOrNull()?.takeIf { part -> part in 0..255 } ?: return false }
    if (parts.size != 4) return false
    return parts[0] == 10 || parts[0] == 127 || parts[0] == 192 && parts[1] == 168 || parts[0] == 172 && parts[1] in 16..31
}
