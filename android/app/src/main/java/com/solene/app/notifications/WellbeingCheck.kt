package com.solene.app.notifications

import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.Mood
import java.util.Locale

data class WellbeingNotificationCopy(
    val title: String,
    val text: String,
)

/** True when logged pain or tiredness already explains taking it easy today. */
fun shouldSkipWellbeingCheck(today: CycleDay?): Boolean =
    today?.mood == Mood.TIRED || today?.pain?.isNotEmpty() == true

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
