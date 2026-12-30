package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.serialization.Serializable

/** An amount in piastres. Whole numbers only, because 0.1 + 0.2 is not 0.3 in floating point. */
@JvmInline
@Serializable
value class Money(val piastres: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(piastres + other.piastres)
    operator fun minus(other: Money) = Money(piastres - other.piastres)
    override fun compareTo(other: Money) = piastres.compareTo(other.piastres)

    /** "1,250" or "1,250.50" */
    fun number(): String {
        val sign = if (piastres < 0) "-" else ""
        val pounds = (kotlin.math.abs(piastres) / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        val rest = kotlin.math.abs(piastres) % 100
        return sign + pounds + if (rest == 0L) "" else ".${rest.toString().padStart(2, '0')}"
    }

    fun text(language: Language) = if (language == Language.AR) "${number()} ج.م" else "EGP ${number()}"

    companion object {
        val ZERO = Money(0)

        /** Reads "1250", "1,250.5" or "١٢٥٠٫٥٠". Null when it is not an amount. */
        fun parse(text: String): Money? = hundredths(text, 9)?.let(::Money)
    }
}

/** How many of a part, in hundredths, because cable is sold by the metre: 12.5 m is 1250. */
@JvmInline
@Serializable
value class Quantity(val hundredths: Long) {
    fun number(): String {
        val rest = hundredths % 100
        val tail = if (rest == 0L) "" else ".${rest.toString().padStart(2, '0').trimEnd('0')}"
        return "${hundredths / 100}$tail"
    }

    /** The price of this many, rounded to the nearest piastre. */
    operator fun times(price: Money) = Money((hundredths * price.piastres + 50) / 100)

    companion object {
        val ONE = Quantity(100)
        fun parse(text: String): Quantity? = hundredths(text, 6)?.takeIf { it > 0 }?.let(::Quantity)
    }
}

private val amount = Regex("""(\d*)(?:\.(\d{0,2}))?""")

private fun hundredths(text: String, mostDigits: Int): Long? {
    val clean = westernDigits(text).filterNot { it == ',' || it.isWhitespace() }
    val (whole, rest) = amount.matchEntire(clean)?.destructured ?: return null
    if (whole.isEmpty() && rest.isEmpty() || whole.length > mostDigits) return null
    return (whole.ifEmpty { "0" }.toLong()) * 100 + rest.padEnd(2, '0').toLong()
}
