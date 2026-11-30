package com.solene.app.notifications

import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

data class WellbeingNotificationCopy(
    val title: String,
    val text: String,
)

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
 * Decides whether to post the evening step check and builds its copy.
 * [stepsToday] is null when background Health Connect reads are unavailable or denied.
 */
fun evaluateEveningStepCheck(
    enabled: Boolean,
    stepGoal: Int?,
    today: CycleDay?,
    stepsToday: Long?,
): WellbeingNotificationCopy? {
    if (!enabled || stepGoal == null || stepGoal <= 0) return null
    if (shouldSkipWellbeingCheck(today)) return null
    if (stepsToday == null) {
        return WellbeingNotificationCopy(
            title = "How was today?",
            text = "Take a moment to check in or log how you feel.",
        )
    }
    if (stepsToday >= stepGoal) return null
    return WellbeingNotificationCopy(
        title = "%,d of %,d steps today".format(Locale.US, stepsToday, stepGoal),
        text = "A short walk could help close the gap, if you feel up to it.",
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
): WellbeingNotificationCopy? {
    if (isPregnant || dismissedDate == today || nowTime.isBefore(checkTime)) return null
    return evaluateEveningStepCheck(
        enabled = enabled,
        stepGoal = stepGoal,
        today = todayDay,
        stepsToday = stepsToday,
    )
}
