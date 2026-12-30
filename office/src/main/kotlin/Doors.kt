package io.github.abdelrahmanzaher74.karbona.office

import io.github.abdelrahmanzaher74.karbona.core.SignInCode
import io.github.abdelrahmanzaher74.karbona.core.hex
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Who may open the office page, and how often someone may guess. */
class Doors(private val office: Office) {
    private val random = SecureRandom()
    private val sessions = ConcurrentHashMap<String, Long>()
    private val wrongAt = ArrayDeque<Long>()

    /** After ten wrong tries, nobody can try again for a minute. */
    val closed: Boolean
        @Synchronized get() {
            val minuteAgo = office.clock.millis() - 60_000
            while (wrongAt.isNotEmpty() && wrongAt.first() < minuteAgo) wrongAt.removeFirst()
            return wrongAt.size >= 10
        }

    @Synchronized
    fun wrong() {
        wrongAt.addLast(office.clock.millis())
    }

    fun open(password: String): String? {
        if (closed) return null
        val right = office.passwordHash()?.let { matches(password, it) } == true
        if (!right) wrong()
        return if (right) hex(ByteArray(32).also(random::nextBytes)).also { sessions[it] = office.clock.millis() + LIFE.toMillis() } else null
    }

    fun isOpen(session: String?): Boolean = session != null && (sessions[session] ?: 0) > office.clock.millis()

    fun close(session: String?) {
        session?.let(sessions::remove)
    }

    companion object {
        private val LIFE = Duration.ofHours(12)
        private const val ROUNDS = 210_000

        /** Makes a new office password and saves only what is needed to recognise it. */
        fun newPassword(office: Office): String {
            val password = SignInCode.show(SignInCode.make() + SignInCode.make().take(4))
            office.savePasswordHash(hash(password))
            return password
        }

        private fun hash(password: String): String {
            val salt = ByteArray(16).also(SecureRandom()::nextBytes)
            return "${hex(salt)}:${stretch(password, salt)}"
        }

        private fun matches(password: String, saved: String): Boolean {
            val (salt, hash) = saved.split(':')
            return MessageDigest.isEqual(stretch(password, salt.chunked(2) { it.toString().toInt(16).toByte() }.toByteArray()).toByteArray(), hash.toByteArray())
        }

        private fun stretch(password: String, salt: ByteArray): String {
            val clean = password.uppercase().filter(Char::isLetterOrDigit).toCharArray()
            if (clean.isEmpty()) return ""
            return hex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(PBEKeySpec(clean, salt, ROUNDS, 256)).encoded)
        }
    }
}
