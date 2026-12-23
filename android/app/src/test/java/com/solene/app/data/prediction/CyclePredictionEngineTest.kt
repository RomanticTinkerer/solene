package com.solene.app.data.prediction

import com.solene.app.data.datastore.UserProfile
import com.solene.app.data.fertility.FertilitySigns
import com.solene.app.domain.model.BleedingIntensity
import com.solene.app.domain.model.CycleDay
import com.solene.app.domain.model.MucusQuality
import com.solene.app.domain.model.TestResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.roundToInt

class CyclePredictionEngineTest {

    private val engine = TestModels.engine()
    private val start = LocalDate.of(2026, 9, 1)
    private val today = LocalDate.of(2026, 9, 10)

    private fun profile(
        average: Int = 30,
        history: List<Int> = emptyList(),
        ovulationDay: Int? = null,
        lutealLength: Int? = null,
    ) = UserProfile(
        onboardingCompleted = true,
        lastPeriodDate = start,
        averageCycleLength = average,
        averagePeriodLength = 5,
        priorCycleLengths = history,
        typicalOvulationDay = ovulationDay,
        typicalLutealLength = lutealLength,
    )

    private fun predict(profile: UserProfile) =
        requireNotNull(engine.predict(profile, emptyList(), start, today))

    private fun bleedingOn(offset: Int, intensity: BleedingIntensity = BleedingIntensity.MEDIUM) =
        CycleDay(date = start.plusDays(offset.toLong()), bleeding = intensity)

    private fun symptoCycle(cycleStart: LocalDate, days: Int, ovulationDay: Int): List<CycleDay> =
        (1..days).map { day ->
            CycleDay(
                date = cycleStart.plusDays(day - 1L),
                bleeding = BleedingIntensity.MEDIUM.takeIf { day <= 4 },
                temperature = if (day <= ovulationDay) 36.4 else 36.8,
                mucus = when {
                    day <= 4 -> null
                    day in ovulationDay - 2..ovulationDay -> MucusQuality.EGG_WHITE
                    else -> MucusQuality.DRY
                },
            )
        }

    @Test
    fun keepsTheUsersOwnLengthWithoutEnoughHistory() {
        val prediction = predict(profile(average = 40))
        assertEquals(40, prediction.predictedCycleLength)
        assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        assertEquals(start.plusDays(40), prediction.predictedNextPeriod)
    }

    @Test
    fun usesThePersonalMeanFromThreeCyclesEvenWhenTheyVary() {
        val prediction = predict(profile(average = 49, history = listOf(40, 58, 42, 60, 41, 55)))
        assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        assertEquals(49, prediction.predictedCycleLength)
    }

    @Test
    fun usesTheModelWithOneOrTwoCycles() {
        for (history in listOf(listOf(40), listOf(26, 31))) {
            val prediction = predict(profile(average = 30, history = history))
            assertEquals(PredictionSource.MODEL, prediction.lengthSource)
            assertEquals(PredictionSource.LUTEAL_ESTIMATE, prediction.ovulationSource)
            assertTrue(prediction.predictedCycleLength in CyclePredictionEngine.MIN_CYCLE_LENGTH..CycleHistory.MAX_CYCLE_LENGTH)
        }
    }

    @Test
    fun anEnteredOvulationDayBeatsTheModel() {
        val prediction = predict(profile(average = 32, history = listOf(32), ovulationDay = 16))
        assertEquals(16, prediction.predictedOvulationDay)
        assertEquals(PredictionSource.USER_ENTERED, prediction.ovulationSource)
    }

    @Test
    fun usesTheEnteredOvulationDayBeforeTheLutealRule() {
        val prediction = predict(profile(average = 32, ovulationDay = 16))
        assertEquals(16, prediction.predictedOvulationDay)
        assertEquals(PredictionSource.USER_ENTERED, prediction.ovulationSource)
    }

    @Test
    fun derivesOvulationFromAnEnteredLutealLength() {
        assertEquals(18, predict(profile(average = 30, lutealLength = 12)).predictedOvulationDay)
    }

    @Test
    fun fallsBackToFourteenDaysBeforeThePeriod() {
        val prediction = predict(profile(average = 32))
        assertEquals(18, prediction.predictedOvulationDay)
        assertEquals(PredictionSource.LUTEAL_ESTIMATE, prediction.ovulationSource)
    }

    @Test
    fun encodesCompletedCycleBleedingOnTheTrainingScales() {
        val earlier = start.minusDays(28)
        val days = listOf(
            BleedingIntensity.HEAVY,
            BleedingIntensity.MEDIUM,
            BleedingIntensity.LIGHT,
            BleedingIntensity.SPOTTING,
        ).mapIndexed { offset, intensity ->
            CycleDay(date = earlier.plusDays(offset.toLong()), bleeding = intensity)
        } + bleedingOn(0, BleedingIntensity.HEAVY)

        val features = engine.buildFeatures(
            profile(),
            days,
            start,
            history = listOf(28),
            periodStarts = listOf(earlier, start),
        )

        assertEquals(6, features.size)
        assertEquals(28.0, features.getValue("LengthofCycle")!!, 0.0)
        assertEquals(28.0, features.getValue("MeanCycleLength")!!, 0.0)
        assertEquals(7.0, features.getValue("TotalMensesScore")!!, 0.0)
        assertEquals(7.0, features.getValue("MeanBleedingIntensity")!!, 0.0)
        assertEquals(4.0, features.getValue("LengthofMenses")!!, 0.0)
        assertEquals(4.0, features.getValue("MeanMensesLength")!!, 0.0)
    }

    @Test
    fun trackedHistoryWinsOverTheStatedAverage() {
        val prediction = requireNotNull(
            engine.predict(profile(average = 28), emptyList(), start, today, history = listOf(35, 36, 35)),
        )
        assertEquals(35, prediction.predictedCycleLength)
        assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
    }

    @Test
    fun averagesMensesFeaturesOverCompletedLoggedPeriodsOnly() {
        val earliest = start.minusDays(58)
        val earlier = start.minusDays(30)
        val days = listOf(
            CycleDay(date = earliest, bleeding = BleedingIntensity.HEAVY),
            CycleDay(date = earliest.plusDays(1), bleeding = BleedingIntensity.HEAVY),
            CycleDay(date = earlier, bleeding = BleedingIntensity.LIGHT),
            bleedingOn(0, BleedingIntensity.HEAVY),
        )
        val features = engine.buildFeatures(
            profile(),
            days,
            start,
            history = listOf(28, 30),
            periodStarts = listOf(earliest, earlier, start),
        )

        assertEquals(1.0, features.getValue("LengthofMenses")!!, 0.0)
        assertEquals(1.5, features.getValue("MeanMensesLength")!!, 0.0)
        assertEquals(1.0, features.getValue("TotalMensesScore")!!, 0.0)
        assertEquals(3.5, features.getValue("MeanBleedingIntensity")!!, 0.0)
    }

    @Test
    fun usesMeasuredShiftInCurrentCycleAndMeanOfPastMeasuredDaysOverModel() {
        val cycle1 = start.minusDays(58)
        val cycle2 = start.minusDays(29)
        val pastDays = symptoCycle(cycle1, days = 29, ovulationDay = 13) +
            symptoCycle(cycle2, days = 29, ovulationDay = 15)
        val starts = listOf(cycle1, cycle2, start)

        // Past measured days (13 and 15) -> mean 14 beats both the model and typicalOvulationDay.
        val fromPast = requireNotNull(
            engine.predict(
                profile = profile(average = 29, history = listOf(29, 29), ovulationDay = 19),
                loggedDays = pastDays,
                cycleStart = start,
                today = today,
                history = listOf(29, 29),
                periodStarts = starts,
            ),
        )
        assertEquals(PredictionSource.MODEL, fromPast.lengthSource)
        assertEquals(14, fromPast.predictedOvulationDay)
        assertEquals(PredictionSource.USER_AVERAGE, fromPast.ovulationSource)

        // Confirmed shift in current cycle -> measured ovulation day (17) wins with MEASURED.
        val withCurrentShift = pastDays + symptoCycle(start, days = 21, ovulationDay = 17)
        val measured = requireNotNull(
            engine.predict(
                profile = profile(average = 29, history = listOf(29, 29), ovulationDay = 19),
                loggedDays = withCurrentShift,
                cycleStart = start,
                today = start.plusDays(20),
                history = listOf(29, 29),
                periodStarts = starts,
            ),
        )
        assertEquals(17, measured.predictedOvulationDay)
        assertEquals(PredictionSource.MEASURED, measured.ovulationSource)
    }

    @Test
    fun usesLhTestsOnlyWhenTheCycleHasNoTemperatureShift() {
        fun predictWith(days: List<CycleDay>) = requireNotNull(
            engine.predict(
                profile = profile(average = 29),
                loggedDays = days,
                cycleStart = start,
                today = start.plusDays(20),
                periodStarts = listOf(start),
            ),
        )
        val surge = CycleDay(start.plusDays(11), ovulationTest = TestResult.POSITIVE)

        val lhOnly = predictWith(listOf(surge))
        assertEquals(13, lhOnly.predictedOvulationDay)
        assertEquals(PredictionSource.LH_TEST, lhOnly.ovulationSource)

        val both = predictWith(
            symptoCycle(start, days = 21, ovulationDay = 17)
                .map { if (it.date == surge.date) it.copy(ovulationTest = TestResult.POSITIVE) else it },
        )
        assertEquals(17, both.predictedOvulationDay)
        assertEquals(PredictionSource.MEASURED, both.ovulationSource)
    }

    @Test
    fun aLateMeasuredOvulationMovesThePeriodButNeverForward() {
        fun nextPeriod(days: List<CycleDay>) = requireNotNull(
            engine.predict(profile(average = 28), days, start, start.plusDays(40), periodStarts = listOf(start)),
        ).predictedNextPeriod

        // Ovulation on day 30, by temperature and by a test on day 29.
        val expected = start.plusDays(29 + 14)
        assertEquals(expected, nextPeriod(symptoCycle(start, days = 34, ovulationDay = 30)))
        assertEquals(expected, nextPeriod(listOf(CycleDay(start.plusDays(28), ovulationTest = TestResult.POSITIVE))))
        // An early one leaves the date alone.
        assertEquals(start.plusDays(28), nextPeriod(symptoCycle(start, days = 20, ovulationDay = 11)))
        assertEquals(start.plusDays(28), nextPeriod(emptyList()))
    }

    @Test
    fun pastOvulationsMixLhAndTemperaturePerCycle() {
        val starts = listOf(start.minusDays(87), start.minusDays(58), start.minusDays(29), start)
        fun positive(cycleStart: LocalDate, day: Int) =
            CycleDay(cycleStart.plusDays(day - 1L), ovulationTest = TestResult.POSITIVE)
        val days = symptoCycle(starts[0], days = 29, ovulationDay = 13) +
            // LH only: surge on day 15, ovulation day 16
            positive(starts[1], 15) +
            // both: the temperature shift (15) beats the LH surge (ovulation 11)
            symptoCycle(starts[2], days = 29, ovulationDay = 15)
                .map { if (it.date == starts[2].plusDays(9)) it.copy(ovulationTest = TestResult.POSITIVE) else it }
        fun predictWith(nfpMethod: String) = requireNotNull(
            engine.predict(
                profile(average = 29).copy(nfpMethod = nfpMethod),
                days,
                start,
                today,
                history = listOf(29, 29, 29),
                periodStarts = starts,
            ),
        )

        // median of 13, 16, 15
        val mixed = predictWith(FertilitySigns.MUCUS.label)
        assertEquals(15, mixed.predictedOvulationDay)
        assertEquals(PredictionSource.USER_AVERAGE, mixed.ovulationSource)

        // signs off: temperatures are ignored but LH tests still count, median of 16 and 11
        val lhOnly = predictWith(FertilitySigns.OFF.label)
        assertEquals(14, lhOnly.predictedOvulationDay)
        // an earlier cycle's ovulation never moves the period
        assertEquals(mixed.predictedNextPeriod, lhOnly.predictedNextPeriod)
    }

    @Test
    fun dropsOutlierGapsAndUsesOnlyTheLastSixCycles() {
        assertEquals(28, predict(profile(history = listOf(28, 28, 56, 28, 28))).predictedCycleLength)
        assertEquals(29, predict(profile(history = listOf(120, 29, 28))).predictedCycleLength)
        assertEquals(
            30,
            predict(profile(history = listOf(22, 22, 22, 22, 22, 22, 30, 30, 30, 30, 30, 30))).predictedCycleLength,
        )

        val starts = listOf(start.minusDays(135), start.minusDays(105), start.minusDays(60), start.minusDays(30), start)
        val pastDays = symptoCycle(starts[0], 30, 14) +
            symptoCycle(starts[1], 45, 30) +
            symptoCycle(starts[2], 30, 14) +
            symptoCycle(starts[3], 30, 14)
        val ovPrediction = requireNotNull(
            engine.predict(profile(history = listOf(30, 45, 30, 30)), pastDays, start, today, listOf(30, 45, 30, 30), starts),
        )
        assertEquals(14, ovPrediction.predictedOvulationDay)
    }

    @Test
    fun dropsOnboardingOvulationAndLutealGuessesOncePersonalHistoryReachesThreeCycles() {
        val ovEntered = requireNotNull(
            engine.predict(
                profile(average = 28, history = listOf(35, 36, 34), ovulationDay = 14),
                emptyList(),
                start,
                today,
            ),
        )
        assertEquals(21, ovEntered.predictedOvulationDay)
        assertEquals(PredictionSource.LUTEAL_ESTIMATE, ovEntered.ovulationSource)

        val lutealEntered = requireNotNull(
            engine.predict(
                profile(average = 28, history = listOf(35, 36, 34), lutealLength = 10),
                emptyList(),
                start,
                today,
            ),
        )
        assertEquals(21, lutealEntered.predictedOvulationDay)
        assertEquals(PredictionSource.LUTEAL_ESTIMATE, lutealEntered.ovulationSource)
    }

    @Test
    fun autoPolicyKeepsTheDefaultRule() {
        val auto = profile(history = listOf(26, 31)).copy(predictionPolicy = PredictionPolicy.AUTO)
        assertEquals(PredictionSource.MODEL, predict(auto).lengthSource)
        assertEquals(PredictionSource.USER_AVERAGE, predict(auto.copy(priorCycleLengths = listOf(28, 29, 30))).lengthSource)
    }

    @Test
    fun preferMeanSkipsTheModelWithTwoCycles() {
        val prediction = predict(profile(history = listOf(26, 31)).copy(predictionPolicy = PredictionPolicy.PREFER_MEAN))
        assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        assertEquals(29, prediction.predictedCycleLength)
    }

    @Test
    fun preferModelUsesTheModelFromThreeCycles() {
        val prediction = predict(profile(history = listOf(28, 29, 30)).copy(predictionPolicy = PredictionPolicy.PREFER_MODEL))
        assertEquals(PredictionSource.MODEL, prediction.lengthSource)
        assertEquals(PredictionSource.USER_AVERAGE, predict(profile().copy(predictionPolicy = PredictionPolicy.PREFER_MODEL)).lengthSource)
    }

    @Test
    fun internalsReportTheSourcesUsedForTwoAndFourCycles() {
        fun internals(history: List<Int>) = requireNotNull(
            engine.internals(profile(history = history), emptyList(), start, today, history, listOf(start)),
        )

        val two = internals(listOf(29, 31))
        assertEquals(PredictionSource.MODEL, two.prediction.lengthSource)
        assertEquals(PredictionSource.LUTEAL_ESTIMATE, two.prediction.ovulationSource)
        assertEquals(two.prediction.predictedCycleLength, two.modelLength!!.roundToInt())
        assertTrue(two.lengthReason.startsWith("Auto: the model"))

        val four = internals(listOf(28, 30, 29, 31))
        assertEquals(PredictionSource.USER_AVERAGE, four.prediction.lengthSource)
        assertEquals(PredictionSource.LUTEAL_ESTIMATE, four.prediction.ovulationSource)
        assertEquals(30, four.recentMedian)
        assertTrue(four.lengthReason.startsWith("Auto: recent median"))
        assertEquals(6, four.features.size)
        assertEquals(null, four.features["TotalMensesScore"])
        assertEquals(2.2013422818791946, four.heldOut!!.mae!!, 1e-9)
    }

    @Test
    fun longCyclesCountAsTheyAreAndSkipTheModel() {
        // One and two cycles would normally go to the model, which stops at 60.
        for (history in listOf(listOf(75), listOf(75, 77), listOf(75, 74, 76))) {
            val prediction = predict(profile(history = history))
            assertEquals(history.average().roundToInt(), prediction.predictedCycleLength)
            assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        }
        assertEquals(80, predict(profile(average = 80)).predictedCycleLength)

        fun model(score: Double) = CyclePredictionEngine {
            XgbOnDeviceModel(
                XgbModelPayload("test", score, emptyList(), emptyList()),
                XgbModelMeta("cycle_length", emptyList(), emptyMap(), ClampRange(18.0, 99.0)),
            )
        }
        val capped = requireNotNull(model(80.0).predict(profile(history = listOf(55)), emptyList(), start, today, listOf(55)))
        assertEquals(PredictionSource.MODEL, capped.lengthSource)
        assertEquals(60, capped.predictedCycleLength)
    }

    @Test
    fun extremeLengthsAndABrokenModelStayFinite() {
        val plain = CyclePredictionEngine { null }
        val huge = requireNotNull(
            plain.predict(profile(), emptyList(), start, today, history = List(4) { 1_500_000_000 }),
        )
        assertEquals(99, huge.predictedCycleLength)

        val histories = listOf(
            listOf(15),
            listOf(90),
            listOf(200),
            listOf(28),
            listOf(26, 31),
            listOf(28, 29, 30),
            listOf(28, 29, 27, 30, 31),
            listOf(15, 90, 200, 280),
        )
        for (history in histories) {
            val prediction = requireNotNull(
                plain.predict(profile(average = 0), emptyList(), start, today, history = history),
            )
            assertTrue(prediction.predictedCycleLength in CyclePredictionEngine.MIN_CYCLE_LENGTH..CycleHistory.MAX_CYCLE_LENGTH)
            assertTrue(prediction.predictedOvulationDay in CyclePredictionEngine.MIN_OVULATION_DAY until prediction.predictedCycleLength)
        }
        assertEquals(30, predict(profile()).predictedCycleLength)
        assertNull(plain.predict(profile(average = 0), emptyList(), start, today, history = emptyList()))
        assertEquals(0.0, CyclePredictionEngine.sampleStandardDeviation(emptyList()), 0.0)
        assertEquals(0.0, CyclePredictionEngine.sampleStandardDeviation(listOf(200)), 0.0)
        assertTrue(CyclePredictionEngine.sampleStandardDeviation(listOf(15, 90, 200)).isFinite())

        fun broken(score: Double) = CyclePredictionEngine {
            XgbOnDeviceModel(
                XgbModelPayload("test", score, emptyList(), emptyList()),
                XgbModelMeta("cycle_length", emptyList(), emptyMap(), ClampRange(18.0, 60.0)),
            )
        }
        for (score in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val prediction = requireNotNull(
                broken(score).predict(profile(history = listOf(28)), emptyList(), start, today, history = listOf(28)),
            )
            assertEquals(28, prediction.predictedCycleLength)
            assertEquals(PredictionSource.USER_AVERAGE, prediction.lengthSource)
        }
    }
}
