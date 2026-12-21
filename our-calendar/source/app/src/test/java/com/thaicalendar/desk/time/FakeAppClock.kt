package com.thaicalendar.desk.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * นาฬิกาจำลองสำหรับเทสต์ deterministic (B-01) คุมได้ทั้งเวลาปฏิทินและเวลา monotonic
 */
class FakeAppClock(
    initialDateTime: LocalDateTime,
    private val zoneId: ZoneId = ZoneId.of("Asia/Bangkok"),
    initialElapsedMs: Long = 10_000L,
) : AppClock {

    constructor(
        initialDate: LocalDate,
        hour: Int = 9,
        minute: Int = 0,
        second: Int = 0,
        zoneId: ZoneId = ZoneId.of("Asia/Bangkok"),
    ) : this(
        initialDateTime = initialDate.atTime(hour, minute, second),
        zoneId = zoneId,
    )

    private var wallEpochMs: Long = initialDateTime.atZone(zoneId).toInstant().toEpochMilli()
    private var elapsedMs: Long = initialElapsedMs

    override fun today(): LocalDate =
        ZonedDateTime.ofInstant(instant(), zoneId).toLocalDate()

    override fun epochMillis(): Long = wallEpochMs

    override fun elapsedRealtimeMillis(): Long = elapsedMs

    override fun millisUntilNextMidnight(): Long {
        val now = ZonedDateTime.ofInstant(instant(), zoneId)
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zoneId)
        return (nextMidnight.toInstant().toEpochMilli() - wallEpochMs).coerceAtLeast(1L)
    }

    fun advanceBy(millis: Long) {
        require(millis >= 0L) { "millis must be non-negative: $millis" }
        wallEpochMs += millis
        elapsedMs += millis
    }

    fun setWallDateTime(dateTime: LocalDateTime) {
        wallEpochMs = dateTime.atZone(zoneId).toInstant().toEpochMilli()
    }
}
