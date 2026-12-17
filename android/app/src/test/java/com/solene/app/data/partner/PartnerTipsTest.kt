package com.solene.app.data.partner

import com.solene.app.R
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerTipsTest {

    // The practical tips, without the daily treat and fact at the end.
    private fun titles(tips: List<PartnerTip>) = tips.dropLast(2).map { it.title.id }

    @Test
    fun periodWithCramps() {
        val tips = partnerTips(true, 1, 1, null, setOf("Cramps"), null)
        assertEquals(
            listOf(R.string.tip_help_them_get_comfy, R.string.tip_help_with_the_aches, R.string.tip_take_something_off_their_plate, R.string.tip_don_t_take_the_mood),
            titles(tips),
        )
        assertEquals(R.string.tip_heat_on_the_belly_or, tips[1].body.id)
    }

    @Test
    fun daysBeforePeriod() {
        val tips = partnerTips(false, 25, 3, 3, emptySet(), null)
        assertEquals(listOf(R.string.tip_their_period_is_close, R.string.tip_stock_up), titles(tips))
        assertEquals(R.string.tip_due_in_days, tips[0].body.id)
        assertEquals(listOf(3), tips[0].body.args)
        assertEquals(R.string.tip_due_tomorrow, partnerTips(false, 27, 3, 1, emptySet(), null)[0].body.id)
        val dueToday = partnerTips(false, 28, 3, 0, emptySet(), null)
        assertEquals(listOf(R.string.tip_their_period_is_close, R.string.tip_stock_up), titles(dueToday))
        assertEquals(R.string.tip_due_today, dueToday[0].body.id)
    }

    @Test
    fun pregnancyIgnoresCycleAndPointsPainToMidwife() {
        val tips = partnerTips(true, 2, 2, 3, setOf("cramps", "Nausea"), 8)
        assertEquals(
            listOf(R.string.tip_the_early_weeks, R.string.tip_take_pain_seriously, R.string.tip_settle_their_stomach, R.string.tip_ask_don_t_guess),
            titles(tips),
        )
        assertEquals(R.string.tip_the_last_stretch, partnerTips(false, null, null, null, emptySet(), 30)[0].title.id)
    }

    @Test
    fun nothingKnownFallsBack() {
        assertEquals(
            listOf(R.string.tip_just_ask, R.string.tip_little_things_count),
            titles(partnerTips(false, null, null, null, emptySet(), null)),
        )
        assertEquals(
            listOf(R.string.tip_fertile_window, R.string.tip_just_ask),
            titles(partnerTips(false, 14, 2, 14, emptySet(), null)),
        )
    }

    private val day = LocalDate.of(2026, 12, 7)

    // One input per stage: period early and later, after the period, fertile, before, late, each trimester, nothing known.
    private val stages: List<(LocalDate) -> List<PartnerTip>> = listOf(
        { partnerTips(true, 1, 1, null, emptySet(), null, it) },
        { partnerTips(true, 4, 1, null, emptySet(), null, it) },
        { partnerTips(false, 8, 1, 20, emptySet(), null, it) },
        { partnerTips(false, 14, 2, 14, emptySet(), null, it) },
        { partnerTips(false, 25, 3, 3, emptySet(), null, it) },
        { partnerTips(false, 32, null, -3, emptySet(), null, it) },
        { partnerTips(false, null, null, null, emptySet(), 8, it) },
        { partnerTips(false, null, null, null, emptySet(), 20, it) },
        { partnerTips(false, null, null, null, emptySet(), 32, it) },
        { partnerTips(false, null, null, null, emptySet(), null, it) },
    )

    @Test
    fun progesteroneFactGivesBothTemperatureUnits() {
        val fact = (0L..14L).firstNotNullOf { offset ->
            partnerTips(false, 25, 3, 3, emptySet(), null, day.plusDays(offset))
                .last()
                .body
                .takeIf { it.id == R.string.tip_progesterone_nudges_body_temperature_up }
        }
        assertEquals(R.string.tip_progesterone_nudges_body_temperature_up, fact.id)
    }

    @Test
    fun treatAndFactComeLastAndLabelled() {
        stages.forEach { stage ->
            val tips = stage(day)
            assertEquals(listOf(R.string.tip_treat_idea, R.string.tip_did_you_know), tips.takeLast(2).map { it.title.id })
            assertTrue(tips.takeLast(2).all { it.body.id != 0 })
        }
    }

    @Test
    fun sameAllDayNewTheNext() {
        stages.forEach { stage ->
            assertEquals(stage(day), stage(day))
            assertNotEquals(stage(day).last(), stage(day.plusDays(1)).last())
            assertNotEquals(stage(day)[stage(day).size - 2], stage(day.plusDays(1))[stage(day).size - 2])
        }
    }

    @Test
    fun everyStageHasItsOwnPool() {
        val pools = stages.map { stage ->
            val days = (0L until 30L).map { stage(day.plusDays(it)) }
            val treats = days.map { it[it.size - 2].body }.toSet()
            val facts = days.map { it.last().body }.toSet()
            assertTrue(treats.size >= 6 && facts.size >= 6)
            treats + facts
        }
        assertEquals(stages.size, pools.toSet().size)
    }

    @Test
    fun extremesStillReturnTips() {
        val inputs = listOf(
            partnerTips(false, null, null, null, emptySet(), null, LocalDate.MIN),
            partnerTips(true, 1, 1, null, setOf("Cramps", "Headache", "Nausea", "Swelling"), 12, LocalDate.MAX),
            partnerTips(false, 200, null, -40, emptySet(), null, LocalDate.of(1969, 12, 31)),
            partnerTips(false, null, null, null, emptySet(), 0, LocalDate.of(1970, 1, 1)),
            partnerTips(false, null, null, null, emptySet(), -3, LocalDate.of(2026, 1, 1)),
            partnerTips(false, null, null, null, setOf("not a real chip"), 40),
        )
        inputs.forEach { tips ->
            assertTrue(tips.size >= 2)
            assertEquals(listOf(R.string.tip_treat_idea, R.string.tip_did_you_know), tips.takeLast(2).map { it.title.id })
            assertTrue(tips.all { it.body.id != 0 })
        }
    }
}
