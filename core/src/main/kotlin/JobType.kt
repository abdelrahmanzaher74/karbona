package io.github.abdelrahmanzaher74.karbona.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One line of a checklist. The id is saved with the answers, so it must never change. */
data class CheckLine(val id: String, val words: Words)

data class ReadingLine(val id: String, val words: Words, val unit: String)

private fun check(id: String, ar: String, en: String) = CheckLine(id, Words(ar, en))
private fun reading(id: String, ar: String, en: String, unit: String) = ReadingLine(id, Words(ar, en), unit)

/** What kind of job a visit is. The checklist and the readings come from it. */
@Serializable
enum class JobType(val words: Words, val checks: List<CheckLine>, val readings: List<ReadingLine>) {
    @SerialName("ac_service")
    AC_SERVICE(
        Words("صيانة تكييف", "AC service"),
        listOf(
            check("filters", "غسيل الفلاتر", "Filters washed"),
            check("indoor", "غسيل الوحدة الداخلية", "Indoor unit washed"),
            check("outdoor", "غسيل الوحدة الخارجية", "Outdoor unit washed"),
            check("drain", "تسليك الصرف", "Drain is clear"),
            check("gas", "قياس ضغط الفريون", "Refrigerant pressure measured"),
            check("wiring", "مراجعة الكهربا والتوصيلات", "Power and wiring checked"),
            check("cooling", "تجربة التبريد 10 دقايق", "Cooling tried for 10 minutes"),
        ),
        listOf(
            reading("pressure", "ضغط الفريون", "Refrigerant pressure", "PSI"),
            reading("current", "سحب الكباس", "Compressor current", "A"),
            reading("air", "حرارة الهوا الطالع", "Air coming out", "°C"),
        ),
    ),

    @SerialName("ac_install")
    AC_INSTALL(
        Words("تركيب تكييف", "AC installation"),
        listOf(
            check("place", "المكان متفق عليه مع العميل", "Place agreed with the customer"),
            check("level", "الوحدة الداخلية على الميزان", "Indoor unit is level"),
            check("bracket", "حامل الوحدة الخارجية ثابت", "Outdoor bracket is firm"),
            check("vacuum", "تفريغ المواسير", "Pipes vacuumed"),
            check("leak", "مفيش تسريب", "No leaks"),
            check("drain", "الصرف نازل صح", "Drain runs well"),
            check("cooling", "تجربة التبريد 10 دقايق", "Cooling tried for 10 minutes"),
            check("clean", "المكان نضيف بعد الشغل", "Place left clean"),
        ),
        listOf(
            reading("pipes", "طول المواسير", "Pipe length", "m"),
            reading("pressure", "ضغط الفريون", "Refrigerant pressure", "PSI"),
            reading("current", "سحب الكباس", "Compressor current", "A"),
        ),
    ),

    @SerialName("camera_service")
    CAMERA_SERVICE(
        Words("صيانة كاميرات", "Camera service"),
        listOf(
            check("lens", "تنضيف العدسات", "Lenses cleaned"),
            check("picture", "الصورة واضحة ليل ونهار", "Picture is clear, day and night"),
            check("recording", "التسجيل شغال على الهارد", "Recording to the hard disk works"),
            check("clock", "الساعة والتاريخ مظبوطين", "Date and time are right"),
            check("power", "الباور والتوصيلات سليمة", "Power and connectors are sound"),
            check("mobile", "المشاهدة من الموبايل شغالة", "Watching from the phone works"),
        ),
        listOf(
            reading("cameras", "كاميرات شغالة", "Cameras working", ""),
            reading("days", "أيام التسجيل المحفوظة", "Days of recording kept", ""),
        ),
    ),

    @SerialName("camera_install")
    CAMERA_INSTALL(
        Words("تركيب كاميرات", "Camera installation"),
        listOf(
            check("angles", "الزوايا متفق عليها مع العميل", "Angles agreed with the customer"),
            check("fixed", "الكاميرات ثابتة ومحمية من الميه", "Cameras are firm and safe from rain"),
            check("cables", "السلك متداري ومترقم", "Cables are covered and numbered"),
            check("recording", "التسجيل شغال على الهارد", "Recording to the hard disk works"),
            check("password", "العميل غيّر الباسورد بنفسه", "The customer set a new password"),
            check("mobile", "المشاهدة من الموبايل شغالة", "Watching from the phone works"),
            check("clean", "المكان نضيف بعد الشغل", "Place left clean"),
        ),
        listOf(
            reading("cameras", "عدد الكاميرات", "Number of cameras", ""),
            reading("cable", "طول السلك", "Cable used", "m"),
        ),
    ),

    @SerialName("network_service")
    NETWORK_SERVICE(
        Words("صيانة شبكة", "Network service"),
        listOf(
            check("router", "الراوتر واللمبات سليمة", "Router and its lights are fine"),
            check("cables", "اختبار السلك والمخارج", "Cables and sockets tested"),
            check("wifi", "الواي فاي واصل لكل المكان", "Wi-Fi reaches the whole place"),
            check("update", "تحديث الراوتر", "Router updated"),
            check("speed", "قياس السرعة قدام العميل", "Speed measured with the customer"),
        ),
        listOf(
            reading("download", "سرعة التحميل", "Download speed", "Mbps"),
            reading("upload", "سرعة الرفع", "Upload speed", "Mbps"),
            reading("signal", "قوة الإشارة", "Signal strength", "dBm"),
        ),
    ),

    @SerialName("network_install")
    NETWORK_INSTALL(
        Words("تركيب شبكة", "Network installation"),
        listOf(
            check("place", "مكان الأجهزة متفق عليه", "Place of the devices agreed"),
            check("cables", "السلك متداري ومترقم", "Cables are covered and numbered"),
            check("sockets", "كل مخرج متجرب", "Every socket tested"),
            check("password", "العميل اختار باسورد الواي فاي", "The customer chose the Wi-Fi password"),
            check("wifi", "الواي فاي واصل لكل المكان", "Wi-Fi reaches the whole place"),
            check("clean", "المكان نضيف بعد الشغل", "Place left clean"),
        ),
        listOf(
            reading("points", "عدد المخارج", "Number of sockets", ""),
            reading("cable", "طول السلك", "Cable used", "m"),
            reading("download", "سرعة التحميل", "Download speed", "Mbps"),
        ),
    ),

    /** Also what an older phone shows for a job type it does not know yet. */
    @SerialName("other")
    OTHER(
        Words("شغل تاني", "Other job"),
        listOf(
            check("seen", "المشكلة اتشافت مع العميل", "Problem seen with the customer"),
            check("tried", "الجهاز متجرب قدام العميل", "Tried in front of the customer"),
            check("clean", "المكان نضيف بعد الشغل", "Place left clean"),
        ),
        emptyList(),
    ),
}
