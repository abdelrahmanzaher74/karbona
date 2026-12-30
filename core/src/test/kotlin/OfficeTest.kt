package io.github.abdelrahmanzaher74.karbona.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OfficeTest {
    @Test
    fun plainHttpOnlyInsideTheBuilding() {
        mapOf(
            "192.168.1.5:8080" to "http://192.168.1.5:8080",
            "١٩٢.١٦٨.١.٥:٨٠٨٠" to "http://192.168.1.5:8080",
            "http://10.0.2.2:8080/" to "http://10.0.2.2:8080",
            "172.16.0.9" to "http://172.16.0.9",
            "office.local:8080" to "http://office.local:8080",
            "visits.example.com" to "https://visits.example.com",
            "https://visits.example.com:444" to "https://visits.example.com:444",
        ).forEach { (typed, address) -> assertEquals(typed, address, officeAddress(typed)) }
        listOf(
            "http://visits.example.com", "http://8.8.8.8:8080", "http://172.32.0.1", "http://192.168.1.5.example.com", "ftp://192.168.1.5",
            "http://user:word@192.168.1.5", "http://192.168.1.5@example.com", "https://example.com/other", "", "   ", "http://",
        ).forEach { assertNull(it, officeAddress(it)) }
    }

    @Test
    fun codesCanBeReadOutOnThePhone() {
        repeat(200) {
            val code = SignInCode.make()
            assertEquals(code, SignInCode.read(" ${SignInCode.show(code).lowercase()} "))
        }
        listOf("", "ABCD-EFG", "ABCD-EFG0", "ABCD-EFGHJ", "ابجد-ABCD").forEach { assertNull(it, SignInCode.read(it)) }
        assertNotNull(SignInCode.read("ABCD ٢٣٤٥"))
    }

    @Test
    fun workThatWasDoneIsNeverThrownAway() {
        val done = Work().start(1).finish(null, "خرج", 2)
        assertEquals(Arrival.NORMAL, arrival(mine = true, cancelled = false, work = Work(), otherHasBegun = false))
        assertEquals(Arrival.GIVE_BACK, arrival(mine = false, cancelled = false, work = done, otherHasBegun = false))
        assertEquals(Arrival.GIVE_BACK, arrival(mine = true, cancelled = true, work = done, otherHasBegun = false))
        assertEquals(Arrival.KEEP_BOTH, arrival(mine = false, cancelled = false, work = done, otherHasBegun = true))
        assertEquals(Arrival.TOO_LATE, arrival(mine = false, cancelled = false, work = Work().leave(1), otherHasBegun = false))
    }
}
