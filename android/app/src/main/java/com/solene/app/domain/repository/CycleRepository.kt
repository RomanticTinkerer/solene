package com.solene.app.domain.repository

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.fertility.NfpChartCycle
import com.solene.app.data.prediction.CycleHistory
import com.solene.app.data.prediction.PredictionBacktest
import com.solene.app.data.prediction.PredictionInternals
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.CycleStats
import com.solene.app.domain.model.FertilityStatus
import com.solene.app.domain.model.Mood
import com.solene.app.domain.model.PainType
import com.solene.app.domain.model.distinctSortedTags
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Repository interface for cycle data access.
 *
 * Defines the contract that any data source (Room DB, mock, network)
 * must implement. Follows clean architecture — the domain layer
 * depends only on this interface, not on concrete implementations.
 */
interface CycleRepository {

    /**
     * Emits once stored data has loaded and again after every change.
     * The getters below return empty results until the first emission.
     */
    val updates: Flow<Unit>

    /** Get the current cycle day number for today. */
    fun getCurrentCycleDayNumber(): Int?

    /** Get the total cycle length (days in the current cycle), or 0 when there's none to go by. */
    fun getCurrentCycleLength(): Int

    /** Get cycle progress as a fraction (0.0 to 1.0). */
    fun getCycleProgress(): Float

    /** Get today's cycle day data. */
    fun getTodayCycleDay(): CycleDay?

    /**
     * What was logged on [date], numbered within its cycle. Null when nothing
     * was logged and no period is known before that date.
     */
    fun getCycleDay(date: LocalDate): CycleDay?

    /**
     * First day of every period, oldest first. Every screen uses this list, so
     * they all agree on which bleeding starts a cycle.
     */
    fun getPeriodStarts(): List<LocalDate>

    /** Get fertility status for today. */
    fun getFertilityStatus(): FertilityStatus

    /**
     * Statistics over completed cycles that started on or after [since]
     * (all of them when null), or null when there are none.
     */
    fun getCycleStats(since: LocalDate? = null): CycleStats?

    /** The engine replayed on the user's recent logged cycles, or null before data loads. */
    fun getPredictionBacktest(): PredictionBacktest?

    /** How the current prediction was made, or null when there is none (no period, a long gap, pregnancy). */
    fun getPredictionInternals(): PredictionInternals?

    /** Get all cycle days for a given month (for calendar display). */
    fun getCycleDaysForMonth(year: Int, month: Int): List<CycleDay>

    /** Every day with bleeding logged, period or not. */
    fun getBleedingDays(): List<LocalDate>

    /**
     * The days that belong to a period that counts: the bleeding that opens each of [getPeriodStarts]. Every screen
     * that calls a day a period goes by this. Other bleeding is just bleeding.
     */
    fun getPeriodDays(): Set<LocalDate>

    /**
     * Fertility-rule phase (1, 2 or 3) for each day of the month up to today.
     * Empty with fertility signs off; days in a long gap or in a cycle that became a pregnancy are left out.
     */
    fun getFertilityPhasesForMonth(year: Int, month: Int): Map<LocalDate, Int>

    /** Logged cycles with their fertility signs for the Stats chart. Empty while fertility estimates are hidden. */
    fun getFertilityCharts(): List<NfpChartCycle>

    /** Get predicted bleeding days. */
    fun getPredictedBleedingDays(): List<LocalDate>

    /** All days the user has logged, oldest first, numbered within their cycles. */
    fun getLoggedDays(): List<CycleDay>

    /** Every tag used on any logged day, sorted alphabetically. */
    fun getUsedTags(): List<String> = distinctSortedTags(getLoggedDays().flatMap { it.tags })

    /**
     * Replace whatever was logged on [CycleDay.date]. A day with nothing
     * recorded removes the entry. [updates] emits once the change is applied.
     */
    fun saveCycleDay(day: CycleDay)

    /**
     * Like [saveCycleDay], but [change] works on the day as it's stored at that moment, under the write lock,
     * so nothing saved in between gets lost. It gets an empty day when nothing is logged.
     */
    fun changeCycleDay(date: LocalDate, change: (CycleDay) -> CycleDay)

    /**
     * Merges a quick-logged [mood] and/or [addPain] into the [CycleDay] for [date], today when null,
     * under the repository write lock without overwriting other fields.
     */
    suspend fun mergeTodaySymptom(mood: Mood? = null, addPain: PainType? = null, date: LocalDate? = null)

    /**
     * Save [days] whose dates have no logged data yet in a single write.
     * Returns the number of newly saved days. With [replaceSetupGuess], days that setup
     * wrote and she never touched go away first when [days] has bleeding within 30 days of them.
     */
    suspend fun saveMissingCycleDays(days: List<CycleDay>, replaceSetupGuess: Boolean = true): Int

    /**
     * Replace any logged data on each [CycleDay.date] in [days] in a single write,
     * leaving other existing dates untouched, except setup's guess as in [saveMissingCycleDays].
     * Returns the number of saved days.
     */
    suspend fun restoreCycleDays(days: List<CycleDay>): Int

    /** Two bleeds close together where Solene can't tell which was her period, see [CycleHistory.unclearBleed]. */
    fun getUnclearBleed(): CycleHistory.UnclearBleed?

    /**
     * Her answer to [getUnclearBleed]. A bleed that was no period gets every day excluded, one that was gets its
     * first day marked [CycleDay.periodStarted]. Does nothing when the question changed in the meantime.
     */
    suspend fun answerUnclearBleed(bleed: CycleHistory.UnclearBleed, earlierWasPeriod: Boolean, laterWasPeriod: Boolean)

    /** Currently active pregnancy record, or null when not in pregnancy mode. */
    fun getActivePregnancy(): PregnancyRecord?

    /** True after a pregnancy has ended and before the next period is logged. */
    fun isAwaitingPostPregnancyPeriod(): Boolean

    /**
     * Her period came back on [date] after a pregnancy, so that day starts the next cycle.
     * Logs [flow] on it.
     */
    fun markPeriodBack(date: LocalDate, flow: BleedingIntensity)

    /** Maps week-start dates in the given month to gestational week numbers (e.g. 14 -> "W14"). */
    fun getPregnancyWeekStartsForMonth(year: Int, month: Int): Map<LocalDate, Int>

    /** Update the active pregnancy's estimated due date. */
    fun updatePregnancyDueDate(dueDate: LocalDate)
}
