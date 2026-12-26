package com.pingmee.app.ui.theme

import java.text.Normalizer
import java.util.Locale

/**
 * Presentation-only icon classification. No DB columns, sync payloads, permissions
 * or network lookups. Category semantics and schedule behavior stay unchanged.
 */
internal object ReminderIconKeys {
    const val PREFIX = "category:"

    val keys: Set<String> = setOf(
        "admission",
        "alarm",
        "appointment",
        "assignment",
        "bank",
        "bike",
        "birthday",
        "bus",
        "call",
        "car",
        "caregiving",
        "celebration",
        "checkup",
        "children",
        "class",
        "cleaning",
        "client",
        "cooking",
        "deadline",
        "delivery",
        "dentist",
        "doctor",
        "documents",
        "electricity_bill",
        "email",
        "event",
        "exam",
        "eye_care",
        "family",
        "family_meal",
        "family_visit",
        "festival",
        "flight",
        "focus",
        "follow_up",
        "fuel",
        "gardening",
        "gift",
        "graduation",
        "grocery",
        "gym",
        "habit",
        "home_repair",
        "homework",
        "hospital",
        "hotel",
        "important",
        "insurance",
        "internet_bill",
        "interview",
        "invitation",
        "lab_test",
        "laundry",
        "library",
        "loan_emi",
        "location",
        "medicine",
        "meditation",
        "meeting",
        "message",
        "nutrition",
        "office",
        "online_course",
        "parents",
        "party",
        "passport",
        "payment",
        "pet_care",
        "physiotherapy",
        "presentation",
        "project",
        "reading",
        "religious_observance",
        "rent",
        "report",
        "revision",
        "running",
        "savings",
        "school_pickup",
        "shared_task",
        "shopping",
        "skincare",
        "sleep",
        "study",
        "task",
        "tax",
        "taxi",
        "train",
        "trip",
        "vaccination",
        "vehicle_service",
        "video_call",
        "walking",
        "water",
        "water_bill",
        "wedding",
        "wedding_anniversary",
        "work",
        "work_anniversary",
        "yoga",
    )

    private fun normalized(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ")
            .trim()

    private val aliases = mapOf(
        "medicine" to listOf("medicines", "medication", "medications", "take pills", "prescription", "दवा", "दवाई", "दवाईयां", "दवाइयाँ", "औषधि"),
        "birthday" to listOf("birth day", "जन्मदिन", "जन्म दिवस"),
        "meeting" to listOf("meetings", "conference", "बैठक", "मीटिंग"),
        "grocery" to listOf("groceries", "grocery shopping", "ration", "किराना", "राशन"),
        "doctor" to listOf("doctor visit", "डॉक्टर", "चिकित्सक"),
        "hospital" to listOf("अस्पताल", "हॉस्पिटल"),
        "gym" to listOf("workout", "work out", "जिम", "कसरत"),
        "study" to listOf("studies", "पढ़ाई", "अध्ययन"),
        "train" to listOf("railway", "रेल", "ट्रेन"),
        "payment" to listOf("pay bill", "भुगतान", "पेमेंट"),
        "electricity_bill" to listOf("power bill", "बिजली बिल", "बिजली का बिल"),
        "water_bill" to listOf("पानी का बिल", "जल बिल"),
        "internet_bill" to listOf("wifi bill", "broadband bill", "इंटरनेट बिल"),
        "loan_emi" to listOf("emi", "loan payment", "ईएमआई"),
        "family" to listOf("परिवार", "फैमिली"),
        "parents" to listOf("माता पिता", "माँ पापा", "मम्मी पापा"),
        "school_pickup" to listOf("pick up from school", "school pick up", "स्कूल से लाना"),
        "children" to listOf("बच्चे", "बच्चों"),
        "family_visit" to listOf("visit family", "परिवार से मिलना"),
        "pet_care" to listOf("pet", "पालतू"),
        "appointment" to listOf("appointments", "अपॉइंटमेंट"),
        "checkup" to listOf("check up", "health checkup", "चेकअप"),
        "vaccination" to listOf("vaccine", "टीका", "टीकाकरण"),
        "lab_test" to listOf("blood test", "लैब टेस्ट", "खून की जांच"),
        "eye_care" to listOf("eye exam", "eye checkup", "आँखों की जांच"),
        "dentist" to listOf("dental", "दाँत", "दांत"),
        "physiotherapy" to listOf("physio", "फिजियोथेरेपी"),
        "interview" to listOf("इंटरव्यू", "साक्षात्कार"),
        "exam" to listOf("exams", "परीक्षा", "एग्जाम"),
        "homework" to listOf("होमवर्क", "गृहकार्य"),
        "revision" to listOf("revise", "रिवीजन"),
        "reading" to listOf("read book", "किताब पढ़ना"),
        "library" to listOf("लाइब्रेरी", "पुस्तकालय"),
        "flight" to listOf("हवाई यात्रा", "फ्लाइट"),
        "bus" to listOf("बस"),
        "taxi" to listOf("cab", "टैक्सी"),
        "car" to listOf("कार", "गाड़ी"),
        "bike" to listOf("motorcycle", "बाइक"),
        "trip" to listOf("travel", "यात्रा"),
        "hotel" to listOf("होटल"),
        "passport" to listOf("पासपोर्ट"),
        "fuel" to listOf("petrol", "diesel", "पेट्रोल", "डीजल"),
        "vehicle_service" to listOf("car service", "bike service", "गाड़ी सर्विस"),
        "shopping" to listOf("shop", "खरीदारी"),
        "cooking" to listOf("cook", "खाना बनाना"),
        "laundry" to listOf("wash clothes", "कपड़े धोना"),
        "cleaning" to listOf("clean house", "सफाई"),
        "gardening" to listOf("garden", "बागवानी"),
        "home_repair" to listOf("repair house", "घर की मरम्मत"),
        "walking" to listOf("walk", "टहलना", "सैर"),
        "running" to listOf("jogging", "run", "दौड़"),
        "yoga" to listOf("योग"),
        "meditation" to listOf("meditate", "ध्यान"),
        "sleep" to listOf("सोना", "नींद"),
        "nutrition" to listOf("diet", "पोषण"),
        "skincare" to listOf("skin care", "त्वचा की देखभाल"),
        "water" to listOf("drink water", "पानी पीना"),
        "habit" to listOf("आदत"),
        "focus" to listOf("pomodoro", "फोकस"),
        "alarm" to listOf("अलार्म"),
        "call" to listOf("phone call", "फोन करना", "कॉल"),
        "email" to listOf("e mail", "ईमेल"),
        "message" to listOf("मैसेज", "संदेश"),
        "deadline" to listOf("due date", "डेडलाइन"),
        "follow_up" to listOf("followup", "फॉलो अप"),
        "video_call" to listOf("zoom call", "video meeting", "वीडियो कॉल"),
        "presentation" to listOf("प्रेजेंटेशन"),
        "project" to listOf("प्रोजेक्ट"),
        "report" to listOf("रिपोर्ट"),
        "office" to listOf("ऑफिस", "कार्यालय"),
        "client" to listOf("क्लाइंट"),
        "delivery" to listOf("डिलीवरी"),
        "class" to listOf("कक्षा", "क्लास"),
        "assignment" to listOf("असाइनमेंट"),
        "online_course" to listOf("ऑनलाइन कोर्स"),
        "admission" to listOf("दाखिला", "एडमिशन"),
        "documents" to listOf("document", "कागजात", "दस्तावेज़"),
        "location" to listOf("स्थान"),
        "bank" to listOf("बैंक"),
        "insurance" to listOf("बीमा"),
        "tax" to listOf("कर भुगतान", "टैक्स"),
        "rent" to listOf("किराया"),
        "savings" to listOf("बचत"),
        "wedding_anniversary" to listOf("anniversary", "marriage anniversary", "शादी की सालगिरह", "विवाह वर्षगांठ"),
        "work_anniversary" to listOf("job anniversary", "कार्य वर्षगांठ"),
        "wedding" to listOf("marriage", "शादी", "विवाह"),
        "festival" to listOf("त्योहार"),
        "religious_observance" to listOf("puja", "pooja", "prayer", "पूजा"),
        "graduation" to listOf("दीक्षांत समारोह"),
        "gift" to listOf("उपहार", "गिफ्ट"),
        "invitation" to listOf("निमंत्रण"),
        "celebration" to listOf("उत्सव"),
        "party" to listOf("पार्टी"),
        "event" to listOf("कार्यक्रम"),
        "important" to listOf("ज़रूरी", "जरूरी", "महत्वपूर्ण"),
        "shared_task" to listOf("family assignment", "साझा काम"),
        "caregiving" to listOf("देखभाल"),
        "family_meal" to listOf("family dinner", "family lunch", "परिवार के साथ भोजन"),
        "work" to listOf("office work", "काम"),
        "task" to listOf("reminder", "कार्य"),
    )

    // Longest whole phrase wins: "water bill" before "water", "video call"
    // before "call". Generic task/other must not swallow concrete categories.
    private val phrases = keys.flatMap { key ->
        (listOf(key.replace('_', ' ')) + aliases[key].orEmpty())
            .map { normalized(it) to key }
    }.filter { it.first.isNotBlank() }
        .sortedWith(compareByDescending<Pair<String, String>> { it.first.length }.thenBy { it.second })

    fun resolve(category: String, eventCategory: String? = null, title: String = ""): String {
        val stable = normalized(category).replace(' ', '_')
        val event = normalized(eventCategory.orEmpty())
        // Explicit occasion categories take precedence over cosmetic title matching.
        val explicit = when (stable) {
            "birthday" -> "birthday"
            "anniversary" -> if (event == "work") "work_anniversary" else "wedding_anniversary"
            else -> stable.takeIf { it in keys && it !in setOf("task", "event", "work", "study", "family") }
        }
        if (explicit != null) return PREFIX + explicit
        val titleWords = " ${normalized(title)} "
        val matched = phrases.firstOrNull { (phrase, key) ->
            key !in setOf("task", "work", "event", "important") && titleWords.contains(" $phrase ")
        }?.second
        val fallback = when (stable) {
            "event" -> "event"
            "work" -> "work"
            "health" -> "doctor"
            "fitness" -> "gym"
            "study" -> "study"
            "bills" -> "payment"
            "family" -> "family"
            else -> "task"
        }
        return PREFIX + (matched ?: fallback)
    }
}
