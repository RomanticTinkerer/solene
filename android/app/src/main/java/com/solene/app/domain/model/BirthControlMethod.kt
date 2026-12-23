package com.solene.app.domain.model

import androidx.annotation.StringRes
import com.solene.app.R
import java.time.LocalDate

/**
 * The method chosen in Settings.
 * Hormonal ones hide fertility estimates. Copper and none leave them on.
 */
enum class BirthControlMethod {
    NONE,
    PILL,
    PATCH,
    RING,
    SHOT,
    IMPLANT,
    HORMONAL_IUD,
    COPPER_IUD,
    ;

    fun hidesFertility(): Boolean = when (this) {
        NONE, COPPER_IUD -> false
        PILL, PATCH, RING, SHOT, IMPLANT, HORMONAL_IUD -> true
    }

    @StringRes
    fun label(): Int = when (this) {
        NONE -> R.string.bc_none
        PILL -> R.string.bc_pill
        PATCH -> R.string.bc_patch
        RING -> R.string.bc_ring
        SHOT -> R.string.bc_shot
        IMPLANT -> R.string.bc_implant
        HORMONAL_IUD -> R.string.bc_hormonal_iud
        COPPER_IUD -> R.string.bc_copper_iud
    }

    /** Years a replacement date can be built from, when the method has one. */
    fun defaultReplacementYears(): Int? = when (this) {
        IMPLANT -> 3
        HORMONAL_IUD -> 5
        COPPER_IUD -> 10
        NONE, PILL, PATCH, RING, SHOT -> null
    }
}

const val SHOT_DEFAULT_WEEKS = 13
val SHOT_WEEK_RANGE = 1..52
val REPLACEMENT_YEAR_RANGE = 1..15

/** Null for a missing or unknown name. */
fun storedBirthControlMethod(name: String?): BirthControlMethod? =
    name?.let { raw -> BirthControlMethod.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } }

/**
 * Null when nothing is stored but [oldSwitch] or [pillReminder] is on, both from before there was a method to pick.
 * No method is guessed then, and the pill reminder keeps running.
 */
fun resolvedBirthControlMethod(
    stored: BirthControlMethod?,
    oldSwitch: Boolean,
    pillReminder: Boolean,
): BirthControlMethod? = stored ?: if (oldSwitch || pillReminder) null else BirthControlMethod.NONE

/** A saved method wins. Otherwise the old on-switch still hides fertility estimates. */
fun hidesFertilityEstimates(stored: BirthControlMethod?, oldSwitch: Boolean): Boolean =
    stored?.hidesFertility() ?: oldSwitch

fun birthControlDoneToken(method: BirthControlMethod, date: LocalDate): String = "${method.name}:$date"
