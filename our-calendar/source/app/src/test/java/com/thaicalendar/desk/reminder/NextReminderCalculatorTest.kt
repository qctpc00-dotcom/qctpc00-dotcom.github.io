package com.thaicalendar.desk.reminder

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.DayInfo
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.RemoteFetchResponse
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 13-UNIT-001: ตัวคำนวณครั้งเตือนถัดไปตาม I/O Matrix ของ story 13 + golden ทุกวันพระ/วันหยุดปี 2569 */
class NextReminderCalculatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val zone: ZoneId = ZoneId.of("Asia/Bangkok")

    private val engine: CalendarEngine = CalendarEngine.withAdditionalThaiYearTypes(
        HolidayRepository.loadBundledCatalog().thaiLunarYearTypes,
    ).engine

    private lateinit var repo: HolidayRepository

    @Before
    fun setUp() {
        repo = HolidayRepository(
            storageDir = tempFolder.newFolder("holidays").toPath(),
            fetcher = { _, _ -> RemoteFetchResponse.Offline("test offline") },
        )
    }

    // ---- ฟิกซ์เจอร์ ----

    private val realLookup: ReminderDayLookup = { date -> engine.dayInfo(date) to repo.holidayOn(date) }

    /** lookup ข้อมูลจริง + วันหยุดสมมุติ (แทนที่ของจริง) */
    private fun lookupWith(fakeHolidays: Map<LocalDate, String>, realHolidays: Boolean = false): ReminderDayLookup = { date ->
        val fake = fakeHolidays[date]?.let { holiday(date, it) }
        engine.dayInfo(date) to (fake ?: if (realHolidays) repo.holidayOn(date) else null)
    }

    private fun holiday(date: LocalDate, name: String) = ResolvedHoliday(
        date = date,
        name = name,
        displayLabel = name,
        gov = true,
        bank = true,
        substitute = false,
        source = HolidaySource.BUNDLED,
    )

    private fun isPlainWanPhra(d: DayInfo) = d.thaiLunar?.isWanPhra == true && d.buddhistObservances.isEmpty()
    private fun isOrdinary(d: DayInfo) = d.thaiLunar?.isWanPhra != true && d.buddhistObservances.isEmpty()

    /** วันพระธรรมดาวันแรกตั้งแต่ [from] ที่ไม่ใช่วันหยุด และวันก่อนหน้าเป็นวันธรรมดา */
    private fun plainWanPhraFrom(from: LocalDate): LocalDate =
        generateSequence(from) { it.plusDays(1) }.first { d ->
            isPlainWanPhra(engine.dayInfo(d)) && repo.holidayOn(d) == null &&
                isOrdinary(engine.dayInfo(d.minusDays(1))) && repo.holidayOn(d.minusDays(1)) == null
        }

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun plan(
        now: Long,
        settings: ReminderSettings = ReminderSettings.DEFAULT,
        lookup: ReminderDayLookup = { d -> engine.dayInfo(d) to null },
        handled: ReminderSlotKey? = null,
    ) = NextReminderCalculator.plan(now, settings, lookup, handled, zone)

    // ---- I/O Matrix ----

    @Test
    fun normal_dayBeforeWanPhra_at10_slotIsTodayEve18() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val slot = plan(at(w.minusDays(1), 10)).slot!!
        assertEquals(at(w.minusDays(1), 18), slot.fireAtEpochMs)
        assertEquals(ReminderSlotKey(w, ReminderTiming.EVE), slot.key)
        assertEquals("พรุ่งนี้วันพระ", slot.message)
        assertTrue(slot.isWanPhra)
    }

    @Test
    fun afterEveHandled_at1801_slotIsTomorrowMorning07() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val slot = plan(at(w.minusDays(1), 18, 1), handled = ReminderSlotKey(w, ReminderTiming.EVE)).slot!!
        assertEquals(at(w, 7), slot.fireAtEpochMs)
        assertEquals(ReminderSlotKey(w, ReminderTiming.MORNING), slot.key)
        assertEquals("วันนี้วันพระ", slot.message)
    }

    @Test
    fun wanPhraOnHoliday_oneSlotPerTiming_combinedMessage() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val lookup = lookupWith(mapOf(w to "วันทดสอบ"))
        val eve = plan(at(w.minusDays(1), 10), lookup = lookup).slot!!
        assertEquals(ReminderSlotKey(w, ReminderTiming.EVE), eve.key)
        assertEquals("พรุ่งนี้วันพระ และวันหยุด วันทดสอบ", eve.message)
        val morning = plan(eve.fireAtEpochMs, lookup = lookup, handled = eve.key).slot!!
        assertEquals(ReminderSlotKey(w, ReminderTiming.MORNING), morning.key)
        assertEquals("วันนี้วันพระ และวันหยุด วันทดสอบ", morning.message)
        val after = plan(morning.fireAtEpochMs, lookup = lookup, handled = morning.key).slot!!
        assertTrue(after.targetDate.isAfter(w))
    }

    @Test
    fun holidaySwitchOff_skipsHolidayOnlyDay() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val h = w.minusDays(1) // วันธรรมดา (ไม่ใช่วันพระ) ทำให้เป็นวันหยุดสมมุติ
        val lookup = lookupWith(mapOf(h to "วันหยุดทดสอบ"))
        val now = at(h.minusDays(2), 10)
        val withHoliday = plan(now, lookup = lookup).slot!!
        assertEquals(h, withHoliday.targetDate)
        assertFalse(withHoliday.isWanPhra)

        val noHoliday = plan(now, settings = ReminderSettings(holidayOn = false), lookup = lookup).slot!!
        assertEquals(w, noHoliday.targetDate)
        assertEquals("พรุ่งนี้วันพระ", noHoliday.message)
    }

    @Test
    fun wanPhraSwitchOff_onlyHolidays() {
        val now = at(LocalDate.of(2026, 1, 2), 10)
        val slot = plan(now, settings = ReminderSettings(wanPhraOn = false), lookup = realLookup).slot!!
        assertNotNull(repo.holidayOn(slot.targetDate))
        assertFalse(slot.isWanPhra)
        assertTrue(slot.message, slot.message.contains("วันหยุด"))
    }

    @Test
    fun bothTypesOff_orBothTimingsOff_returnsNull() {
        val now = at(LocalDate.of(2026, 12, 1), 10)
        assertNull(plan(now, settings = ReminderSettings(wanPhraOn = false, holidayOn = false), lookup = realLookup).slot)
        assertNull(plan(now, settings = ReminderSettings(eveOn = false, morningOn = false), lookup = realLookup).slot)
    }

    @Test
    fun onlyMorningOn_neverEve() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val slot = plan(at(w.minusDays(1), 10), settings = ReminderSettings(eveOn = false)).slot!!
        assertEquals(ReminderSlotKey(w, ReminderTiming.MORNING), slot.key)
        assertEquals(at(w, 7), slot.fireAtEpochMs)
    }

    @Test
    fun customTimes_used() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val settings = ReminderSettings(eveMinuteOfDay = 17 * 60 + 15, morningMinuteOfDay = 5 * 60 + 45)
        val eve = plan(at(w.minusDays(1), 10), settings = settings).slot!!
        assertEquals(at(w.minusDays(1), 17, 15), eve.fireAtEpochMs)
        val morning = plan(eve.fireAtEpochMs, settings = settings, handled = eve.key).slot!!
        assertEquals(at(w, 5, 45), morning.fireAtEpochMs)
    }

    @Test
    fun crossYear_eveOfDec31_remindsNewYearHoliday() {
        val newYear = LocalDate.of(2027, 1, 1)
        val lookup = lookupWith(mapOf(newYear to "วันขึ้นปีใหม่"))
        val dec31 = LocalDate.of(2026, 12, 31)
        // จัดการทุกครั้งก่อน 31 ธ.ค. เย็นแล้ว (เช่น วันพระ 31 ธ.ค. ถ้ามี)
        val slot = plan(at(dec31, 18, 0) - 1, lookup = lookup, handled = ReminderSlotKey(dec31, ReminderTiming.MORNING)).slot!!
        assertEquals(ReminderSlotKey(newYear, ReminderTiming.EVE), slot.key)
        assertEquals(at(dec31, 18), slot.fireAtEpochMs)
        assertTrue(slot.message, slot.message.startsWith("พรุ่งนี้"))
        assertTrue(slot.message, slot.message.contains("วันขึ้นปีใหม่"))
    }

    @Test
    fun crossMonth_morningSlotOnFirstOfMonth() {
        val first = LocalDate.of(2026, 12, 1)
        val lookup = lookupWith(mapOf(first to "วันทดสอบต้นเดือน"))
        val slot = plan(at(LocalDate.of(2026, 11, 30), 18, 30), lookup = lookup, handled = ReminderSlotKey(first, ReminderTiming.EVE)).slot!!
        assertEquals(ReminderSlotKey(first, ReminderTiming.MORNING), slot.key)
        assertEquals(at(first, 7), slot.fireAtEpochMs)
    }

    @Test
    fun yearWithoutHolidayData_remindsWanPhraOnly() {
        // ปีแรกหลังข้อมูลวันหยุดที่เอนจินยังรู้จันทรคติ
        val year = (2028..2040).first { repo.holidaysInGregorianYear(it).isEmpty() }
        assumeTrue("เอนจินต้องมีจันทรคติปี $year", engine.dayInfo(LocalDate.of(year, 3, 1)).thaiLunar != null)
        var now = at(LocalDate.of(year, 3, 1), 10)
        var handled: ReminderSlotKey? = null
        repeat(10) {
            val slot = plan(now, lookup = realLookup, handled = handled).slot!!
            assertTrue("${slot.targetDate} ${slot.message}", slot.isWanPhra)
            assertFalse(slot.message, slot.message.contains("วันหยุด"))
            handled = slot.key
            now = slot.fireAtEpochMs
        }
    }

    @Test
    fun handled_notFiredAgain_evenOnRepeatedReschedule() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val eveKey = ReminderSlotKey(w, ReminderTiming.EVE)
        // เปิดแอป/รีบูตซ้ำหลังยิง 18:00 (ภายใน 15 นาที) → ไม่ได้ครั้งเดิมอีก
        for (minute in listOf(0, 1, 5, 14)) {
            val slot = plan(at(w.minusDays(1), 18, minute), handled = eveKey).slot!!
            assertEquals(ReminderSlotKey(w, ReminderTiming.MORNING), slot.key)
        }
    }

    @Test
    fun lateWithin15Minutes_firesImmediately() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val now = at(w.minusDays(1), 18, 15)
        val plan = plan(now)
        assertEquals(ReminderSlotKey(w, ReminderTiming.EVE), plan.slot!!.key)
        assertTrue(plan.slot!!.fireAtEpochMs <= now)
        assertNull(plan.missedUpTo)
    }

    @Test
    fun lateOver15Minutes_skipped_andReportedAsMissed() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val now = at(w.minusDays(1), 18, 16)
        val plan = plan(now)
        assertEquals(ReminderSlotKey(w, ReminderTiming.MORNING), plan.slot!!.key)
        assertEquals(ReminderSlotKey(w, ReminderTiming.EVE), plan.missedUpTo)
    }

    @Test
    fun clockMovedBack_beforeHandledSlot_doesNotRefire() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        // ยิงเช้าวันพระแล้ว นาฬิกาถอยกลับไปบ่ายวันก่อน
        val handled = ReminderSlotKey(w, ReminderTiming.MORNING)
        val slot = plan(at(w.minusDays(1), 15), handled = handled).slot!!
        assertTrue(slot.key > handled)
        assertTrue(slot.targetDate.isAfter(w))
    }

    @Test
    fun handledFarInFuture_fromWrongClock_isIgnored() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val bogus = ReminderSlotKey(w.plusDays(60), ReminderTiming.MORNING)
        val slot = plan(at(w.minusDays(1), 10), handled = bogus).slot!!
        assertEquals(ReminderSlotKey(w, ReminderTiming.EVE), slot.key)
    }

    @Test
    fun slotKey_encodeDecode_andOrder() {
        val k = ReminderSlotKey(LocalDate.of(2026, 12, 16), ReminderTiming.EVE)
        assertEquals("2026-12-16|EVE", k.encode())
        assertEquals(k, ReminderSlotKey.decode(k.encode()))
        assertNull(ReminderSlotKey.decode("garbage"))
        assertNull(ReminderSlotKey.decode("2026-13-01|EVE"))
        assertNull(ReminderSlotKey.decode(null))
        assertTrue(k < ReminderSlotKey(k.targetDate, ReminderTiming.MORNING))
        assertTrue(ReminderSlotKey(k.targetDate, ReminderTiming.MORNING) < ReminderSlotKey(k.targetDate.plusDays(1), ReminderTiming.EVE))
    }

    // ---- golden ปี 2569 ----

    @Test
    fun golden_everyWanPhraAndHoliday2026_getsEveThenMorning_inTimeOrder() {
        val expected = mutableSetOf<LocalDate>()
        var d = LocalDate.of(2026, 1, 1)
        while (d.year == 2026) {
            val (info, hol) = realLookup(d)
            if (ReminderMessageBuilder.build(ReminderTiming.EVE, info, hol, true, true) != null) expected += d
            d = d.plusDays(1)
        }
        assertTrue("expected=${expected.size}", expected.size > 60)

        val slots = mutableListOf<ReminderSlot>()
        var now = at(LocalDate.of(2025, 12, 31), 12)
        var handled: ReminderSlotKey? = null
        while (true) {
            val slot = plan(now, lookup = realLookup, handled = handled).slot ?: break
            if (slot.targetDate.year > 2026) break
            slots += slot
            handled = slot.key
            now = slot.fireAtEpochMs // จำลองยิงตรงเวลา
        }

        // เวลาเรียงขึ้นเคร่งครัด และกุญแจเรียงตามลำดับ
        slots.zipWithNext().forEach { (a, b) ->
            assertTrue("${a.key} -> ${b.key}", b.fireAtEpochMs > a.fireAtEpochMs)
            assertTrue("${a.key} -> ${b.key}", b.key > a.key)
        }
        val byDate = slots.groupBy { it.targetDate }
        assertEquals(expected, byDate.keys)
        byDate.forEach { (date, list) ->
            assertEquals("$date", listOf(ReminderTiming.EVE, ReminderTiming.MORNING), list.map { it.timing })
            assertEquals(at(date.minusDays(1), 18), list[0].fireAtEpochMs)
            assertEquals(at(date, 7), list[1].fireAtEpochMs)
            assertTrue(list[0].message.startsWith("พรุ่งนี้"))
            assertTrue(list[1].message.startsWith("วันนี้"))
        }
    }

    // ---- Story 22: สติ๊กเกอร์ ----

    @Test
    fun stickerOnlyDay_producesSlotWithStickerItemsAndVoiceClips() {
        val d = generateSequence(LocalDate.of(2026, 12, 1)) { it.plusDays(1) }
            .first { date -> isOrdinary(engine.dayInfo(date)) && repo.holidayOn(date) == null }
        val sticker = ResolvedSticker(
            type = StickerType.DOCTOR,
            recurrence = StickerRecurrence.NONE,
            isRemindEnabled = true,
            anchorDate = d,
            backingRuleIds = listOf("r1"),
        )
        val slot = NextReminderCalculator.next(
            nowEpochMs = at(d.minusDays(1), 10),
            settings = ReminderSettings(wanPhraOn = false, holidayOn = false, stickerOn = true),
            dayLookup = realLookup,
            lastHandledSlot = null,
            zone = zone,
            stickerLookup = { date -> if (date == d) listOf(sticker) else emptyList() },
        )!!
        assertEquals(ReminderSlotKey(d, ReminderTiming.EVE), slot.key)
        assertEquals("พรุ่งนี้มีนัด หาหมอ", slot.message)
        assertNull(slot.stickerBanner)
        assertEquals(1, slot.stickerItems.size)
        assertEquals("doctor", slot.stickerItems[0].stickerTypeId)
        assertEquals(listOf(VoiceClipKeys.LEAD_EVE_STICKER, "sticker_doctor"), slot.voiceClips)
    }

    @Test
    fun stickerOnWanPhra_keepsWanPhraAndAddsBannerAndStickerTail() {
        val w = plainWanPhraFrom(LocalDate.of(2026, 12, 1))
        val sticker = ResolvedSticker(
            type = StickerType.ALMS,
            recurrence = StickerRecurrence.MONTHLY,
            isRemindEnabled = true,
            anchorDate = w,
            backingRuleIds = listOf("r2"),
        )
        val slot = NextReminderCalculator.next(
            nowEpochMs = at(w.minusDays(1), 10),
            settings = ReminderSettings(wanPhraOn = true, holidayOn = true, stickerOn = true),
            dayLookup = realLookup,
            lastHandledSlot = null,
            zone = zone,
            stickerLookup = { date -> if (date == w) listOf(sticker) else emptyList() },
        )!!
        assertEquals("พรุ่งนี้วันพระ", slot.message)
        assertEquals("มีนัด: ใส่บาตร", slot.stickerBanner)
        assertEquals(
            listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA, VoiceClipKeys.AND_STICKER, "sticker_alms"),
            slot.voiceClips,
        )
    }
}
