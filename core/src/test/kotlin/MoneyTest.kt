package io.github.abdelrahmanzaher74.karbona.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun readsWhatPeopleType() {
        mapOf(
            "1250" to 125_000L, "1,250.5" to 125_050L, "١٢٥٠٫٥٠" to 125_050L, "١٬٢٥٠" to 125_000L, "۱۲" to 1_200L,
            " 7 " to 700L, "0.05" to 5L, ".5" to 50L, "12." to 1_200L, "0" to 0L,
        ).forEach { (typed, piastres) -> assertEquals(typed, Money(piastres), Money.parse(typed)) }
    }

    @Test
    fun refusesWhatIsNotAnAmount() {
        listOf("", " ", ".", "-5", "abc", "1.234", "1.2.3", "10 جنيه", "1234567890").forEach { assertNull(it, Money.parse(it)) }
    }

    @Test
    fun writesAmounts() {
        assertEquals("0", Money.ZERO.number())
        assertEquals("999", Money(99_900).number())
        assertEquals("1,250.05", Money(125_005).number())
        assertEquals("1,234,567", Money(123_456_700).number())
        assertEquals("-1,000.50", Money(-100_050).number())
        assertEquals("1,250 ج.م", Money(125_000).text(Language.AR))
        assertEquals("EGP 1,250", Money(125_000).text(Language.EN))
    }

    @Test
    fun aHundredSmallAmountsAddUpExactly() {
        assertEquals(Money(1_000), (1..100).fold(Money.ZERO) { sum, _ -> sum + Money(10) })
    }

    @Test
    fun partsCanBeSoldByTheMetre() {
        assertEquals(Money(15_625), Quantity.parse("12.5")!! * Money(1_250))
        assertEquals(Money(333), Quantity.parse("0.33")!! * Money(1_010)) // 333.3
        assertEquals(Money(3), Quantity.parse("0.5")!! * Money(5)) // 2.5 goes up
        assertEquals(listOf("1", "12.5", "0.25"), listOf("1", "12.50", "٠٫٢٥").map { Quantity.parse(it)!!.number() })
        assertNull(Quantity.parse("0"))
    }

    @Test
    fun addsUpAVisit() {
        val work = Work(
            parts = listOf(Part("a", "Cable", Quantity(1_250), Money(1_250)), Part("b", "Plug", Quantity(400), Money(3_500))),
            labour = Money(30_000), collected = Money(50_000),
        )
        assertEquals(Money(29_625), work.partsTotal)
        assertEquals(Money(59_625), work.total)
        assertEquals(Money(9_625), work.left)
    }
}
