package com.thaicalendar.desk.reminder

import com.thaicalendar.calendar.BuddhistObservance
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.DayInfo
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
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

/**
 * 15b-UNIT-003: แผนเสียงพูด (คีย์คลิป) ของทุกกรณีใน I/O Matrix ของ story 15b
 * — วลีนำ + ชื่อวันหยุด, "ชดเชย", วันสำคัญทางพุทธ + วันหยุด, ชื่อที่ไม่มีคลิป = `null` (เสียงสัญญาณแทน)
 *
 * ทดสอบบน JVM ไม่ต้องเปิด Emulator: `VoiceClipKeys` ไม่มี `R` และข้อความไทยอยู่ใน `TEXT_BY_KEY`
 */
class ReminderSpeechTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine: CalendarEngine = CalendarEngine.withAdditionalThaiYearTypes(
        HolidayRepository.loadBundledCatalog().thaiLunarYearTypes,
    ).engine

    private fun firstDay(predicate: (DayInfo) -> Boolean): DayInfo =
        generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }
            .takeWhile { it.year <= 2027 }
            .map(engine::dayInfo)
            .first(predicate)

    private val plainWanPhra by lazy {
        firstDay { it.thaiLunar?.isWanPhra == true && it.buddhistObservances.isEmpty() }
    }

    private val ordinaryDay by lazy {
        firstDay { it.thaiLunar?.isWanPhra == false && it.buddhistObservances.isEmpty() }
    }

    private fun observanceDay(o: BuddhistObservance) = firstDay { o in it.buddhistObservances }

    private fun holiday(date: LocalDate, name: String) = ResolvedHoliday(
        date = date,
        name = name,
        displayLabel = name,
        gov = true,
        bank = true,
        substitute = false,
        source = HolidaySource.BUNDLED,
    )

    private fun speech(
        timing: ReminderTiming,
        day: DayInfo,
        holidayName: String? = null,
        wanPhraOn: Boolean = true,
        holidayOn: Boolean = true,
    ) = ReminderMessageBuilder.speech(
        timing = timing,
        dayInfo = day,
        holiday = holidayName?.let { holiday(day.date, it) },
        wanPhraOn = wanPhraOn,
        holidayOn = holidayOn,
    )

    /** ข้อความที่พูดจริง = ข้อความไทยของทุกคีย์ต่อกัน */
    private fun spokenText(speech: Speech): String =
        speech.keys.joinToString("") { VoiceClipKeys.TEXT_BY_KEY.getValue(it) }

    // ---- ตาราง I/O ----

    @Test
    fun wanPhra_eveAndMorning() {
        assertEquals(Speech(VoiceClipKeys.LEAD_EVE_WAN_PHRA), speech(ReminderTiming.EVE, plainWanPhra))
        assertEquals(Speech(VoiceClipKeys.LEAD_MORNING_WAN_PHRA), speech(ReminderTiming.MORNING, plainWanPhra))
        assertTrue(speech(ReminderTiming.EVE, plainWanPhra)!!.segments.isEmpty())
    }

    @Test
    fun holidayWithClip_leadPlusName() {
        val eve = speech(ReminderTiming.EVE, ordinaryDay, "วันจักรี")!!
        assertEquals(VoiceClipKeys.LEAD_EVE_HOLIDAY, eve.leadKey)
        assertEquals(listOf(VoiceClipKeys.HOLIDAY_CHAKRI), eve.segments)
        assertEquals("พรุ่งนี้วันหยุดวันจักรี", spokenText(eve))

        val morning = speech(ReminderTiming.MORNING, ordinaryDay, "วันจักรี")!!
        assertEquals(VoiceClipKeys.LEAD_MORNING_HOLIDAY, morning.leadKey)
        assertEquals("วันนี้วันหยุดวันจักรี", spokenText(morning))
    }

    @Test
    fun substituteHoliday_saysSubstituteThenBaseName() {
        val s = speech(ReminderTiming.EVE, ordinaryDay, "ชดเชยวันพ่อแห่งชาติ")!!
        assertEquals(VoiceClipKeys.LEAD_EVE_HOLIDAY, s.leadKey)
        assertEquals(listOf(VoiceClipKeys.SUBSTITUTE, VoiceClipKeys.HOLIDAY_FATHERS_DAY), s.segments)
        assertEquals("พรุ่งนี้วันหยุดชดเชยวันพ่อแห่งชาติ", spokenText(s))
    }

    @Test
    fun observance_onlyUsesFullPhraseClip() {
        val makha = observanceDay(BuddhistObservance.MAKHA_BUCHA)
        assertEquals(Speech(VoiceClipKeys.OBS_EVE_MAKHA_BUCHA), speech(ReminderTiming.EVE, makha))
        assertEquals(Speech(VoiceClipKeys.OBS_MORNING_MAKHA_BUCHA), speech(ReminderTiming.MORNING, makha))
    }

    @Test
    fun observanceWithSameNameHoliday_notRepeated() {
        val s = speech(ReminderTiming.EVE, observanceDay(BuddhistObservance.MAKHA_BUCHA), "วันมาฆบูชา")!!
        assertEquals(Speech(VoiceClipKeys.OBS_EVE_MAKHA_BUCHA), s)
    }

    @Test
    fun observancePlusOtherHoliday_addsConjunctionThenName() {
        val s = speech(
            ReminderTiming.MORNING,
            observanceDay(BuddhistObservance.ASALHA_BUCHA),
            "วันหยุดเพิ่มเป็นกรณีพิเศษ",
        )!!
        assertEquals(VoiceClipKeys.OBS_MORNING_ASALHA_BUCHA, s.leadKey)
        assertEquals(
            listOf(VoiceClipKeys.AND_HOLIDAY, VoiceClipKeys.HOLIDAY_SPECIAL),
            s.segments,
        )
        assertEquals("วันนี้วันอาสาฬหบูชาและวันหยุดวันหยุดเพิ่มเป็นกรณีพิเศษ", spokenText(s))
    }

    @Test
    fun observancePlusSubstituteHoliday_nameAndSubstituteInOrder() {
        val s = speech(
            ReminderTiming.EVE,
            observanceDay(BuddhistObservance.MAKHA_BUCHA),
            "ชดเชยวันมาฆบูชา",
        )!!
        assertEquals(VoiceClipKeys.OBS_EVE_MAKHA_BUCHA, s.leadKey)
        assertEquals(
            listOf(VoiceClipKeys.AND_HOLIDAY, VoiceClipKeys.SUBSTITUTE, VoiceClipKeys.HOLIDAY_MAKHA),
            s.segments,
        )
    }

    @Test
    fun wanPhraAndHoliday_usesCombinedLead() {
        val s = speech(ReminderTiming.EVE, plainWanPhra, "วันแม่แห่งชาติ")!!
        assertEquals(VoiceClipKeys.LEAD_EVE_BOTH, s.leadKey)
        assertEquals(listOf(VoiceClipKeys.HOLIDAY_MOTHERS_DAY), s.segments)
        assertEquals("พรุ่งนี้วันพระ และวันหยุดวันแม่แห่งชาติ", spokenText(s))
    }

    @Test
    fun unknownHolidayName_returnsNull_soChimeIsUsed() {
        assertNull(speech(ReminderTiming.EVE, ordinaryDay, "วันครบรอบแต่งงานคุณยาย"))
        assertNull(speech(ReminderTiming.EVE, plainWanPhra, "วันครบรอบแต่งงานคุณยาย"))
        assertNull(speech(ReminderTiming.EVE, observanceDay(BuddhistObservance.MAKHA_BUCHA), "วันลอยกระทง"))
    }

    @Test
    fun nothingToRemind_returnsNull() {
        assertNull(speech(ReminderTiming.EVE, ordinaryDay))
        assertNull(speech(ReminderTiming.MORNING, ordinaryDay))
        assertNull(
            speech(
                ReminderTiming.EVE,
                observanceDay(BuddhistObservance.MAKHA_BUCHA),
                "วันมาฆบูชา",
                wanPhraOn = false,
                holidayOn = false,
            ),
        )
    }

    @Test
    fun switchesOff_removeThoseParts() {
        // ปิดเตือนวันพระ → พูดวันหยุดอย่างเดียว
        val holidayOnly = speech(
            ReminderTiming.EVE,
            observanceDay(BuddhistObservance.VISAKHA_BUCHA),
            "วันวิสาขบูชา",
            wanPhraOn = false,
        )!!
        assertEquals(VoiceClipKeys.LEAD_EVE_HOLIDAY, holidayOnly.leadKey)
        assertEquals(listOf(VoiceClipKeys.HOLIDAY_VISAKHA), holidayOnly.segments)

        // ปิดเตือนวันหยุด → พูดวันพระอย่างเดียว
        assertEquals(
            Speech(VoiceClipKeys.LEAD_EVE_WAN_PHRA),
            speech(ReminderTiming.EVE, plainWanPhra, "วันแม่แห่งชาติ", holidayOn = false),
        )
    }

    @Test
    fun blankHolidayName_saysHolidayOnly() {
        assertEquals(Speech(VoiceClipKeys.LEAD_EVE_HOLIDAY), speech(ReminderTiming.EVE, ordinaryDay, "   "))
    }

    @Test
    fun unknownYearType_ignoresObservance() {
        val real = observanceDay(BuddhistObservance.MAKHA_BUCHA)
        val unknown = real.copy(thaiLunar = real.thaiLunar!!.copy(yearType = null))
        assertEquals(Speech(VoiceClipKeys.LEAD_EVE_WAN_PHRA), speech(ReminderTiming.EVE, unknown))
    }

    // ---- ข้อมูลคลิป ----

    @Test
    fun catalog_has159ClipsAnd1632Characters() {
        assertEquals(159, VoiceClipKeys.ALL.size)
        assertEquals(159, VoiceClipKeys.ALL.toSet().size)
        assertEquals(8, VoiceClipKeys.LEADS.size)
        assertEquals(20, VoiceClipKeys.HOLIDAY_BY_NAME.size)
        assertEquals(117, VoiceClipKeys.STICKER_BY_ID.size)
        assertEquals(5, VoiceClipKeys.OBSERVANCE_EVE_BY_NAME.size)
        assertEquals(5, VoiceClipKeys.OBSERVANCE_MORNING_BY_NAME.size)
        assertEquals(159, VoiceClipKeys.TEXT_BY_KEY.size)
        assertEquals(
            1632,
            VoiceClipKeys.ALL.sumOf { VoiceClipKeys.TEXT_BY_KEY.getValue(it).length },
        )
        assertEquals(1632, VoiceClipKeys.TOTAL_CHARS)
        assertTrue("ทุกคีย์ต้องมีข้อความ", VoiceClipKeys.ALL.all { VoiceClipKeys.TEXT_BY_KEY.containsKey(it) })
        assertEquals(VoiceClipKeys.ALL.toSet(), VoiceClipKeys.TEXT_BY_KEY.keys)
    }

    @Test
    fun leadsAndConjunctions_areNotHolidayKeys() {
        assertTrue(VoiceClipKeys.LEAD_EVE_BOTH !in VoiceClipKeys.HOLIDAY_BY_NAME.values)
        assertTrue(VoiceClipKeys.AND_HOLIDAY !in VoiceClipKeys.LEADS)
        assertTrue(VoiceClipKeys.SUBSTITUTE !in VoiceClipKeys.LEADS)
        assertEquals("และวันหยุด", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.AND_HOLIDAY])
        assertEquals("ชดเชย", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.SUBSTITUTE])
    }

    // ---- golden ปี 2569–2570 จากข้อมูลจริง ----

    @Test
    fun golden_speechMatchesCardText_forEveryImportantDay() {
        val repo = HolidayRepository(
            storageDir = tempFolder.newFolder("holidays").toPath(),
            fetcher = { _, _ -> com.thaicalendar.holidays.RemoteFetchResponse.Offline("test offline") },
        )
        var important = 0
        var holidays = 0
        var date = LocalDate.of(2026, 1, 1)
        while (date.year <= 2027) {
            val day = engine.dayInfo(date)
            val hol = repo.holidayOn(date)
            val isImportant = day.thaiLunar?.isWanPhra == true || day.buddhistObservances.isNotEmpty() || hol != null
            for (timing in ReminderTiming.entries) {
                val message = ReminderMessageBuilder.build(timing, day, hol, wanPhraOn = true, holidayOn = true)
                val speechPlan = ReminderMessageBuilder.speech(timing, day, hol, wanPhraOn = true, holidayOn = true)
                if (!isImportant) {
                    assertNull("$date $timing", message)
                    assertNull("$date $timing", speechPlan)
                    continue
                }
                assertNotNull("$date $timing", message)
                // วันสำคัญทุกวันต้องมีคลิป: ชื่อวันหยุดในชุดข้อมูลกลางต้องมีคลิปครบ
                assertNotNull("ไม่มีคลิปสำหรับ $date $timing: ${message}", speechPlan)
                // ข้อความที่พูดต้องตรงกับการ์ด (ต่างกันได้แค่ช่องว่างระหว่างท่อน)
                assertEquals(
                    "$date $timing",
                    message!!.filterNot { it.isWhitespace() },
                    spokenText(speechPlan!!).filterNot { it.isWhitespace() },
                )
                speechPlan.keys.forEach { assertTrue("คีย์ไม่รู้จัก: $it", it in VoiceClipKeys.ALL) }
            }
            if (isImportant) important++
            if (hol != null) {
                holidays++
                assertTrue("ไม่มีคลิปชื่อวันหยุด: ${hol.name}", hol.name.trim().removePrefix("ชดเชย") in VoiceClipKeys.HOLIDAY_BY_NAME)
            }
            date = date.plusDays(1)
        }
        assertTrue("important=$important", important > 100)
        assertTrue("holidays=$holidays", holidays >= 20)
    }

    // ---- Story 22: เสียงพูดสติ๊กเกอร์ ----

    private fun builtInSticker(type: StickerType) = ResolvedSticker(
        type = type,
        recurrence = StickerRecurrence.NONE,
        isRemindEnabled = true,
        anchorDate = ordinaryDay.date,
        backingRuleIds = listOf("r-${type.id}"),
    )

    private fun customSticker(id: String, label: String) = ResolvedSticker(
        stickerTypeId = "custom:$id",
        type = null,
        labelThai = label,
        shortLabelThai = label,
        iconKey = "star",
        colorKey = "blue",
        recurrence = StickerRecurrence.NONE,
        isRemindEnabled = true,
        anchorDate = ordinaryDay.date,
        backingRuleIds = listOf("r-$id"),
    )

    @Test
    fun stickerSpeech_builtInAndCustom() {
        val twoBuiltIn = ReminderMessageBuilder.speech(
            timing = ReminderTiming.EVE,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(builtInSticker(StickerType.DOCTOR), builtInSticker(StickerType.MEDICINE)),
            stickerOn = true,
        )!!
        assertEquals(
            listOf(VoiceClipKeys.LEAD_EVE_STICKER, "sticker_doctor", VoiceClipKeys.AND_CONJUNCTION, "sticker_medicine"),
            twoBuiltIn.keys,
        )

        val customOnly = ReminderMessageBuilder.speech(
            timing = ReminderTiming.MORNING,
            dayInfo = ordinaryDay,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(customSticker("00000000-0000-4000-8000-000000000001", "พาแม่ไปตลาด")),
            stickerOn = true,
        )!!
        assertEquals(listOf(VoiceClipKeys.LEAD_MORNING_STICKER), customOnly.keys)

        val wanPhraPlusCustom = ReminderMessageBuilder.speech(
            timing = ReminderTiming.EVE,
            dayInfo = plainWanPhra,
            holiday = null,
            wanPhraOn = true,
            holidayOn = true,
            stickers = listOf(customSticker("00000000-0000-4000-8000-000000000001", "พาแม่ไปตลาด")),
            stickerOn = true,
        )!!
        assertEquals(listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA, VoiceClipKeys.AND_STICKER), wanPhraPlusCustom.keys)
    }
}
