package com.solene.app.domain.model

import androidx.annotation.StringRes
import com.solene.app.R

enum class TrackingGoal(@StringRes val label: Int) {
    CYCLE(R.string.goal_cycle),
    TRYING_TO_CONCEIVE(R.string.goal_ttc),
    PERIMENOPAUSE(R.string.goal_perimenopause),
}
