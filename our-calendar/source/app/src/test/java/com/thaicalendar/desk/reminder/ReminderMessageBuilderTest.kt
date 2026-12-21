package com.thaicalendar.desk.reminder

import com.thaicalendar.calendar.BuddhistObservance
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

/** 12-UNIT-001: ข้อความเตือนตามตาราง I/O ของ Story 12 + golden ปี 2569–2570 จากเอนจินและข้อมูลวันหยุดจริง */
class ReminderMessageBuilderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine: CalendarEngine = CalendarEngine.withAdditionalThaiYearTypes(
        HolidayRepository.loadBundledCatalog().thaiLunarYearTypes,
    ).engine

    // ---- ฟิกซ์เจอร์จากเอนจินจริง ----

    private fun firstDay(predicate: (DayInfo) -> Boolean): DayInfo =
        generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }
            .takeWhile { it.year <= 2027 }
            .map(engine::dayInfo)
            .first(predicate)

    /** วันพระธรรมดา (ไม่มีวันสำคัญทางพุทธ) */
    private val plainWanPhra by lazy {
        firstDay { it.thaiLunar?.isWanPhra == true && it.buddhistObservances.isEmpty() }
    }

    private fun observanceDay(o: BuddhistObservance) = firstDay { o in it.buddhistObservances }

    private val ordinaryDay by lazy {
        firstDay { it.thaiLunar?.isWanPhra == false && it.buddhistObservances.isEmpty() }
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

    private fun build(
        timing: ReminderTiming,
        day: DayInfo,
        holidayName: String? = null,
        wanPhraOn: Boolean = true,
        holidayOn: Boolean = true,
    ) = ReminderMessageBuilder.build(
        timing = timing,
        dayInfo = day,
        holiday = holidayName?.let { holiday(day.date, it) },
        wanPhraOn = wanPhraOn,
        holidayOn = holidayOn,
    )

    // ---- ตาราง I/O ----

    @Test
    fun wanPhra_eve() {
        assertEquals("พรุ่งนี้วันพระ", build(ReminderTiming.EVE, plainWanPhra))
    }

    @Test
    fun wanPhra_morning() {
        assertEquals("วันนี้วันพระ", build(ReminderTiming.MORNING, plainWanPhra))
    }

    @Test
    fun holiday_morning() {
        assertEquals("วันนี้วันหยุด วันจักรี", build(ReminderTiming.MORNING, ordinaryDay, "วันจักรี"))
    }

    @Test
    fun wanPhraAndHoliday_eve() {
        assertEquals(
            "พรุ่งนี้วันพระ และวันหยุด วันแม่แห่งชาติ",
            build(ReminderTiming.EVE, plainWanPhra, "วันแม่แห่งชาติ"),
        )
    }

    @Test
    fun buddhistObservance_withoutHoliday_eve() {
        assertEquals("พรุ่งนี้วันมาฆบูชา", build(ReminderTiming.EVE, observanceDay(BuddhistObservance.MAKHA_BUCHA)))
    }

    @Test
    fun buddhistObservance_holidaySameName_notRepeated() {
        assertEquals(
            "พรุ่งนี้วันมาฆบูชา",
            build(ReminderTiming.EVE, observanceDay(BuddhistObservance.MAKHA_BUCHA), "วันมาฆบูชา"),
        )
    }

    @Test
    fun khaoPhansa_notWanPhra_usesObservanceRow() {
        val day = observanceDay(BuddhistObservance.KHAO_PHANSA)
        assertEquals(false, day.thaiLunar?.isWanPhra)
        assertEquals("พรุ่งนี้วันเข้าพรรษา", build(ReminderTiming.EVE, day))
        assertEquals("วันนี้วันเข้าพรรษา", build(ReminderTiming.MORNING, day, "วันเข้าพรรษา"))
    }

    @Test
    fun buddhistObservance_plusOtherHoliday_morning() {
        assertEquals(
            "วันนี้วันอาสาฬหบูชา และวันหยุด วันหยุดเพิ่มเป็นกรณีพิเศษ",
            build(
                ReminderTiming.MORNING,
                observanceDay(BuddhistObservance.ASALHA_BUCHA),
                "วันหยุดเพิ่มเป็นกรณีพิเศษ",
            ),
        )
    }

    @Test
    fun substituteOrUserNamedHoliday_usesNameAsIs() {
        assertEquals(
            "พรุ่งนี้วันหยุด ชดเชยวันพ่อแห่งชาติ",
            build(ReminderTiming.EVE, ordinaryDay, "ชดเชยวันพ่อแห่งชาติ"),
        )
        assertEquals(
            "พรุ่งนี้วันหยุด วันครบรอบแต่งงานคุณยาย",
            build(ReminderTiming.EVE, ordinaryDay, "วันครบรอบแต่งงานคุณยาย"),
        )
    }

    @Test
    fun wanPhraSwitchOff_buddhistHoliday_becomesHolidayOnly() {
        assertEquals(
            "พรุ่งนี้วันหยุด วันวิสาขบูชา",
            build(
                ReminderTiming.EVE,
                observanceDay(BuddhistObservance.VISAKHA_BUCHA),
                "วันวิสาขบูชา",
                wanPhraOn = false,
            ),
        )
    }

    @Test
    fun holidaySwitchOff_wanPhraOnHoliday_becomesWanPhraOnly() {
        assertEquals(
            "พรุ่งนี้วันพระ",
            build(ReminderTiming.EVE, plainWanPhra, "วันแม่แห่งชาติ", holidayOn = false),
        )
    }

    @Test
    fun nothing_returnsNull() {
        assertNull(build(ReminderTiming.EVE, ordinaryDay))
        assertNull(build(ReminderTiming.MORNING, ordinaryDay))
    }

    @Test
    fun bothSwitchesOff_returnsNull() {
        assertNull(
            build(
                ReminderTiming.EVE,
                observanceDay(BuddhistObservance.MAKHA_BUCHA),
                "วันมาฆบูชา",
                wanPhraOn = false,
                holidayOn = false,
            ),
        )
    }

    @Test
    fun unknownYearType_ignoresObservance_noGuessing() {
        val real = observanceDay(BuddhistObservance.MAKHA_BUCHA)
        // จำลองวันที่ไม่รู้ชนิดปี แต่มี observance ค้างมา: builder ต้องไม่ใช้ชื่อวันพุทธ
        val unknown = real.copy(thaiLunar = real.thaiLunar!!.copy(yearType = null))
        assertEquals("พรุ่งนี้วันพระ", build(ReminderTiming.EVE, unknown))
        assertEquals("วันนี้วันหยุด วันมาฆบูชา", build(ReminderTiming.MORNING, unknown, "วันมาฆบูชา", wanPhraOn = false))
    }

    @Test
    fun noThaiLunar_holidayStillWorks() {
        val noLunar = ordinaryDay.copy(thaiLunar = null, buddhistObservances = emptyList())
        assertNull(build(ReminderTiming.EVE, noLunar))
        assertEquals("พรุ่งนี้วันหยุด วันสิ้นปี", build(ReminderTiming.EVE, noLunar, "วันสิ้นปี"))
    }

    @Test
    fun blankHolidayName_saysHolidayOnly() {
        assertEquals("พรุ่งนี้วันหยุด", build(ReminderTiming.EVE, ordinaryDay, "   "))
    }

    // ---- golden ปี 2569–2570 จากข้อมูลจริง ----

    @Test
    fun golden_everyImportantDay2026to2027_hasMessage_andOrdinaryDaysAreNull() {
        val repo = HolidayRepository(
            storageDir = tempFolder.newFolder("holidays").toPath(),
            fetcher = { _, _ -> RemoteFetchResponse.Offline("test offline") },
        )
        var important = 0
        var holidays = 0
        var date = LocalDate.of(2026, 1, 1)
        while (date.year <= 2027) {
            val day = engine.dayInfo(date)
            val hol = repo.holidayOn(date)
            val isImportant = day.thaiLunar?.isWanPhra == true || day.buddhistObservances.isNotEmpty() || hol != null
            for (timing in ReminderTiming.entries) {
                val msg = ReminderMessageBuilder.build(timing, day, hol, wanPhraOn = true, holidayOn = true)
                if (isImportant) {
                    assertNotNull("$date $timing", msg)
                    val prefix = if (timing == ReminderTiming.EVE) "พรุ่งนี้" else "วันนี้"
                    assertTrue("$date $timing: $msg", msg!!.startsWith(prefix))
                    assertTrue("$date $timing: $msg", msg.length > prefix.length)
                } else {
                    assertNull("$date $timing", msg)
                }
            }
            if (isImportant) important++
            if (hol != null) {
                holidays++
                // ชื่อวันหยุดต้องปรากฏในข้อความ ยกเว้นซ้ำกับชื่อวันพุทธ
                val msg = ReminderMessageBuilder.build(ReminderTiming.EVE, day, hol, true, true)!!
                assertTrue("$date: $msg", msg.contains(hol.name))
            }
            date = date.plusDays(1)
        }
        // วันพระราว 50 วัน/ปี + วันหยุดหลายสิบวัน
        assertTrue("important=$important", important > 100)
        assertTrue("holidays=$holidays", holidays >= 20)
    }

    @Test
    fun golden_yearTypeKnownFor2026and2027() {
        // กันกรณีเงียบ: ถ้าไม่รู้ชนิดปี golden จะไม่เคยเจอวันพุทธเลย
        val obs = BuddhistObservance.entries.associateWith { o ->
            generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }
                .takeWhile { it.year <= 2027 }
                .count { o in engine.dayInfo(it).buddhistObservances }
        }
        obs.forEach { (o, n) -> assertTrue("$o=$n", n >= 1) }
    }

    // ---- Story 22: นัดสติ๊กเกอร์ ----

    private fun builtInSticker(type: StickerType, remind: Boolean = true) = ResolvedSticker(
        type = type,
        recurrence = StickerRecurrence.NONE,
        isRemindEnabled = remind,
        anchorDate = ordinaryDay.date,
        backingRuleIds = listOf("r-${type.id}"),
    )

    private fun customSticker(id: String, label: String, remind: Boolean = true) = ResolvedSticker(
        stickerTypeId = "custom:$id",
        type = null,
        labelThai = label,
        shortLabelThai = label,
        iconKey = "star",
        colorKey = "blue",
        recurrence = StickerRecurrence.NONE,
        isRemindEnabled = remind,
        anchorDate = ordinaryDay.date,
        backingRuleIds = listOf("r-$id"),
    )

    @Test
    fun stickers_singleAndMultiple_formatsHeadlineWithoutBanner() {
        val one = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.EVE,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.DOCTOR)),
            stickerOn = true,
        )!!
        assertEquals("พรุ่งนี้มีนัด หาหมอ", one.headline)
        assertNull(one.stickerBanner)

        val two = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.MORNING,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.MEDICINE), builtInSticker(StickerType.DOCTOR)),
            stickerOn = true,
        )!!
        // เรียงตาม StickerType.ordinal (DOCTOR มาก่อน MEDICINE)
        assertEquals("วันนี้มีนัด หาหมอ และกินยา", two.headline)
        assertNull(two.stickerBanner)

        val threeWithCustom = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.EVE,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(
                customSticker("00000000-0000-4000-8000-000000000001", "พาแม่ไปตลาด"),
                builtInSticker(StickerType.ELECTRIC_BILL),
                builtInSticker(StickerType.DOCTOR),
            ),
            stickerOn = true,
        )!!
        assertEquals("พรุ่งนี้มีนัด หาหมอ · จ่ายค่าไฟ และพาแม่ไปตลาด", threeWithCustom.headline)
        assertNull(threeWithCustom.stickerBanner)
    }

    @Test
    fun stickers_withWanPhraOrHoliday_keepsHeadlineAndBuildsBanner() {
        val result = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.EVE,
            dayInfo = plainWanPhra,
            holiday = holiday(plainWanPhra.date, "วันจักรี"),
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.ALMS), builtInSticker(StickerType.DOCTOR)),
            stickerOn = true,
        )!!
        assertEquals("พรุ่งนี้วันพระ และวันหยุด วันจักรี", result.headline)
        assertEquals("มีนัด: หาหมอ · ใส่บาตร", result.stickerBanner)
    }

    @Test
    fun stickers_remindDisabledOrMasterSwitchOff_ignored() {
        val offPerSticker = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.EVE,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.DOCTOR, remind = false)),
            stickerOn = true,
        )
        assertNull(offPerSticker)

        val offMaster = ReminderMessageBuilder.buildWithStickers(
            timing = ReminderTiming.EVE,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.DOCTOR, remind = true)),
            stickerOn = false,
        )
        assertNull(offMaster)
    }
}
