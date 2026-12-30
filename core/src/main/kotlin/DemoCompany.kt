package io.github.abdelrahmanzaher74.karbona.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** A company that does not exist, so anyone can try the app without an office. Its phone numbers cannot be real ones. */
class DemoCompany(private val language: Language, private val today: LocalDate, private val zone: ZoneId) {
    private fun say(ar: String, en: String) = if (language == Language.AR) ar else en
    private fun time(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    val company = Company(say("شركة كربونة التجريبية", "Karbona Demo Company"), "0199 555 0100", say("شارع التجربة، القاهرة", "Demo Street, Cairo"))
    val technician = Technician("demo-technician", say("ياسر حمدي", "Yasser Hamdy"))

    private val home = Customer("demo-home", say("أ. سامح فؤاد", "Sameh Fouad"), "0199 555 0111", say("12 شارع النخيل، مصر الجديدة، الدور 3", "12 Nakheel Street, Heliopolis, floor 3"))
    private val pharmacy = Customer("demo-pharmacy", say("صيدلية د. مروة", "Dr. Marwa's Pharmacy"), "0199 555 0122", say("48 شارع المحطة، الدقي", "48 Mahatta Street, Dokki"))
    private val office = Customer("demo-office", say("مكتب هالة منصور للمحاسبة", "Hala Mansour Accounting"), "0199 555 0133", say("7 ميدان الجامع، مدينة نصر، شقة 14", "7 Gamea Square, Nasr City, flat 14"))
    private val cafe = Customer("demo-cafe", say("كافيه على الناصية", "Corner Café"), "0199 555 0144", say("ناصية شارع البحر، المعادي", "Corner of Bahr Street, Maadi"))

    private val split = Device("demo-split", say("سبليت 1.5 حصان", "1.5 HP split unit"), say("أوضة المعيشة", "Living room"), "SP15-20418")
    private val recorder = Device("demo-dvr", say("جهاز تسجيل 8 كاميرات", "8-camera recorder"), say("ورا الكاشير", "Behind the till"), "DVR8-7731")
    private val router = Device("demo-router", say("راوتر وسويتش 8 مخارج", "Router and 8-port switch"), say("المدخل", "Entrance"), "SW8-1190")

    fun visits(): List<VisitUpdate> = listOf(
        VisitUpdate(
            Visit("demo-1", 1041, office, router, JobType.NETWORK_SERVICE, time(today, 8, 30), say("النت بيقطع كل شوية", "The internet keeps dropping")),
            revision = 4,
            work = Work(
                state = VisitState.DONE, leftAt = time(today, 8, 5), startedAt = time(today, 8, 34), endedAt = time(today, 9, 20),
                checks = JobType.NETWORK_SERVICE.checks.associate { it.id to CheckAnswer.OK },
                readings = mapOf("download" to "62", "upload" to "14", "signal" to "-51"),
                notes = say("السلك بين الراوتر والسويتش كان مقطوع من جوه. اتغير.", "The cable between the router and the switch was broken inside. Replaced."),
                parts = listOf(Part("demo-part-1", say("سلك Cat6 متر ونص", "Cat6 cable, 1.5 m"), Quantity.ONE, Money(6_000))),
                labour = Money(25_000), collected = Money(31_000),
                unsigned = say("صاحبة المكتب كانت في اجتماع", "The owner was in a meeting"),
            ),
        ),
        VisitUpdate(Visit("demo-2", 1042, home, split, JobType.AC_SERVICE, time(today, 10, 30), say("بيبرد ضعيف من أسبوع", "Weak cooling for a week"))),
        VisitUpdate(Visit("demo-3", 1043, pharmacy, recorder, JobType.CAMERA_SERVICE, time(today, 13, 0), say("كاميرا الباب مش بتسجل", "The door camera does not record"))),
        VisitUpdate(Visit("demo-4", 1044, cafe, null, JobType.CAMERA_INSTALL, time(today.plusDays(1), 11, 0), say("4 كاميرات، اتنين جوه واتنين بره", "4 cameras, two inside and two outside"))),
    )

    fun past(): List<PastVisit> = listOf(
        PastVisit(
            Visit("demo-past-1", 874, home, split, JobType.AC_SERVICE, time(today.minusDays(171), 12)),
            say("محمود السيد", "Mahmoud El-Sayed"),
            Work(
                state = VisitState.DONE, startedAt = time(today.minusDays(171), 12, 10), endedAt = time(today.minusDays(171), 13, 25),
                checks = JobType.AC_SERVICE.checks.associate { it.id to CheckAnswer.OK } + ("gas" to CheckAnswer.PROBLEM),
                readings = mapOf("pressure" to "52", "current" to "6.8", "air" to "15"),
                notes = say("الفريون كان ناقص واتزود لحد 68. لو نقص تاني يبقى فيه تسريب.", "Refrigerant was low and topped up to 68. If it drops again, there is a leak."),
                parts = listOf(Part("demo-part-2", say("فريون R410 نص كيلو", "R410 refrigerant, half a kilo"), Quantity.ONE, Money(45_000))),
                labour = Money(30_000), collected = Money(75_000),
            ),
        ),
        PastVisit(
            Visit("demo-past-2", 655, home, split, JobType.AC_INSTALL, time(today.minusDays(540), 11)),
            technician.name,
            Work(
                state = VisitState.DONE, startedAt = time(today.minusDays(540), 11, 5), endedAt = time(today.minusDays(540), 14, 40),
                checks = JobType.AC_INSTALL.checks.associate { it.id to CheckAnswer.OK },
                readings = mapOf("pipes" to "4", "pressure" to "70", "current" to "6.1"),
                labour = Money(90_000), collected = Money(90_000),
            ),
        ),
        PastVisit(
            Visit("demo-past-3", 990, pharmacy, recorder, JobType.CAMERA_SERVICE, time(today.minusDays(64), 16)),
            say("محمود السيد", "Mahmoud El-Sayed"),
            Work(
                state = VisitState.STOPPED, startedAt = time(today.minusDays(64), 16, 15), endedAt = time(today.minusDays(64), 16, 50),
                reason = StopReason.NEEDS_PART, reasonNote = say("الهارد تالف، محتاج 2 تيرا", "The hard disk is damaged, it needs a 2 TB one"),
                checks = mapOf("lens" to CheckAnswer.OK, "recording" to CheckAnswer.PROBLEM),
                readings = mapOf("cameras" to "7"),
            ),
        ),
    )
}
