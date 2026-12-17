package com.solene.app.data.partner

import androidx.annotation.StringRes
import com.solene.app.R
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.text.ResText
import com.solene.app.text.text
import java.time.LocalDate

data class PartnerTip(val title: ResText, val body: ResText)

private fun tip(@StringRes title: Int, @StringRes body: Int) = PartnerTip(text(title), text(body))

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
    return practical + PartnerTip(text(R.string.tip_treat_idea), text(stage.treats[day.mod(stage.treats.size)])) +
        PartnerTip(text(R.string.tip_did_you_know), text(stage.facts[day.mod(stage.facts.size)]))
}

private fun trimesterTip(week: Int) = when (PregnancyDates.trimester(week)) {
    1 -> tip(R.string.tip_the_early_weeks, R.string.tip_tiredness_and_nausea_are_common)
    2 -> tip(R.string.tip_the_middle_stretch, R.string.tip_lots_of_people_get_some)
    else -> tip(R.string.tip_the_last_stretch, R.string.tip_bending_carrying_and_sleeping_all)
}

private fun periodSoonTip(days: Int) = PartnerTip(
    text(R.string.tip_their_period_is_close),
    when (days) {
        0 -> text(R.string.tip_due_today)
        1 -> text(R.string.tip_due_tomorrow)
        else -> text(R.string.tip_due_in_days, days)
    },
)

private val COMFORT = tip(R.string.tip_help_them_get_comfy, R.string.tip_bring_a_heat_pad_or)
private val COMFORT_EARLY = COMFORT.copy(body = text(R.string.tip_comfort_early_body))
private val CHORES = tip(R.string.tip_take_something_off_their_plate, R.string.tip_cook_dinner_do_the_dishes)
private val MOOD = tip(R.string.tip_don_t_take_the_mood, R.string.tip_if_they_re_short_with)
private val STOCK_UP = tip(R.string.tip_stock_up, R.string.tip_check_there_s_a_heat)
private val FERTILE = tip(R.string.tip_fertile_window, R.string.tip_they_re_in_the_fertile)
private val ASK_PREGNANT = tip(R.string.tip_ask_don_t_guess, R.string.tip_every_pregnancy_is_different_and)
private val FALLBACK = listOf(
    PartnerTip(text(R.string.tip_just_ask), text(R.string.tip_not_sure_what_they_need)),
    PartnerTip(text(R.string.tip_little_things_count), text(R.string.tip_a_cup_of_tea_a)),
)

private val PAIN = tip(R.string.tip_help_with_the_aches, R.string.tip_heat_on_the_belly_or)
private val HEADACHE = tip(R.string.tip_go_easy_on_the_headache, R.string.tip_keep_things_quiet_and_dim)
private val SWELLING = tip(R.string.tip_feet_up, R.string.tip_help_them_put_their_feet)

// Same order as the tips should show. Keys are the day log chip labels.
private val SYMPTOM_TIPS = listOf(
    setOf("Cramps", "Backache") to PAIN,
    setOf("Headache") to HEADACHE,
    setOf("Nausea") to tip(R.string.tip_settle_their_stomach, R.string.tip_plain_snacks_like_crackers_or),
    setOf("Tired", "Low motivation") to tip(R.string.tip_they_re_running_low, R.string.tip_let_them_rest_without_feeling),
    setOf("Irritable", "Sad", "Anxious") to MOOD,
    setOf("Insomnia", "Poor sleep") to tip(R.string.tip_help_them_sleep, R.string.tip_keep_the_bedroom_cool_and),
    setOf("Bloating") to tip(R.string.tip_bloating, R.string.tip_comfy_clothes_warm_drinks_and),
    setOf("Breast tenderness") to tip(R.string.tip_gentle_hugs, R.string.tip_their_chest_may_be_sore),
    setOf("Heartburn") to tip(R.string.tip_ease_the_heartburn, R.string.tip_smaller_meals_less_spicy_or),
    setOf("Swelling") to SWELLING,
    setOf("Hot flashes", "Night sweats") to tip(R.string.tip_keep_things_cool, R.string.tip_a_fan_a_lighter_blanket),
    setOf("Cravings") to tip(R.string.tip_snack_run, R.string.tip_bring_them_the_thing_they),
)

// Pain and swelling mean something different in pregnancy, so these point to the midwife.
private val PREGNANT_TIPS = mapOf(
    PAIN to tip(R.string.tip_take_pain_seriously, R.string.tip_cramps_or_pain_in_pregnancy),
    HEADACHE to HEADACHE.copy(
        body = text(R.string.tip_keep_things_quiet_and_dim_2),
    ),
    SWELLING to SWELLING.copy(
        body = text(R.string.tip_help_them_put_their_feet_2),
    ),
)

private class Stage(val treats: List<Int>, val facts: List<Int>)

private val PERIOD_EARLY = Stage(
    treats = listOf(
        R.string.tip_fill_a_hot_water_bottle,
        R.string.tip_take_over_dinner_tonight_make,
        R.string.tip_build_them_a_nest_on,
        R.string.tip_do_one_of_the_chores,
        R.string.tip_run_them_a_warm_bath,
        R.string.tip_pick_up_a_pack_of,
        R.string.tip_order_in_from_their_favourite,
        R.string.tip_put_on_a_comfort_show,
    ),
    facts = listOf(
        R.string.tip_period_cramps_come_from_prostaglandins,
        R.string.tip_in_a_few_small_studies,
        R.string.tip_most_of_the_bleeding_usually,
        R.string.tip_a_whole_period_adds_up,
        R.string.tip_a_period_starts_when_progesterone,
        R.string.tip_period_blood_is_a_mix,
        R.string.tip_prostaglandins_can_reach_the_gut,
    ),
)

private val PERIOD_LATER = Stage(
    treats = listOf(
        R.string.tip_bring_them_breakfast_in_bed,
        R.string.tip_if_they_feel_up_to,
        R.string.tip_cook_their_favourite_comfort_meal,
        R.string.tip_change_the_sheets_so_they,
        R.string.tip_take_a_job_off_their,
        R.string.tip_pick_up_their_favourite_chocolate,
        R.string.tip_watch_that_film_they_ve,
        R.string.tip_book_them_a_massage_or,
    ),
    facts = listOf(
        R.string.tip_oestrogen_is_already_starting_to,
        R.string.tip_the_lining_that_s_being,
        R.string.tip_a_period_usually_lasts_somewhere,
        R.string.tip_day_one_of_a_period,
        R.string.tip_period_blood_often_turns_darker,
        R.string.tip_in_the_ovaries_a_group,
    ),
)

private val AFTER_PERIOD = Stage(
    treats = listOf(
        R.string.tip_plan_something_new_for_this,
        R.string.tip_ask_them_out_on_a,
        R.string.tip_go_for_a_walk_or,
        R.string.tip_cook_a_new_recipe_together,
        R.string.tip_leave_a_little_note_where,
        R.string.tip_fix_the_small_thing_they,
        R.string.tip_plan_a_day_out_this,
        R.string.tip_make_a_playlist_of_songs,
    ),
    facts = listOf(
        R.string.tip_oestrogen_climbs_steadily_in_the,
        R.string.tip_the_stretch_from_the_period,
        R.string.tip_the_uterus_lining_is_rebuilding,
        R.string.tip_at_puberty_the_ovaries_hold,
        R.string.tip_one_follicle_grows_faster_than,
        R.string.tip_right_after_a_period_there,
        R.string.tip_body_temperature_sits_a_little,
    ),
)

private val FERTILE_DAYS = Stage(
    treats = listOf(
        R.string.tip_plan_something_active_together_like,
        R.string.tip_dress_up_a_bit_and,
        R.string.tip_tell_them_one_specific_thing,
        R.string.tip_if_they_ve_got_plans,
        R.string.tip_pick_up_flowers_on_the,
        R.string.tip_try_that_thing_you_ve,
        R.string.tip_plan_a_surprise_day_trip,
        R.string.tip_have_their_coffee_ready_just,
    ),
    facts = listOf(
        R.string.tip_the_fertile_window_is_about,
        R.string.tip_once_it_s_released_an,
        R.string.tip_sperm_can_survive_in_the,
        R.string.tip_around_ovulation_cervical_mucus_often,
        R.string.tip_ovulation_is_set_off_by,
        R.string.tip_oestrogen_hits_its_highest_point,
        R.string.tip_some_people_feel_a_twinge,
    ),
)

private val BEFORE_PERIOD = Stage(
    treats = listOf(
        R.string.tip_stock_the_kitchen_with_their,
        R.string.tip_plan_a_quiet_evening_in,
        R.string.tip_take_the_early_start_tomorrow,
        R.string.tip_offer_a_back_or_foot,
        R.string.tip_keep_this_week_s_plans,
        R.string.tip_bring_home_their_favourite_takeaway,
        R.string.tip_tidy_the_house_before_they,
        R.string.tip_set_up_the_comfiest_spot,
    ),
    facts = listOf(
        R.string.tip_after_ovulation_the_empty_follicle,
        R.string.tip_progesterone_nudges_body_temperature_up,
        R.string.tip_this_half_of_the_cycle,
        R.string.tip_progesterone_makes_the_uterus_lining,
        R.string.tip_if_there_s_no_pregnancy,
        R.string.tip_the_body_burns_a_little,
        R.string.tip_feeling_bloated_before_a_period,
        R.string.tip_most_people_who_have_periods,
    ),
)

private val PERIOD_LATE = Stage(
    treats = listOf(
        R.string.tip_make_their_favourite_comfort_food,
        R.string.tip_check_in_on_how_they,
        R.string.tip_take_a_chore_off_their,
        R.string.tip_suggest_a_walk_together_after,
        R.string.tip_put_on_something_funny_tonight,
        R.string.tip_bring_them_a_hot_drink,
        R.string.tip_plan_a_slow_weekend_morning,
    ),
    facts = listOf(
        R.string.tip_cycles_shift_by_a_few,
        R.string.tip_the_time_from_ovulation_to,
        R.string.tip_for_adults_a_cycle_anywhere,
        R.string.tip_period_dates_in_apps_are,
        R.string.tip_even_people_with_regular_cycles,
        R.string.tip_a_part_of_the_brain,
    ),
)

private val FIRST_TRIMESTER = Stage(
    treats = listOf(
        R.string.tip_keep_plain_crackers_or_ginger,
        R.string.tip_take_over_cooking_anything_with,
        R.string.tip_let_them_nap_without_anyone,
        R.string.tip_get_them_a_big_water,
        R.string.tip_set_up_a_cosy_night,
        R.string.tip_deal_with_a_boring_job,
        R.string.tip_treat_them_to_a_soft,
    ),
    facts = listOf(
        R.string.tip_in_the_early_weeks_the,
        R.string.tip_morning_sickness_can_happen_at,
        R.string.tip_blood_volume_starts_going_up,
        R.string.tip_progesterone_is_high_right_now,
        R.string.tip_a_sharper_sense_of_smell,
        R.string.tip_by_the_end_of_the,
        R.string.tip_a_heartbeat_usually_shows_up,
    ),
)

private val SECOND_TRIMESTER = Stage(
    treats = listOf(
        R.string.tip_if_they_re_up_for,
        R.string.tip_offer_a_foot_rub_at,
        R.string.tip_get_them_a_pregnancy_pillow,
        R.string.tip_cook_a_proper_meal_together,
        R.string.tip_tackle_a_bigger_job_you,
        R.string.tip_go_for_a_slow_walk,
        R.string.tip_book_a_nice_lunch_out,
    ),
    facts = listOf(
        R.string.tip_around_week_20_the_top,
        R.string.tip_many_people_first_feel_the,
        R.string.tip_by_around_week_24_the,
        R.string.tip_by_the_middle_of_pregnancy,
        R.string.tip_the_ligaments_that_hold_the,
        R.string.tip_around_week_20_the_baby,
    ),
)

private val THIRD_TRIMESTER = Stage(
    treats = listOf(
        R.string.tip_set_up_a_comfy_spot,
        R.string.tip_cook_a_batch_of_meals,
        R.string.tip_take_over_the_bedtime_jobs,
        R.string.tip_offer_a_gentle_shoulder_or,
        R.string.tip_plan_a_calm_evening_out,
        R.string.tip_do_the_driving_to_appointments,
        R.string.tip_book_them_a_pregnancy_massage,
    ),
    facts = listOf(
        R.string.tip_by_the_end_of_pregnancy,
        R.string.tip_practice_contractions_called_braxton_hicks,
        R.string.tip_heartburn_is_common_late_in,
        R.string.tip_the_baby_puts_on_most,
        R.string.tip_only_about_4_percent_of,
        R.string.tip_being_out_of_breath_is,
        R.string.tip_most_babies_have_turned_head,
    ),
)

private val ANY_DAY = Stage(
    treats = listOf(
        R.string.tip_make_them_a_drink_just,
        R.string.tip_send_them_a_message_today,
        R.string.tip_do_a_chore_before_they,
        R.string.tip_plan_a_night_in_with,
        R.string.tip_ask_about_their_day_then,
        R.string.tip_bring_home_a_small_treat,
        R.string.tip_plan_a_surprise_date_for,
    ),
    facts = listOf(
        R.string.tip_an_average_cycle_is_about,
        R.string.tip_a_cycle_has_two_halves,
        R.string.tip_body_temperature_goes_up_slightly,
        R.string.tip_over_a_lifetime_most_people,
        R.string.tip_the_uterus_is_about_the,
        R.string.tip_cycles_are_often_less_regular,
    ),
)
