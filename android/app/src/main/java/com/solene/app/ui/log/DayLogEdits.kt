package com.solene.app.ui.log

import com.solene.app.domain.model.CervixState
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.distinctSortedTags

/**
 * This stored day with only what was changed on the day log screen, from [opened] to [edited].
 * What was logged elsewhere in the meantime stays, like a symptom from a reminder's button.
 * Lists change item by item. A [prefilled] temperature came from Health Connect, so it only fills a gap.
 */
internal fun CycleDay.withEdits(opened: CycleDay, edited: CycleDay, prefilled: Boolean = false): CycleDay {
    if (prefilled && temperature != null) {
        val untouched = edited.copy(temperature = opened.temperature, temperatureExcluded = opened.temperatureExcluded)
        return withEdits(opened, untouched)
    }

    fun <T> one(field: (CycleDay) -> T): T = field(if (field(edited) == field(opened)) this else edited)

    fun <T> items(field: (CycleDay) -> List<T>): Set<T> {
        val before = field(opened).toSet()
        val after = field(edited).toSet()
        return field(this).toSet() - (before - after) + (after - before)
    }

    val bleeding = one { it.bleeding }
    val temperature = one { it.temperature }
    return copy(
        bleeding = bleeding,
        bleedingExcluded = bleeding != null && one { it.bleedingExcluded },
        // The day log doesn't show it, so it stays as stored while there's bleeding.
        periodStarted = bleeding != null && periodStarted,
        // Taking the bleeding off takes all its products along.
        periodProducts = if (edited.bleeding == null && opened.bleeding != null) {
            emptyList()
        } else {
            items { it.periodProducts }.sorted()
        },
        temperature = temperature,
        temperatureExcluded = temperature != null && one { it.temperatureExcluded },
        mucus = one { it.mucus },
        cervix = CervixState(
            opening = one { it.cervix?.opening },
            firmness = one { it.cervix?.firmness },
            position = one { it.cervix?.position },
        ).takeUnless { it.isEmpty() },
        moods = items { it.moods }.sorted(),
        pain = items { it.pain }.sorted(),
        symptoms = items { it.symptoms }.sorted(),
        medication = items { it.medication }.sorted(),
        exercise = items { it.exercise }.sorted(),
        desire = one { it.desire },
        note = one { it.note },
        tags = distinctSortedTags(items { it.tags }),
        sex = one { it.sex },
        ovulationTest = one { it.ovulationTest },
        pregnancyTest = one { it.pregnancyTest },
        pregnancySymptoms = items { it.pregnancySymptoms }.sorted(),
    )
}
