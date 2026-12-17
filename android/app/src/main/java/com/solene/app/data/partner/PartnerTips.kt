package com.solene.app.data.partner

import com.solene.app.data.pregnancy.PregnancyDates
import java.time.LocalDate

data class PartnerTip(val title: String, val body: String)

/**
 * Two to four things the partner can do today, most relevant first, then a "Treat idea" and a "Did you know?"
 * for the current stage that change each day.
 * [phase] is 1 to 3 or null, as in FertilityRules. [symptoms] are day log chip labels ("Cramps", "Poor sleep"), any case.
 */
fun partnerTips(
    onPeriod: Boolean,
    cycleDay: Int?,
    phase: Int?,
    daysUntilPeriod: Int?,
    symptoms: Set<String>,
    pregnancyWeek: Int?,
    today: LocalDate = LocalDate.now(),
): List<PartnerTip> {
    val pregnant = pregnancyWeek != null
    val shared = symptoms.mapTo(HashSet()) { it.lowercase() }
    val periodSoon = !onPeriod && daysUntilPeriod != null && daysUntilPeriod in 0..5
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
    val practical = if (tips.size >= 2) tips else (tips + FALLBACK).distinct().take(2)
    val stage = when {
        pregnancyWeek != null -> when (PregnancyDates.trimester(pregnancyWeek)) {
            1 -> FIRST_TRIMESTER
            2 -> SECOND_TRIMESTER
            else -> THIRD_TRIMESTER
        }
        onPeriod -> if (cycleDay != null && cycleDay <= 2) PERIOD_EARLY else PERIOD_LATER
        daysUntilPeriod != null && daysUntilPeriod < 0 -> PERIOD_LATE
        (daysUntilPeriod != null && daysUntilPeriod <= 5) || phase == 3 -> BEFORE_PERIOD
        phase == 2 -> FERTILE_DAYS
        phase == 1 -> AFTER_PERIOD
        else -> ANY_DAY
    }
    // Same pick all day, a new one tomorrow.
    val day = today.toEpochDay()
    return practical + PartnerTip("Treat idea", stage.treats[day.mod(stage.treats.size)]) +
        PartnerTip("Did you know?", stage.facts[day.mod(stage.facts.size)])
}

private fun trimesterTip(week: Int) = when (PregnancyDates.trimester(week)) {
    1 -> PartnerTip(
        "The early weeks",
        "Tiredness and nausea are common now. Take over the cooking if smells bother them, let them rest, and let them decide when to tell people.",
    )
    2 -> PartnerTip(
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
    when (days) {
        0 -> "It's due today. "
        1 -> "It's due tomorrow. "
        else -> "It's due in about $days days. "
    } + "Some people feel more tired, achy or on edge before it starts, so go easy and keep plans light.",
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

private class Stage(val treats: List<String>, val facts: List<String>)

private val PERIOD_EARLY = Stage(
    treats = listOf(
        "Fill a hot water bottle and bring it over with their favourite snack.",
        "Take over dinner tonight. Make something warm they don't have to think about.",
        "Build them a nest on the sofa with every blanket and pillow you own, and put the remote within reach.",
        "Do one of the chores they usually do, without being asked, and don't mention it.",
        "Run them a warm bath and leave a cup of tea next to it.",
        "Pick up a pack of their usual period products on your way home, before they run low.",
        "Order in from their favourite place tonight. Your treat.",
        "Put on a comfort show they love and keep the snacks coming.",
    ),
    facts = listOf(
        "Period cramps come from prostaglandins, chemicals that make the muscles of the uterus squeeze to shed its lining.",
        "In a few small studies, a heat patch on the belly eased period cramps about as well as ibuprofen.",
        "Most of the bleeding usually happens in the first two or three days of a period.",
        "A whole period adds up to roughly two or three tablespoons of blood on average. It usually looks like a lot more.",
        "A period starts when progesterone drops. Oestrogen and progesterone are both at their lowest point right now.",
        "Period blood is a mix of blood and bits of the uterus lining, which is why it can look dark or have small clots.",
        "Prostaglandins can reach the gut too, which is why some people get an upset stomach on their period.",
    ),
)

private val PERIOD_LATER = Stage(
    treats = listOf(
        "Bring them breakfast in bed, or at least a coffee they didn't have to make.",
        "If they feel up to it, suggest a slow walk somewhere nice. If not, the sofa is fine too.",
        "Cook their favourite comfort meal tonight and do the washing up after.",
        "Change the sheets so they get into a fresh bed tonight.",
        "Take a job off their list this week, like the food shop or that phone call they keep putting off.",
        "Pick up their favourite chocolate on your way home.",
        "Watch that film they've wanted to see for ages, the one you keep dodging.",
        "Book them a massage, or give them one yourself if they'd like that.",
    ),
    facts = listOf(
        "Oestrogen is already starting to rise again before the period has even finished.",
        "The lining that's being shed grows back over the next couple of weeks, a little thicker each day.",
        "A period usually lasts somewhere between two and seven days.",
        "Day one of a period is day one of the cycle, so a cycle runs from the start of one period to the start of the next.",
        "Period blood often turns darker or brown as the flow slows down, because it's older by the time it leaves the body.",
        "In the ovaries, a group of follicles is already growing. Usually only one of them goes on to release an egg.",
    ),
)

private val AFTER_PERIOD = Stage(
    treats = listOf(
        "Plan something new for this week, like a class you can do together or a place you've never eaten.",
        "Ask them out on a proper date, however long you've been together.",
        "Go for a walk or a bike ride together somewhere you don't usually go.",
        "Cook a new recipe together tonight, and you take the washing up.",
        "Leave a little note where they'll find it later, like in their bag or on the bathroom mirror.",
        "Fix the small thing they keep mentioning, like the wobbly shelf or the light that's out.",
        "Plan a day out this weekend and do all the booking yourself.",
        "Make a playlist of songs that remind you of them and send it over.",
    ),
    facts = listOf(
        "Oestrogen climbs steadily in the days after a period. Plenty of people notice more energy around now, though everyone's different.",
        "The stretch from the period to ovulation is called the follicular phase. It's the part of the cycle that varies most in length.",
        "The uterus lining is rebuilding now, and by ovulation it's much thicker than it was right after the period.",
        "At puberty the ovaries hold a few hundred thousand immature eggs. Only around 400 of them will ever be released.",
        "One follicle grows faster than the rest and is the one that releases an egg. It can reach about 2 cm across first.",
        "Right after a period there's often little cervical mucus. It gets wetter and easier to notice as ovulation gets closer.",
        "Body temperature sits a little lower in this half of the cycle and only goes up after ovulation.",
    ),
)

private val FERTILE_DAYS = Stage(
    treats = listOf(
        "Plan something active together, like a swim or a long walk to somewhere with good coffee.",
        "Dress up a bit and take them somewhere nice for dinner.",
        "Tell them one specific thing you love about them today.",
        "If they've got plans with friends, offer to drive so they can enjoy the night.",
        "Pick up flowers on the way home. Supermarket ones count.",
        "Try that thing you've both talked about doing and never got round to.",
        "Plan a surprise day trip somewhere they've been wanting to go.",
        "Have their coffee ready, just how they like it, before they're up.",
    ),
    facts = listOf(
        "The fertile window is about six days long: the five days before ovulation and the day of ovulation itself.",
        "Once it's released, an egg only lives for about 12 to 24 hours.",
        "Sperm can survive in the body for up to five days, which is why the fertile window starts before ovulation.",
        "Around ovulation, cervical mucus often turns clear and stretchy, a bit like raw egg white.",
        "Ovulation is set off by a sudden surge of a hormone called LH. The egg is usually released a day or so after the surge starts.",
        "Oestrogen hits its highest point of the whole cycle just before ovulation.",
        "Some people feel a twinge low down on one side around ovulation. It has a name: mittelschmerz, German for \"middle pain\".",
    ),
)

private val BEFORE_PERIOD = Stage(
    treats = listOf(
        "Stock the kitchen with their favourite snacks, sweet and salty.",
        "Plan a quiet evening in. They pick the film, you cook.",
        "Take the early start tomorrow so they get a lie-in.",
        "Offer a back or foot rub after a long day, if they'd like one.",
        "Keep this week's plans light, and back them up if they want to bail on something.",
        "Bring home their favourite takeaway as a surprise.",
        "Tidy the house before they get home, so they walk into a calm place.",
        "Set up the comfiest spot on the sofa with a blanket and a warm drink.",
    ),
    facts = listOf(
        "After ovulation, the empty follicle turns into a small gland called the corpus luteum, which makes progesterone.",
        "Progesterone nudges body temperature up by about 0.3 to 0.5 °C (0.5 to 0.9 °F), and it stays up until the period starts.",
        "This half of the cycle, the luteal phase, usually lasts around 10 to 16 days and changes less from cycle to cycle than the first half.",
        "Progesterone makes the uterus lining thick and spongy, ready in case of a pregnancy.",
        "If there's no pregnancy, the corpus luteum breaks down after about two weeks. Progesterone falls, and that drop starts the period.",
        "The body burns a little more energy at rest in this half of the cycle, which may be part of why appetite often goes up.",
        "Feeling bloated before a period is common, because shifting hormones can make the body hold on to a bit more water.",
        "Most people who have periods notice at least one change in the days before, like sore breasts, bloating or a shift in mood.",
    ),
)

private val PERIOD_LATE = Stage(
    treats = listOf(
        "Make their favourite comfort food tonight and keep the evening easy.",
        "Check in on how they're feeling, and follow their lead.",
        "Take a chore off their list without making a thing of it.",
        "Suggest a walk together after dinner if they're up for it.",
        "Put on something funny tonight. Their pick.",
        "Bring them a hot drink and sit with them for a bit, phone away.",
        "Plan a slow weekend morning with breakfast out, your treat.",
    ),
    facts = listOf(
        "Cycles shift by a few days all the time. Stress, travel, illness and poor sleep can all delay ovulation, which pushes the period back.",
        "The time from ovulation to the period stays fairly steady, so a late period usually means ovulation happened later than usual.",
        "For adults, a cycle anywhere from about 21 to 35 days long counts as typical.",
        "Period dates in apps are predictions based on past cycles, so being off by a few days is common.",
        "Even people with regular cycles have the odd month that runs a few days long or short.",
        "A part of the brain called the hypothalamus helps run the cycle, which is one reason big changes in stress or sleep can show up as a later period.",
    ),
)

private val FIRST_TRIMESTER = Stage(
    treats = listOf(
        "Keep plain crackers or ginger biscuits by the bed for the mornings.",
        "Take over cooking anything with a strong smell, or cook it while they're out.",
        "Let them nap without anyone waking them, and handle whatever comes up.",
        "Get them a big water bottle they like and keep it filled.",
        "Set up a cosy night in with a fancy alcohol-free drink and a film of their choice.",
        "Deal with a boring job they've been putting off, like a phone call or the bins.",
        "Treat them to a soft new pair of pyjamas or slippers.",
    ),
    facts = listOf(
        "In the early weeks, the pregnancy hormone hCG roughly doubles every two to three days.",
        "Morning sickness can happen at any time of day. For many people it eases around weeks 16 to 20.",
        "Blood volume starts going up early and grows by around 40 to 50 percent over the whole pregnancy.",
        "Progesterone is high right now, and it's a big part of why the early weeks can be so tiring.",
        "A sharper sense of smell is common in early pregnancy, so smells that never bothered them before might now.",
        "By the end of the first trimester, the baby is about the size of a lime, roughly 6 cm long.",
        "A heartbeat usually shows up on a scan around week 6 or 7.",
    ),
)

private val SECOND_TRIMESTER = Stage(
    treats = listOf(
        "If they're up for it, plan a gentle day out somewhere with plenty of places to sit.",
        "Offer a foot rub at the end of the day.",
        "Get them a pregnancy pillow, or a stack of normal ones, to make sleeping on their side comfier.",
        "Cook a proper meal together and let them choose what's on the menu.",
        "Tackle a bigger job you've both been putting off, so it's one less thing later.",
        "Go for a slow walk together after dinner.",
        "Book a nice lunch out, just the two of you.",
    ),
    facts = listOf(
        "Around week 20, the top of the uterus usually reaches about the level of the belly button.",
        "Many people first feel the baby move between weeks 16 and 24. Early movements often feel like fluttering.",
        "By around week 24, the baby can react to sounds from outside the womb.",
        "By the middle of pregnancy, the heart is pumping about 30 to 50 percent more blood each minute than before.",
        "The ligaments that hold the uterus stretch as it grows, which can cause short, sharp twinges in the sides of the belly.",
        "Around week 20, the baby is roughly the length of a banana from head to heel.",
    ),
)

private val THIRD_TRIMESTER = Stage(
    treats = listOf(
        "Set up a comfy spot with pillows, a footrest and everything they need in reach.",
        "Cook a batch of meals for the freezer so there's less to think about later.",
        "Take over the bedtime jobs, like locking up and getting water, so they can just get into bed.",
        "Offer a gentle shoulder or foot rub before sleep.",
        "Plan a calm evening out close to home, somewhere with comfy seats.",
        "Do the driving to appointments and bring snacks for the waiting room.",
        "Book them a pregnancy massage with someone trained in it.",
    ),
    facts = listOf(
        "By the end of pregnancy, the uterus can hold hundreds of times more than it could before.",
        "Practice contractions, called Braxton Hicks, are common now. They're usually irregular and ease off with rest or a change of position.",
        "Heartburn is common late in pregnancy because the uterus pushes up on the stomach, and progesterone relaxes the valve at the top of it.",
        "The baby puts on most of its birth weight in the last three months.",
        "Only about 4 percent of babies arrive on their due date.",
        "Being out of breath is common now, since the uterus presses up under the lungs.",
        "Most babies have turned head down by around week 36.",
    ),
)

private val ANY_DAY = Stage(
    treats = listOf(
        "Make them a drink just how they like it, without asking.",
        "Send them a message today about something you love about them.",
        "Do a chore before they get to it.",
        "Plan a night in with their favourite food and a film of their choice.",
        "Ask about their day, then put your phone down and listen.",
        "Bring home a small treat, like their favourite chocolate or a coffee.",
        "Plan a surprise date for the weekend and do all the booking.",
    ),
    facts = listOf(
        "An average cycle is about 28 days, and anywhere from about 21 to 35 days is typical for adults.",
        "A cycle has two halves. Oestrogen leads before ovulation, and progesterone takes over after it.",
        "Body temperature goes up slightly after ovulation and stays up until the next period.",
        "Over a lifetime, most people who have periods get somewhere around 450 of them.",
        "The uterus is about the size of a small pear, and its walls are mostly muscle.",
        "Cycles are often less regular in the first few years after periods start, and again in the years before menopause.",
    ),
)
