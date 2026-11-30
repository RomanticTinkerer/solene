package com.solene.app.data.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's one source of "now". With [simulatedDate] set, every date read through
 * this clock lands on that day while the time of day stays real.
 */
@Singleton
class SoleneClock(private val base: Clock?) : Clock() {

    /** Follows the device clock and time zone, so a zone change still applies. */
    @Inject constructor() : this(null)

    @Volatile
    var simulatedDate: LocalDate? = null

    private val delegate: Clock get() = base ?: systemDefaultZone()

    override fun getZone(): ZoneId = delegate.zone

    override fun instant(): Instant {
        val date = simulatedDate ?: return delegate.instant()
        return LocalTime.now(delegate).atDate(date).atZone(zone).toInstant()
    }

    override fun withZone(zone: ZoneId): Clock = object : Clock() {
        override fun getZone(): ZoneId = zone
        override fun instant(): Instant = this@SoleneClock.instant()
        override fun withZone(zone: ZoneId): Clock = this@SoleneClock.withZone(zone)
    }
}
