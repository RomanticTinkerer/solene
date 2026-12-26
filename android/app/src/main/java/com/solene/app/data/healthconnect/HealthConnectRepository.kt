package com.solene.app.data.healthconnect

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.feature.ExperimentalFeatureAvailabilityApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong
import kotlin.reflect.KClass

/**
 * Health Connect integration for Solene.
 *
 * Reads vitals data (heart rate, SpO2, body temperature, respiratory rate,
 * blood pressure, resting heart rate, steps, sleep) from Health Connect
 * and exposes them as simple data classes for UI consumption.
 */

data class HealthVitals(
    val heartRate: Long? = null,
    val heartRateTimestamp: Instant? = null,
    val restingHeartRate: Long? = null,
    val oxygenSaturation: Double? = null,
    val bodyTemperature: Double? = null,
    val respiratoryRate: Double? = null,
    val systolicBp: Double? = null,
    val diastolicBp: Double? = null,
    val stepsToday: Long? = null,
    val sleepDurationMinutes: Long? = null,
)

/** Today's totals for the evening check. Each is null when it can't be read. */
data class TodayActivity(val steps: Long? = null, val activeKcal: Long? = null)

enum class HealthConnectAvailability {
    AVAILABLE,
    NOT_INSTALLED,
    NOT_SUPPORTED,
}

class HealthConnectRepository(private val context: Context) {

    companion object {
        val BASAL_TEMPERATURE_PERMISSION =
            HealthPermission.getReadPermission(BasalBodyTemperatureRecord::class)
        val MENSTRUATION_PERMISSION =
            HealthPermission.getReadPermission(MenstruationFlowRecord::class)
        val MENSTRUATION_WRITE_PERMISSION =
            HealthPermission.getWritePermission(MenstruationFlowRecord::class)
        val STEPS_PERMISSION =
            HealthPermission.getReadPermission(StepsRecord::class)
        val ACTIVE_CALORIES_PERMISSION =
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        val WEIGHT_PERMISSION =
            HealthPermission.getReadPermission(WeightRecord::class)
        const val BACKGROUND_READ_PERMISSION =
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        /** Data older than 30 days before the first grant. Asked for with the period import. */
        const val HISTORY_PERMISSION =
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

        val PERMISSIONS = setOf(
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(OxygenSaturationRecord::class),
            HealthPermission.getReadPermission(BodyTemperatureRecord::class),
            BASAL_TEMPERATURE_PERMISSION,
            HealthPermission.getReadPermission(SkinTemperatureRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(RespiratoryRateRecord::class),
            HealthPermission.getReadPermission(BloodPressureRecord::class),
            STEPS_PERMISSION,
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            WEIGHT_PERMISSION,
        )
    }

    fun checkAvailability(): HealthConnectAvailability {
        val status = HealthConnectClient.getSdkStatus(context)
        return when (status) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.NOT_INSTALLED
            else -> HealthConnectAvailability.NOT_SUPPORTED
        }
    }

    private fun getClient(): HealthConnectClient = HealthConnectClient.getOrCreate(context)

    fun getPermissionContract(): androidx.activity.result.contract.ActivityResultContract<Set<String>, Set<String>> {
        return PermissionController.createRequestPermissionResultContract()
    }

    /** Users may grant only some vitals; whatever was granted is shown. */
    suspend fun hasAnyPermission(): Boolean {
        return try {
            val granted = getClient().permissionController.getGrantedPermissions()
            PERMISSIONS.any { it in granted }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun hasBasalTemperaturePermission(): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            BASAL_TEMPERATURE_PERMISSION in getClient().permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            false
        }
    }

    suspend fun hasHistoryPermission(): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            HISTORY_PERMISSION in getClient().permissionController.getGrantedPermissions()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun hasMenstruationPermission(): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            MENSTRUATION_PERMISSION in getClient().permissionController.getGrantedPermissions()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun hasMenstruationWritePermission(): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            MENSTRUATION_WRITE_PERMISSION in getClient().permissionController.getGrantedPermissions()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes or deletes Solene's own flow record for one day. The fixed clientRecordId makes a
     * rewrite replace the old record instead of adding a second one. Never throws, so logging
     * a day keeps working when Health Connect is missing or denied.
     */
    suspend fun writeMenstruationFlow(change: MenstruationWriteBack) {
        if (!hasMenstruationWritePermission()) return
        try {
            val id = "solene-flow-${change.date}"
            if (change.flow == null) {
                getClient().deleteRecords(MenstruationFlowRecord::class, emptyList(), listOf(id))
            } else {
                // Noon keeps the record on the same date when the importer maps it back. Before noon
                // that's still to come, and Android refuses a record from the future, so then it's now.
                val noon = change.date.atTime(12, 0).atZone(ZoneId.systemDefault())
                val now = ZonedDateTime.now(noon.zone)
                val time = if (noon.isAfter(now) && now.toLocalDate() == change.date) now else noon
                val metadata = Metadata(
                    clientRecordId = id,
                    clientRecordVersion = System.currentTimeMillis(),
                    recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
                )
                getClient().insertRecords(
                    listOf(MenstruationFlowRecord(time.toInstant(), time.offset, change.flow, metadata)),
                )
            }
        } catch (_: Exception) {
        }
    }

    suspend fun hasWeightPermission(): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            WEIGHT_PERMISSION in getClient().permissionController.getGrantedPermissions()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads [WeightRecord] entries for the last [days] days as `(time, kilograms)` pairs.
     * Returns an empty list when Health Connect is unavailable or permission is denied.
     */
    suspend fun readWeightRecords(days: Int = 365): List<Pair<Instant, Double>> {
        if (days <= 0 || !hasWeightPermission()) return emptyList()
        val client = getClient()
        val now = Instant.now()
        val range = TimeRangeFilter.between(now.minus(days.toLong(), ChronoUnit.DAYS), now)
        return readAllRecords(client, WeightRecord::class, range).map {
            it.time to it.weight.inKilograms
        }
    }

    /**
     * Reads all [MenstruationFlowRecord] and [MenstruationPeriodRecord] entries accessible
     * to Solene, minus the ones Solene wrote itself so write-back never comes back as an import.
     * Returns empty lists when permission is missing.
     */
    suspend fun readMenstruationRecords(): Pair<List<MenstruationFlowSample>, List<MenstruationPeriodSample>> {
        if (!hasMenstruationPermission()) return emptyList<MenstruationFlowSample>() to emptyList()
        val client = getClient()
        val range = TimeRangeFilter.between(Instant.EPOCH, Instant.now().plus(1, ChronoUnit.DAYS))
        val ownPackage = context.packageName
        val flows = readAllRecords(client, MenstruationFlowRecord::class, range)
            .filter { it.metadata.dataOrigin.packageName != ownPackage }
            .map { MenstruationFlowSample(it.time, it.zoneOffset, it.flow) }
        val periods = readAllRecords(client, MenstruationPeriodRecord::class, range).map {
            MenstruationPeriodSample(it.startTime, it.startZoneOffset, it.endTime, it.endZoneOffset)
        }
        return flows to periods
    }

    @OptIn(ExperimentalFeatureAvailabilityApi::class)
    fun isBackgroundReadAvailable(): Boolean =
        isFeatureAvailable(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)

    /** An older Health Connect only ever hands out 30 days, so there's nothing to ask for. */
    @OptIn(ExperimentalFeatureAvailabilityApi::class)
    fun isHistoryReadAvailable(): Boolean =
        isFeatureAvailable(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)

    @OptIn(ExperimentalFeatureAvailabilityApi::class)
    private fun isFeatureAvailable(feature: Int): Boolean {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return runCatching {
            getClient().features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        }.getOrDefault(false)
    }

    fun wellbeingPermissions(): Set<String> =
        if (isBackgroundReadAvailable()) {
            setOf(STEPS_PERMISSION, ACTIVE_CALORIES_PERMISSION, BACKGROUND_READ_PERMISSION)
        } else {
            setOf(STEPS_PERMISSION, ACTIVE_CALORIES_PERMISSION)
        }

    suspend fun missingWellbeingPermissions(): Set<String> {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return emptySet()
        return try {
            val required = wellbeingPermissions()
            val granted = getClient().permissionController.getGrantedPermissions()
            if (required.all { it in granted }) emptySet() else required
        } catch (_: Exception) {
            emptySet()
        }
    }

    /**
     * Reads today's steps and active calories for the evening check, each only when granted.
     * With [background] set (alarm context) it also needs background read access.
     */
    suspend fun readTodayActivity(background: Boolean): TodayActivity {
        if (if (background) !isBackgroundReadAvailable() else checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            return TodayActivity()
        }
        return try {
            val granted = getClient().permissionController.getGrantedPermissions()
            if (background && BACKGROUND_READ_PERMISSION !in granted) return TodayActivity()
            val readSteps = STEPS_PERMISSION in granted
            val readKcal = ACTIVE_CALORIES_PERMISSION in granted
            if (!readSteps && !readKcal) return TodayActivity()
            val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
            val response = getClient().aggregate(
                AggregateRequest(
                    metrics = buildSet {
                        if (readSteps) add(StepsRecord.COUNT_TOTAL)
                        if (readKcal) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                    },
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, Instant.now()),
                ),
            )
            TodayActivity(
                steps = if (readSteps) response[StepsRecord.COUNT_TOTAL] ?: 0L else null,
                activeKcal = if (readKcal) {
                    response[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToLong() ?: 0L
                } else {
                    null
                },
            )
        } catch (_: Exception) {
            TodayActivity()
        }
    }

    /**
     * Reads the latest [BasalBodyTemperatureRecord] for [date] when permission is already granted.
     * Never falls back to BodyTemperatureRecord or SkinTemperatureRecord.
     */
    suspend fun readBasalTemperatureForDate(date: LocalDate): TemperaturePrefill? {
        if (!hasBasalTemperaturePermission()) return null
        val client = getClient()
        val defaultZone = ZoneId.systemDefault()
        val range = TimeRangeFilter.between(
            date.minusDays(1).atStartOfDay(defaultZone).toInstant(),
            date.plusDays(2).atStartOfDay(defaultZone).toInstant(),
        )
        val samples = readAllRecords(client, BasalBodyTemperatureRecord::class, range).map {
            InstantVitalSample(it.time, it.zoneOffset, it.temperature.inCelsius, it.metadata.dataOrigin.packageName)
        }
        return resolveTemperaturePrefill(
            loggedTemperature = null,
            basalRecords = samples,
            targetDate = date,
            fallbackZone = defaultZone,
        )
    }

    /**
     * Reads one [DailyWearableSummary] per calendar day for the last [days] days.
     */
    suspend fun readDailyHistory(days: Int): List<DailyWearableSummary> {
        if (days <= 0) return emptyList()
        val today = LocalDate.now()
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            return buildDailyWearableHistory(days = days, endDate = today)
        }

        val client = getClient()
        val defaultZone = ZoneId.systemDefault()
        val startDate = today.minusDays((days - 1).toLong())
        // Pad +/- 1 day in system zone so records in any ZoneOffset falling on [startDate..today] are fetched.
        val instantRange = TimeRangeFilter.between(
            startDate.minusDays(1).atStartOfDay(defaultZone).toInstant(),
            today.plusDays(2).atStartOfDay(defaultZone).toInstant(),
        )

        val restingHr = readAllRecords(client, RestingHeartRateRecord::class, instantRange).map {
            InstantVitalSample(it.time, it.zoneOffset, it.beatsPerMinute, it.metadata.dataOrigin.packageName)
        }
        val basalTemp = readAllRecords(client, BasalBodyTemperatureRecord::class, instantRange).map {
            InstantVitalSample(it.time, it.zoneOffset, it.temperature.inCelsius, it.metadata.dataOrigin.packageName)
        }
        val skinTemp = readAllRecords(client, SkinTemperatureRecord::class, instantRange).mapNotNull { record ->
            val deltas = record.deltas
            if (deltas.isEmpty()) {
                null
            } else {
                IntervalVitalSample(
                    startTime = record.startTime,
                    startZoneOffset = record.startZoneOffset,
                    endTime = record.endTime,
                    endZoneOffset = record.endZoneOffset,
                    value = deltas.map { it.delta.inCelsius }.average(),
                    sourceApp = record.metadata.dataOrigin.packageName,
                )
            }
        }
        val sleep = readAllRecords(client, SleepSessionRecord::class, instantRange).map {
            IntervalVitalSample(
                startTime = it.startTime,
                startZoneOffset = it.startZoneOffset,
                endTime = it.endTime,
                endZoneOffset = it.endZoneOffset,
                value = ChronoUnit.MINUTES.between(it.startTime, it.endTime).coerceAtLeast(0),
                sourceApp = it.metadata.dataOrigin.packageName,
            )
        }
        val stepsByDate = readDailySteps(client, startDate, today)

        return buildDailyWearableHistory(
            days = days,
            endDate = today,
            restingHeartRate = restingHr,
            basalTemperature = basalTemp,
            skinTemperatureDelta = skinTemp,
            sleepSessions = sleep,
            stepsByDate = stepsByDate,
            fallbackZone = defaultZone,
        )
    }

    /**
     * Reads the latest vitals from Health Connect, looking back up to 24 hours
     * for most records, and up to 7 days for steps and sleep.
     */
    suspend fun readVitals(): HealthVitals {
        val client = getClient()
        val now = Instant.now()
        val last24h = now.minus(24, ChronoUnit.HOURS)
        val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()

        val heartRate = readLatestHeartRate(client, last24h, now)
        val restingHr = readLatestRestingHeartRate(client, last24h, now)
        val spo2 = readLatestOxygenSaturation(client, last24h, now)
        val temp = readLatestBodyTemperature(client, last24h, now)
        val respRate = readLatestRespiratoryRate(client, last24h, now)
        val bp = readLatestBloodPressure(client, last24h, now)
        val steps = readStepsToday(client, startOfDay, now)
        val sleep = readLatestSleep(client, now.minus(1, ChronoUnit.DAYS), now)

        return HealthVitals(
            heartRate = heartRate?.first,
            heartRateTimestamp = heartRate?.second,
            restingHeartRate = restingHr,
            oxygenSaturation = spo2,
            bodyTemperature = temp,
            respiratoryRate = respRate,
            systolicBp = bp?.first,
            diastolicBp = bp?.second,
            stepsToday = steps,
            sleepDurationMinutes = sleep,
        )
    }

    private suspend fun <T : Record> readAllRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        timeRangeFilter: TimeRangeFilter,
    ): List<T> {
        return try {
            val all = mutableListOf<T>()
            var pageToken: String? = null
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = recordType,
                        timeRangeFilter = timeRangeFilter,
                        pageToken = pageToken,
                    ),
                )
                all.addAll(response.records)
                pageToken = response.pageToken
            } while (pageToken != null)
            all
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun readDailySteps(
        client: HealthConnectClient,
        startDate: LocalDate,
        endDate: LocalDate,
    ): Map<LocalDate, Long> {
        return try {
            val buckets = client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(
                        startDate.atStartOfDay(),
                        endDate.plusDays(1).atStartOfDay(),
                    ),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            )
            buildMap {
                for (bucket in buckets) {
                    val count = bucket.result[StepsRecord.COUNT_TOTAL]
                    if (count != null && count > 0) {
                        put(bucket.startTime.toLocalDate(), count)
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private suspend fun readLatestHeartRate(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Pair<Long, Instant>? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records
                .flatMap { record -> record.samples.map { it.beatsPerMinute to it.time } }
                .maxByOrNull { it.second }
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestRestingHeartRate(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Long? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = RestingHeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records.lastOrNull()?.beatsPerMinute
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestOxygenSaturation(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Double? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = OxygenSaturationRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records.lastOrNull()?.percentage?.value
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestBodyTemperature(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Double? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = BodyTemperatureRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records.lastOrNull()?.temperature?.inCelsius
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestRespiratoryRate(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Double? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = RespiratoryRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records.lastOrNull()?.rate
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestBloodPressure(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Pair<Double, Double>? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = BloodPressureRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response.records.lastOrNull()?.let {
                it.systolic.inMillimetersOfMercury to it.diastolic.inMillimetersOfMercury
            }
        } catch (e: Exception) { null }
    }

    private suspend fun readStepsToday(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Long? {
        return try {
            // aggregate() de-duplicates overlapping step sources (phone + watch).
            val response = client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            response[StepsRecord.COUNT_TOTAL]?.takeIf { it > 0 }
        } catch (e: Exception) { null }
    }

    private suspend fun readLatestSleep(
        client: HealthConnectClient, start: Instant, end: Instant,
    ): Long? {
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            val latest = response.records.lastOrNull() ?: return null
            ChronoUnit.MINUTES.between(latest.startTime, latest.endTime)
        } catch (e: Exception) { null }
    }
}
