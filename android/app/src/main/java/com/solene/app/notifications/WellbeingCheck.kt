package com.solene.app.notifications

import com.solene.app.R
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.text.ResText
import com.solene.app.text.text
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

data class WellbeingNotificationCopy(
    val title: ResText,
    val text: ResText,
)

/** Where today sits in the cycle, so goals can be eased or kept as they are. */
enum class WellbeingPhase { MENSTRUAL, FOLLICULAR, FERTILE, LUTEAL, UNKNOWN }

/**
 * Bleeding logged today means MENSTRUAL. Otherwise [fertilityPhase] is
 * FertilityStatus.phase: 1 pre-ovulatory, 2 fertile (or shift not seen yet), 3 post-ovulatory.
 */
fun wellbeingPhase(today: CycleDay?, fertilityPhase: Int): WellbeingPhase = when {
    today?.bleeding != null -> WellbeingPhase.MENSTRUAL
    fertilityPhase == 1 -> WellbeingPhase.FOLLICULAR
    fertilityPhase == 2 -> WellbeingPhase.FERTILE
    fertilityPhase == 3 -> WellbeingPhase.LUTEAL
    else -> WellbeingPhase.UNKNOWN
}

/** [baseGoal] scaled by the user's multiplier for [phase]. Missing or UNKNOWN uses 1.0. */
fun effectiveGoal(baseGoal: Int?, phase: WellbeingPhase, multipliers: Map<WellbeingPhase, Float>): Int? {
    val goal = baseGoal?.takeIf { it > 0 } ?: return null
    val multiplier = if (phase == WellbeingPhase.UNKNOWN) 1f else multipliers[phase] ?: 1f
    val scaled = goal * multiplier
    if (!scaled.isFinite()) return goal
    return scaled.roundToInt().coerceAtLeast(1)
}

/** True when logged pain, tiredness, or low motivation already explains taking it easy today. */
fun shouldSkipWellbeingCheck(today: CycleDay?): Boolean =
    today?.moods?.any { it == Mood.TIRED || it == Mood.UNMOTIVATED } == true ||
        today?.pain?.isNotEmpty() == true

/**
 * Adds a quick-logged [mood] or [addPain] into [existing] for [date]
 * without overwriting bleeding, temperature, mucus, cervix, desire, or notes.
 */
fun mergeCycleDaySymptom(
    existing: CycleDay?,
    date: LocalDate,
    mood: Mood? = null,
    addPain: PainType? = null,
): CycleDay {
    val base = existing ?: CycleDay(date = date)
    val mergedPain = if (addPain != null && addPain !in base.pain) base.pain + addPain else base.pain
    val mergedMoods = if (mood != null && mood !in base.moods) base.moods + mood else base.moods
    return base.copy(
        moods = mergedMoods,
        pain = mergedPain,
    )
}

/**
 * Decides whether to post the evening check and builds its copy.
 * Only goals above zero count. Without any goal it posts a neutral prompt every evening.
 * A reading is null when Health Connect can't give it (no background access, permission
 * denied). When none of the set goals can be read, the neutral prompt is posted too.
 * Otherwise it stays quiet once every readable goal is met.
 */
fun evaluateEveningCheck(
    enabled: Boolean,
    stepGoal: Int?,
    today: CycleDay?,
    stepsToday: Long?,
    calorieGoal: Int? = null,
    caloriesToday: Long? = null,
): WellbeingNotificationCopy? {
    val steps = stepGoal?.takeIf { it > 0 }
    val calories = calorieGoal?.takeIf { it > 0 }
    if (!enabled) return null
    if (shouldSkipWellbeingCheck(today)) return null
    val stepsShort = steps != null && stepsToday != null && stepsToday < steps
    val caloriesShort = calories != null && caloriesToday != null && caloriesToday < calories
    val anyRead = (steps != null && stepsToday != null) || (calories != null && caloriesToday != null)
    if (!anyRead) {
        return WellbeingNotificationCopy(
            title = text(R.string.notif_how_was_today),
            text = text(R.string.notif_check_in_body),
        )
    }
    if (!stepsShort && !caloriesShort) return null
    val stepsText = "%,d".format(Locale.US, stepsToday ?: 0)
    val stepsGoal = "%,d".format(Locale.US, steps ?: 0)
    val kcalText = "%,d".format(Locale.US, caloriesToday ?: 0)
    val kcalGoal = "%,d".format(Locale.US, calories ?: 0)
    val title = when {
        stepsShort && caloriesShort -> text(
            R.string.notif_steps_and_kcal_today,
            stepsText,
            stepsGoal,
            kcalText,
            kcalGoal,
        )
        stepsShort -> text(R.string.notif_steps_today, stepsText, stepsGoal)
        else -> text(R.string.notif_kcal_today, kcalText, kcalGoal)
    }
    return WellbeingNotificationCopy(
        title = title,
        text = text(if (stepsShort) R.string.notif_walk else R.string.notif_movement),
    )
}

/**
 * Decides whether the Home evening check-in card is visible right now.
 * Shows after [checkTime] unless dismissed for [today], pregnant, goal met, or symptom logged.
 */
fun evaluateEveningCheckInCard(
    enabled: Boolean,
    stepGoal: Int?,
    today: LocalDate,
    nowTime: LocalTime,
    checkTime: LocalTime,
    todayDay: CycleDay?,
    stepsToday: Long?,
    dismissedDate: LocalDate?,
    isPregnant: Boolean = false,
    calorieGoal: Int? = null,
    caloriesToday: Long? = null,
): WellbeingNotificationCopy? {
    if (isPregnant || dismissedDate == today || nowTime.isBefore(checkTime)) return null
    return evaluateEveningCheck(
        enabled = enabled,
        stepGoal = stepGoal,
        today = todayDay,
        stepsToday = stepsToday,
        calorieGoal = calorieGoal,
        caloriesToday = caloriesToday,
    )
}
