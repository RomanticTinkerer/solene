package com.solene.app.data.partner

data class PartnerTip(val title: String, val body: String)

/**
 * Two to four things the partner can do today, most relevant first.
 * [phase] is 1 to 3 or null, as in FertilityRules. [symptoms] are day log chip labels ("Cramps", "Poor sleep"), any case.
 */
fun partnerTips(
    onPeriod: Boolean,
    cycleDay: Int?,
    phase: Int?,
    daysUntilPeriod: Int?,
    symptoms: Set<String>,
    pregnancyWeek: Int?,
): List<PartnerTip> {
    val pregnant = pregnancyWeek != null
    val shared = symptoms.mapTo(HashSet()) { it.lowercase() }
    val periodSoon = !onPeriod && daysUntilPeriod != null && daysUntilPeriod in 1..5
    val tips = buildList {
        when {
            pregnancyWeek != null -> add(trimesterTip(pregnancyWeek))
            onPeriod -> add(if (cycleDay != null && cycleDay <= 2) COMFORT_EARLY else COMFORT)
            periodSoon -> add(periodSoonTip(daysUntilPeriod!!))
            phase == 2 -> add(FERTILE)
        }
        SYMPTOM_TIPS.forEach { (labels, tip) ->
            if (labels.any { it.lowercase() in shared }) add(if (pregnant) PREGNANT_TIPS[tip] ?: tip else tip)
        }
        when {
            pregnant -> add(ASK_PREGNANT)
            onPeriod -> { add(CHORES); add(MOOD) }
            periodSoon -> add(STOCK_UP)
        }
    }.distinct().take(4)
    return if (tips.size >= 2) tips else (tips + FALLBACK).distinct().take(2)
}

private fun trimesterTip(week: Int) = when {
    week <= 13 -> PartnerTip(
        "The early weeks",
        "Tiredness and nausea are common now. Take over the cooking if smells bother them, let them rest, and let them decide when to tell people.",
    )
    week <= 27 -> PartnerTip(
        "The middle stretch",
        "Lots of people get some energy back around now. It's a good time to ask if they'd like you at the next appointment and to sort out the practical stuff together.",
    )
    else -> PartnerTip(
        "The last stretch",
        "Bending, carrying and sleeping all get harder now. Do the lifting, help with shoes and socks, and keep your phone on and charged.",
    )
}

private fun periodSoonTip(days: Int) = PartnerTip(
    "Their period is close",
    (if (days == 1) "It's due tomorrow. " else "It's due in about $days days. ") +
        "Some people feel more tired, achy or on edge before it starts, so go easy and keep plans light.",
)

private val COMFORT = PartnerTip(
    "Help them get comfy",
    "Bring a heat pad or hot water bottle, a blanket, and the painkillers they already use, before they have to ask.",
)
private val COMFORT_EARLY = COMFORT.copy(
    body = COMFORT.body + " The first day or two are often the hardest.",
)
private val CHORES = PartnerTip(
    "Take something off their plate",
    "Cook dinner, do the dishes, run the errand. A warm meal and a snack they like go a long way.",
)
private val MOOD = PartnerTip(
    "Don't take the mood personally",
    "If they're short with you, give them some room and stay kind. Listen more than you fix, and never blame how they feel on their cycle out loud.",
)
private val STOCK_UP = PartnerTip(
    "Stock up",
    "Check there's a heat pad, their usual period products and a few snacks they like at home.",
)
private val FERTILE = PartnerTip(
    "Fertile window",
    "They're in the fertile window of their cycle right now. What that means for the two of you is something to talk about together.",
)
private val ASK_PREGNANT = PartnerTip(
    "Ask, don't guess",
    "Every pregnancy is different, and what helps can change week to week. Ask what would make this week easier, then keep asking.",
)
private val FALLBACK = listOf(
    PartnerTip("Just ask", "Not sure what they need today? Ask them. \"Anything I can do?\" beats guessing."),
    PartnerTip("Little things count", "A cup of tea, a hug, or doing a chore before they have to ask."),
)

private val PAIN = PartnerTip(
    "Help with the aches",
    "Heat on the belly or lower back helps a lot of people, and so can a warm bath or a slow walk. If the pain is severe or not like their usual, suggest they see a doctor.",
)
private val HEADACHE = PartnerTip(
    "Go easy on the headache",
    "Keep things quiet and dim, bring water, and put loud plans on hold. If headaches are severe or new for them, suggest they see a doctor.",
)
private val SWELLING = PartnerTip(
    "Feet up",
    "Help them put their feet up and keep water nearby. Sudden swelling in the face or hands is worth a call to their doctor.",
)

// Same order as the tips should show. Keys are the day log chip labels.
private val SYMPTOM_TIPS = listOf(
    setOf("Cramps", "Backache") to PAIN,
    setOf("Headache") to HEADACHE,
    setOf("Nausea") to PartnerTip(
        "Settle their stomach",
        "Plain snacks like crackers or toast, cold water or ginger tea, and fewer strong smells in the kitchen.",
    ),
    setOf("Tired", "Low motivation") to PartnerTip(
        "They're running low",
        "Let them rest without feeling guilty about it. Take over the evening jobs and keep plans small.",
    ),
    setOf("Irritable", "Sad", "Anxious") to MOOD,
    setOf("Insomnia", "Poor sleep") to PartnerTip(
        "Help them sleep",
        "Keep the bedroom cool and dark, and take the early morning jobs so they can sleep in.",
    ),
    setOf("Bloating") to PartnerTip(
        "Bloating",
        "Comfy clothes, warm drinks and lighter meals help. Skip any jokes about it.",
    ),
    setOf("Breast tenderness") to PartnerTip(
        "Gentle hugs",
        "Their chest may be sore, so go easy with hugs and ask before touching.",
    ),
    setOf("Heartburn") to PartnerTip(
        "Ease the heartburn",
        "Smaller meals, less spicy or greasy food, and an extra pillow so they sleep a bit propped up.",
    ),
    setOf("Swelling") to SWELLING,
    setOf("Hot flashes", "Night sweats") to PartnerTip(
        "Keep things cool",
        "A fan, a lighter blanket and a cold drink within reach.",
    ),
    setOf("Cravings") to PartnerTip(
        "Snack run",
        "Bring them the thing they're craving. No comments needed.",
    ),
)

// Pain and swelling mean something different in pregnancy, so these point to the midwife.
private val PREGNANT_TIPS = mapOf(
    PAIN to PartnerTip(
        "Take pain seriously",
        "Cramps or pain in pregnancy are worth a call to their midwife or doctor, especially if it's strong, keeps coming back, or comes with bleeding.",
    ),
    HEADACHE to HEADACHE.copy(
        body = "Keep things quiet and dim and bring water. A headache that's bad or won't go away in pregnancy is worth a call to their midwife or doctor.",
    ),
    SWELLING to SWELLING.copy(
        body = "Help them put their feet up and keep water nearby. Sudden swelling in the face, hands or feet in pregnancy is worth a call to their midwife or doctor.",
    ),
)
