package com.solene.app.data.prediction

import com.solene.app.data.datastore.PregnancyRecord
import com.solene.app.data.pregnancy.Postpartum
import com.solene.app.data.pregnancy.PregnancyDates
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CompletedCycle
import com.solene.app.domain.model.CycleDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Derives periods and completed cycles from logged days, the way drip does:
 * bleeding days separated by at most one dry day form one period, and a
 * period made only of spotting does not start a cycle. A period starts on its first day of real flow, or on an
 * earlier day she named. Bleeding marked [CycleDay.bleedingExcluded] is ignored here. A bleed too soon after the
 * last period, or only spotting, still starts one from the first day marked [CycleDay.periodStarted].
 */
object CycleHistory {
    const val MAX_BREAK_IN_BLEEDING = 1
    const val MIN_CYCLE_LENGTH = 18

    /** Anything longer is a gap: a period went missing or wasn't logged. drip draws the same line. */
    const val MAX_CYCLE_LENGTH = 99

    /** Days of only spotting after the last real flow that still belong to the period. */
    const val MAX_SPOTTING_DAYS = 7

    /** Usual period length when she hasn't logged or typed one. */
    const val DEFAULT_PERIOD_LENGTH = 5

    /** The last period on a pregnancy is often counted back from a scan, so it can be days off the logged one. */
    private const val LAST_PERIOD_SLACK_DAYS = 14L

    /** Bleeding that starts sooner than this after a pregnancy isn't a period yet. */
    private const val QUIET_DAYS_AFTER_BIRTH = 42
    private const val QUIET_DAYS_AFTER_LOSS = 28

    /**
     * First day of every period, oldest first, ignoring future days.
     * [setupStart] (the last period entered during onboarding) is kept only
     * when it comes before every logged period, so logged data wins.
     * Bleeding during one of the [pregnancies], or soon after it ended, starts no cycle,
     * unless she said that her period is back.
     */
    fun periodStarts(
        days: List<CycleDay>,
        setupStart: LocalDate?,
        today: LocalDate,
        pregnancies: List<PregnancyRecord> = emptyList(),
    ): List<LocalDate> {
        val starts = loggedPeriodStarts(days, today, pregnancies, setupStart)
        val first = starts.firstOrNull()
        val keepSetupStart = setupStart != null && !setupStart.isAfter(today) &&
            pregnancies.none { it.rulesOutPeriod(setupStart, periodBack = null) } &&
            (first == null || setupStart.isBefore(first.minusDays(MAX_BREAK_IN_BLEEDING + 1L)))
        return if (keepSetupStart) listOf(setupStart!!) + starts else starts
    }

    /**
     * Cycles between consecutive period starts, preceded by the lengths entered
     * at setup (oldest first, ending at [setupStart]). Entered cycles that end
     * after the first logged period overlap logged data and are dropped; a
     * logged start moved a day or two from [setupStart] is not an overlap.
     * The cycle a pregnancy began in and anything over [MAX_CYCLE_LENGTH] days are left
     * out, so they never enter averages or predictions. The one right before stays.
     */
    fun completedCycles(
        starts: List<LocalDate>,
        setupLengths: List<Int>,
        setupStart: LocalDate?,
        pregnancies: List<PregnancyRecord> = emptyList(),
    ): List<CompletedCycle> {
        val logged = starts.zipWithNext { from, to ->
            CompletedCycle(from, ChronoUnit.DAYS.between(from, to).toInt())
        }
        val combined = if (setupStart == null) {
            logged
        } else {
            val latestAllowedEnd = starts.firstOrNull()?.plusDays(MAX_BREAK_IN_BLEEDING + 1L)
            val entered = mutableListOf<CompletedCycle>()
            var end: LocalDate = setupStart
            for (length in setupLengths.asReversed()) {
                val start = end.minusDays(length.toLong())
                if (latestAllowedEnd == null || !end.isAfter(latestAllowedEnd)) {
                    entered += CompletedCycle(start, length, enteredAtSetup = true)
                }
                end = start
            }
            entered.asReversed() + logged
        }
        val pregnancyStarts = pregnancyCycleStarts(combined.map { it.start } + starts, pregnancies)
        return combined.filterNot { cycle ->
            cycle.length > MAX_CYCLE_LENGTH ||
                cycle.start in pregnancyStarts ||
                // [starts] already leaves these out, the counted back ones don't.
                (cycle.enteredAtSetup && pregnancies.any { it.rulesOutPeriod(cycle.start, periodBack = null) })
        }
    }

    /**
     * The ones of [starts] that don't open a real cycle: no new period within [MAX_CYCLE_LENGTH]
     * days (up to [today] for the last one), or a pregnancy began there.
     */
    fun gapStarts(starts: List<LocalDate>, pregnancies: List<PregnancyRecord>, today: LocalDate): Set<LocalDate> =
        pregnancyCycleStarts(starts, pregnancies) + starts.filterIndexed { i, start ->
            daysBetween(start, starts.getOrNull(i + 1) ?: today) > MAX_CYCLE_LENGTH
        }

    /** The one of [starts] each pregnancy began in. */
    fun pregnancyCycleStarts(starts: List<LocalDate>, pregnancies: List<PregnancyRecord>): Set<LocalDate> =
        pregnancies.mapNotNullTo(mutableSetOf()) { record ->
            record.latestOwnPeriodStart()?.let { latest -> starts.filter { !it.isAfter(latest) }.maxOrNull() }
        }

    /** Latest day the period before this pregnancy can have started; null when the date can't be read. */
    private fun PregnancyRecord.latestOwnPeriodStart(): LocalDate? {
        val latest = PregnancyDates.parseDate(lastPeriodDate)?.plusDays(LAST_PERIOD_SLACK_DAYS) ?: return null
        return minOf(latest, PregnancyDates.parseDate(endedDate) ?: latest)
    }

    /**
     * True for bleeding that starts during this pregnancy, or after it but before [periodBack], the
     * day her period came back. Without that day, the first weeks after the end count as too soon.
     */
    private fun PregnancyRecord.rulesOutPeriod(start: LocalDate, periodBack: LocalDate?): Boolean {
        val latest = latestOwnPeriodStart() ?: return false
        if (!start.isAfter(latest)) return false
        val ended = PregnancyDates.parseDate(endedDate) ?: return endedDate == null
        if (periodBack != null) return start.isBefore(periodBack)
        return daysBetween(ended, start) < quietDaysAfter(ended)
    }

    /** The day she said her period was back. Null when that day is before the end or has no bleeding logged. */
    private fun PregnancyRecord.periodBackOn(bleeding: List<CycleDay>): LocalDate? {
        val ended = PregnancyDates.parseDate(endedDate) ?: return null
        return PregnancyDates.parseDate(periodBackDate)?.takeIf { back ->
            back.isAfter(ended) && bleeding.any { it.date == back }
        }
    }

    /**
     * Where the latest bleed logged since a pregnancy ended on [ended] starts: its first real flow or the day she marked.
     * Null when there is none, or when it's only spotting, since spotting alone isn't a period. Bleeding that just goes
     * on from [ended] comes from the birth or loss, so that doesn't count.
     */
    fun latestBleedStart(days: List<CycleDay>, ended: LocalDate, today: LocalDate): LocalDate? {
        // Flow on [ended] stands for the birth or loss, so bleeding that goes on from it falls into the same bleed.
        val birth = CycleDay(date = ended, bleeding = BleedingIntensity.MEDIUM)
        val bleed = runs(listOf(birth) + bleedingDays(days, today).filter { it.date.isAfter(ended) }).last()
        if (bleed.first() == birth) return null
        return bleed.firstOrNull { it.bleeding != BleedingIntensity.SPOTTING || it.periodStarted }?.date
    }

    private fun PregnancyRecord.quietDaysAfter(ended: LocalDate): Int {
        val likeBirth = when (outcome) {
            Postpartum.BIRTH -> true
            Postpartum.LOSS -> false
            else -> (PregnancyDates.gestationalAge(this, ended)?.weeks ?: 0) >= 24
        }
        return if (likeBirth) QUIET_DAYS_AFTER_BIRTH else QUIET_DAYS_AFTER_LOSS
    }

    /**
     * The run of bleeding days that opens the cycle at [cycleStart], allowing one dry day inside the period like drip
     * does. Spotting more than [MAX_SPOTTING_DAYS] days after the last real flow isn't part of it.
     */
    fun mensesRun(loggedDays: List<CycleDay>, cycleStart: LocalDate): List<CycleDay> {
        val bleeding = loggedDays
            .filter { it.bleeding != null && !it.bleedingExcluded && !it.date.isBefore(cycleStart) }
            .sortedBy { it.date }
        if (bleeding.firstOrNull()?.date != cycleStart) return emptyList()
        val run = runs(bleeding).first()
        val lastFlow = run.last { it.date == cycleStart || it.bleeding != BleedingIntensity.SPOTTING || it.periodStarted }.date
        return run.filter { daysBetween(lastFlow, it.date) <= MAX_SPOTTING_DAYS }
    }

    /** The days of every period in [starts]: the [mensesRun] of each. */
    fun periodDays(loggedDays: List<CycleDay>, starts: List<LocalDate>): Set<LocalDate> =
        starts.flatMapTo(mutableSetOf()) { start -> mensesRun(loggedDays, start).map { it.date } }

    /**
     * Length in days of each logged period, keyed by its start. A period that
     * could still continue (bleeding within the allowed break of [today]) is left out.
     */
    fun periodLengths(days: List<CycleDay>, starts: List<LocalDate>, today: LocalDate): Map<LocalDate, Int> =
        starts.mapNotNull { start ->
            val run = mensesRun(days, start)
            val last = run.lastOrNull() ?: return@mapNotNull null
            if (daysBetween(last.date, today) <= MAX_BREAK_IN_BLEEDING + 1) return@mapNotNull null
            start to daysBetween(start, last.date) + 1
        }.toMap()

    /**
     * A period starts on its first day of real flow. Spotting before that belongs to the cycle before, unless she
     * named a day herself: [CycleDay.periodStarted], the day her period came back, or [setupStart].
     */
    private fun loggedPeriodStarts(
        days: List<CycleDay>,
        today: LocalDate,
        pregnancies: List<PregnancyRecord>,
        setupStart: LocalDate?,
    ): List<LocalDate> {
        val bleeding = bleedingDays(days, today)
        val periodBack = pregnancies.associateWith { it.periodBackOn(bleeding) }

        fun named(day: CycleDay) = day.periodStarted || day.date == setupStart || day.date in periodBack.values
        fun ruledOut(date: LocalDate) = periodBack.any { (record, back) -> record.rulesOutPeriod(date, back) }

        val starts = mutableListOf<LocalDate>()
        for (run in runs(bleeding, { named(it) }, periodBack.values.filterNotNull())) {
            // Only spotting and no day she named: no period.
            val start = run.firstOrNull { it.bleeding != BleedingIntensity.SPOTTING || named(it) }?.date ?: continue
            // She knows better than the rules below, so her day counts whatever they'd say.
            if (start in periodBack.values) {
                starts += start
                continue
            }
            val prevStart = starts.lastOrNull()
            val counts = start == setupStart || run.any { it.bleeding != BleedingIntensity.SPOTTING }
            if (!ruledOut(start) && counts && (prevStart == null || daysBetween(prevStart, start) >= MIN_CYCLE_LENGTH)) {
                starts += start
                continue
            }
            // A bleed the rules skip still counts from the day she said her period started. A pregnancy still wins.
            run.firstOrNull { it.periodStarted }?.date?.takeUnless { ruledOut(it) }?.let { starts += it }
        }
        return starts
    }

    /** Two bleeds less than [MIN_CYCLE_LENGTH] days apart: [earlier] is a period start, [later] is where the second one begins. */
    data class UnclearBleed(val earlier: LocalDate, val later: LocalDate)

    /** Dry days after a bleed within which a bleed that's no heavier is just more of it. */
    private const val MAX_DRY_DAYS_IN_TAIL = 4

    /**
     * The newest bleed the rules can't tell apart from the period before it, so Solene asks her. Null when there is none.
     * It has real flow and isn't excluded, begins less than [MIN_CYCLE_LENGTH] days after the last of [starts]
     * before it, and the two aren't both marked [CycleDay.periodStarted]. A bleed at most [MAX_DRY_DAYS_IN_TAIL] dry
     * days after another one (excluded or not) and never heavier is its tail. Only bleeds of the last
     * [MAX_CYCLE_LENGTH] days, after her last pregnancy, while she isn't pregnant or waiting for her first period after one.
     */
    fun unclearBleed(
        days: List<CycleDay>,
        starts: List<LocalDate>,
        today: LocalDate,
        pregnancies: List<PregnancyRecord> = emptyList(),
    ): UnclearBleed? {
        if (pregnancies.any { it.isActive }) return null
        val lastEnd = pregnancies.mapNotNull { PregnancyDates.parseDate(it.endedDate) }.maxOrNull()
        if (lastEnd != null && starts.none { it.isAfter(lastEnd) }) return null
        val all = days.filter { it.bleeding != null && !it.date.isAfter(today) }.sortedBy { it.date }
        val counted = all.filter { !it.bleedingExcluded }
        for (run in runs(counted, { it.periodStarted || it.date in starts }).asReversed()) {
            val first = run.first().date
            if (daysBetween(first, today) > MAX_CYCLE_LENGTH || (lastEnd != null && !first.isAfter(lastEnd))) break
            if (run.all { it.bleeding == BleedingIntensity.SPOTTING }) continue
            val later = starts.firstOrNull { start -> run.any { it.date == start } }
                ?: run.first { it.bleeding != BleedingIntensity.SPOTTING || it.periodStarted }.date
            val earlier = starts.lastOrNull { it.isBefore(later) } ?: continue
            if (daysBetween(earlier, later) >= MIN_CYCLE_LENGTH) continue
            if (run.any { it.periodStarted } && bleedAround(counted, earlier).any { it.periodStarted }) continue
            // The bleed right before, excluded days included. Only days before this one, it may touch an excluded day.
            val before = runs(all.filter { it.date.isBefore(first) }).lastOrNull()
            if (before != null && daysBetween(before.last().date, first) - 1 <= MAX_DRY_DAYS_IN_TAIL &&
                run.maxOf { it.bleeding!! } <= before.maxOf { it.bleeding!! }
            ) {
                continue
            }
            return UnclearBleed(earlier, later)
        }
        return null
    }

    /** The bleed [date] is in: the bleeding days of [days] around it, without excluded ones. Empty without bleeding there. */
    fun bleedAround(days: List<CycleDay>, date: LocalDate): List<CycleDay> =
        runs(days.filter { it.bleeding != null && !it.bleedingExcluded }.sortedBy { it.date }, { it.periodStarted || it.date == date })
            .firstOrNull { run -> run.any { it.date == date } }
            .orEmpty()

    /**
     * [sorted] bleeding days split into bleeds. One ends after more than [MAX_BREAK_IN_BLEEDING] dry days, and real
     * flow or a day [named] after more than [MAX_SPOTTING_DAYS] days of only spotting starts a new one. So does every
     * day in [ownStart].
     */
    private fun runs(
        sorted: List<CycleDay>,
        named: (CycleDay) -> Boolean = { it.periodStarted },
        ownStart: Collection<LocalDate> = emptySet(),
    ): List<List<CycleDay>> {
        val runs = mutableListOf<MutableList<CycleDay>>()
        lateinit var lastFlow: LocalDate
        for (day in sorted) {
            val last = runs.lastOrNull()?.last()
            val flow = day.bleeding != BleedingIntensity.SPOTTING || named(day)
            if (last == null || daysBetween(last.date, day.date) > MAX_BREAK_IN_BLEEDING + 1 || day.date in ownStart ||
                flow && daysBetween(lastFlow, day.date) > MAX_SPOTTING_DAYS + 1
            ) {
                runs += mutableListOf(day)
                lastFlow = day.date
            } else {
                runs.last() += day
            }
            if (flow) lastFlow = day.date
        }
        return runs
    }

    private fun bleedingDays(days: List<CycleDay>, today: LocalDate): List<CycleDay> = days
        .filter { it.bleeding != null && !it.bleedingExcluded && !it.date.isAfter(today) }
        .sortedBy { it.date }

    private fun daysBetween(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt()
}
