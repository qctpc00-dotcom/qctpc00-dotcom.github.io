package com.thaicalendar.desk.reminder

/**
 * สร้างโดย `tools/reminder/make_voice_clips.py` จาก `tools/reminder/clips.json` — **ห้ามแก้ด้วยมือ**
 * เสียง gemini-3.8-flash-tts / Aoede (th-TH) ผ่าน Gemini TTS,
 * LINEAR16 mono 24000 Hz · ไฟล์จริงอยู่ใน `res/raw/voice_*.wav`
 *
 * Kotlin ล้วน ไม่มี `R` → JVM test ใช้ได้ (ส่วนที่ต้องใช้ `R` อยู่ที่ [VoiceClipCatalog])
 */
object VoiceClipKeys {

    /** "พรุ่งนี้วันพระ" */
    const val LEAD_EVE_WAN_PHRA = "lead_eve_wan_phra"

    /** "วันนี้วันพระ" */
    const val LEAD_MORNING_WAN_PHRA = "lead_morning_wan_phra"

    /** "พรุ่งนี้วันหยุด" */
    const val LEAD_EVE_HOLIDAY = "lead_eve_holiday"

    /** "วันนี้วันหยุด" */
    const val LEAD_MORNING_HOLIDAY = "lead_morning_holiday"

    /** "พรุ่งนี้วันพระ และวันหยุด" */
    const val LEAD_EVE_BOTH = "lead_eve_both"

    /** "วันนี้วันพระ และวันหยุด" */
    const val LEAD_MORNING_BOTH = "lead_morning_both"

    /** "พรุ่งนี้มีนัด" */
    const val LEAD_EVE_STICKER = "lead_eve_sticker"

    /** "วันนี้มีนัด" */
    const val LEAD_MORNING_STICKER = "lead_morning_sticker"

    /** "พรุ่งนี้วันมาฆบูชา" */
    const val OBS_EVE_MAKHA_BUCHA = "obs_eve_makha_bucha"

    /** "วันนี้วันมาฆบูชา" */
    const val OBS_MORNING_MAKHA_BUCHA = "obs_morning_makha_bucha"

    /** "พรุ่งนี้วันวิสาขบูชา" */
    const val OBS_EVE_VISAKHA_BUCHA = "obs_eve_visakha_bucha"

    /** "วันนี้วันวิสาขบูชา" */
    const val OBS_MORNING_VISAKHA_BUCHA = "obs_morning_visakha_bucha"

    /** "พรุ่งนี้วันอาสาฬหบูชา" */
    const val OBS_EVE_ASALHA_BUCHA = "obs_eve_asalha_bucha"

    /** "วันนี้วันอาสาฬหบูชา" */
    const val OBS_MORNING_ASALHA_BUCHA = "obs_morning_asalha_bucha"

    /** "พรุ่งนี้วันเข้าพรรษา" */
    const val OBS_EVE_KHAO_PHANSA = "obs_eve_khao_phansa"

    /** "วันนี้วันเข้าพรรษา" */
    const val OBS_MORNING_KHAO_PHANSA = "obs_morning_khao_phansa"

    /** "พรุ่งนี้วันออกพรรษา" */
    const val OBS_EVE_OK_PHANSA = "obs_eve_ok_phansa"

    /** "วันนี้วันออกพรรษา" */
    const val OBS_MORNING_OK_PHANSA = "obs_morning_ok_phansa"

    /** "และวันหยุด" */
    const val AND_HOLIDAY = "and_holiday"

    /** "ชดเชย" */
    const val SUBSTITUTE = "substitute"

    /** "และมีนัด" */
    const val AND_STICKER = "and_sticker"

    /** "และ" */
    const val AND_CONJUNCTION = "and_conjunction"

    /** "วันขึ้นปีใหม่" */
    const val HOLIDAY_NEW_YEAR = "holiday_new_year"

    /** "วันสิ้นปี" */
    const val HOLIDAY_NEW_YEAR_EVE = "holiday_new_year_eve"

    /** "วันจักรี" */
    const val HOLIDAY_CHAKRI = "holiday_chakri"

    /** "วันสงกรานต์" */
    const val HOLIDAY_SONGKRAN = "holiday_songkran"

    /** "วันแรงงานแห่งชาติ" */
    const val HOLIDAY_LABOUR = "holiday_labour"

    /** "วันฉัตรมงคล" */
    const val HOLIDAY_CORONATION = "holiday_coronation"

    /** "วันพืชมงคล" */
    const val HOLIDAY_ROYAL_PLOUGHING = "holiday_royal_ploughing"

    /** "วันวิสาขบูชา" */
    const val HOLIDAY_VISAKHA = "holiday_visakha"

    /** "วันมาฆบูชา" */
    const val HOLIDAY_MAKHA = "holiday_makha"

    /** "วันอาสาฬหบูชา" */
    const val HOLIDAY_ASALHA = "holiday_asalha"

    /** "วันเข้าพรรษา" */
    const val HOLIDAY_KHAO_PHANSA = "holiday_khao_phansa"

    /** "วันเฉลิมพระชนมพรรษาพระบาทสมเด็จพระเจ้าอยู่หัว" */
    const val HOLIDAY_KING_BIRTHDAY = "holiday_king_birthday"

    /** "วันเฉลิมพระชนมพรรษาพระราชินี" */
    const val HOLIDAY_QUEEN_BIRTHDAY = "holiday_queen_birthday"

    /** "วันแม่แห่งชาติ" */
    const val HOLIDAY_MOTHERS_DAY = "holiday_mothers_day"

    /** "วันนวมินทรมหาราช" */
    const val HOLIDAY_NAWAMIN = "holiday_nawamin"

    /** "วันปิยมหาราช" */
    const val HOLIDAY_PIYAMAHARAJ = "holiday_piyamaharaj"

    /** "วันพ่อแห่งชาติ" */
    const val HOLIDAY_FATHERS_DAY = "holiday_fathers_day"

    /** "วันรัฐธรรมนูญ" */
    const val HOLIDAY_CONSTITUTION = "holiday_constitution"

    /** "วันหยุดเพิ่มเป็นกรณีพิเศษ" */
    const val HOLIDAY_SPECIAL = "holiday_special"

    /** "วันหยุดพิเศษ พระราชพิธีถวายพระเพลิงพระบรมศพ" */
    const val HOLIDAY_ROYAL_FUNERAL = "holiday_royal_funeral"

    /** "หาหมอ" */
    const val STICKER_DOCTOR = "sticker_doctor"

    /** "กินยา" */
    const val STICKER_MEDICINE = "sticker_medicine"

    /** "ใส่บาตร" */
    const val STICKER_ALMS = "sticker_alms"

    /** "จ่ายค่าไฟ" */
    const val STICKER_ELECTRIC_BILL = "sticker_electric_bill"

    /** "จ่ายค่าน้ำ" */
    const val STICKER_WATER_BILL = "sticker_water_bill"

    /** "จ่ายบิล" */
    const val STICKER_GENERAL_BILL = "sticker_general_bill"

    /** "เจาะเลือด" */
    const val STICKER_BLOOD_TEST = "sticker_blood_test"

    /** "ฉีดวัคซีน" */
    const val STICKER_VACCINE = "sticker_vaccine"

    /** "ทำฟัน" */
    const val STICKER_DENTIST = "sticker_dentist"

    /** "กายภาพ" */
    const val STICKER_PHYSIO = "sticker_physio"

    /** "รับยา" */
    const val STICKER_PICKUP_MEDICINE = "sticker_pickup_medicine"

    /** "ตรวจสุขภาพ" */
    const val STICKER_HEALTH_CHECK = "sticker_health_check"

    /** "ออกกำลังกาย" */
    const val STICKER_EXERCISE = "sticker_exercise"

    /** "ค่าเน็ต" */
    const val STICKER_INTERNET_BILL = "sticker_internet_bill"

    /** "ค่าแก๊ส" */
    const val STICKER_GAS_BILL = "sticker_gas_bill"

    /** "ค่าเช่า" */
    const val STICKER_RENT_FEE = "sticker_rent_fee"

    /** "ค่าบัตร" */
    const val STICKER_CREDIT_BILL = "sticker_credit_bill"

    /** "ต่อประกัน" */
    const val STICKER_INSURANCE_TAX = "sticker_insurance_tax"

    /** "เงินออก" */
    const val STICKER_INCOME = "sticker_income"

    /** "โอนเงิน" */
    const val STICKER_TRANSFER_SAVE = "sticker_transfer_save"

    /** "ทิ้งขยะ" */
    const val STICKER_TRASH = "sticker_trash"

    /** "ล้างแอร์" */
    const val STICKER_HOME_REPAIR = "sticker_home_repair"

    /** "รดน้ำต้นไม้" */
    const val STICKER_WATER_PLANTS = "sticker_water_plants"

    /** "ซักผ้า" */
    const val STICKER_LAUNDRY = "sticker_laundry"

    /** "เติมน้ำมัน" */
    const val STICKER_REFUEL = "sticker_refuel"

    /** "เช็ครถ" */
    const val STICKER_CAR_SERVICE = "sticker_car_service"

    /** "วันเกิด" */
    const val STICKER_BIRTHDAY = "sticker_birthday"

    /** "ทำบุญ" */
    const val STICKER_MERIT = "sticker_merit"

    /** "ไหว้พระ" */
    const val STICKER_PRAY = "sticker_pray"

    /** "ลูกหลานมา" */
    const val STICKER_FAMILY_VISIT = "sticker_family_visit"

    /** "ครบรอบ" */
    const val STICKER_ANNIVERSARY = "sticker_anniversary"

    /** "เดินทาง" */
    const val STICKER_TRAVEL = "sticker_travel"

    /** "นัดหมาย" */
    const val STICKER_MEETING = "sticker_meeting"

    /** "รับพัสดุ" */
    const val STICKER_PARCEL = "sticker_parcel"

    /** "สัตว์เลี้ยง" */
    const val STICKER_PET = "sticker_pet"

    /** "สำคัญ" */
    const val STICKER_IMPORTANT = "sticker_important"

    /** "จ่ายตลาด" */
    const val STICKER_GROCERY_MARKET = "sticker_grocery_market"

    /** "ตลาดนัด" */
    const val STICKER_FLEA_MARKET = "sticker_flea_market"

    /** "ซื้อของใช้" */
    const val STICKER_BUY_SUPPLIES = "sticker_buy_supplies"

    /** "ทำกับข้าว" */
    const val STICKER_COOK_MEAL = "sticker_cook_meal"

    /** "กินข้าวนอกบ้าน" */
    const val STICKER_EAT_OUT = "sticker_eat_out"

    /** "สั่งน้ำดื่ม" */
    const val STICKER_ORDER_WATER = "sticker_order_water"

    /** "ตรวจตา" */
    const val STICKER_EYE_EXAM = "sticker_eye_exam"

    /** "ตรวจน้ำตาล" */
    const val STICKER_BLOOD_SUGAR = "sticker_blood_sugar"

    /** "วัดความดัน" */
    const val STICKER_BLOOD_PRESSURE = "sticker_blood_pressure"

    /** "งดอาหาร" */
    const val STICKER_FASTING = "sticker_fasting"

    /** "นวดแผนไทย" */
    const val STICKER_THAI_MASSAGE = "sticker_thai_massage"

    /** "ทำแผล" */
    const val STICKER_WOUND_CARE = "sticker_wound_care"

    /** "ซื้อยา" */
    const val STICKER_BUY_MEDICINE = "sticker_buy_medicine"

    /** "ตัดผม" */
    const val STICKER_HAIRCUT = "sticker_haircut"

    /** "ค่ามือถือ" */
    const val STICKER_PHONE_BILL = "sticker_phone_bill"

    /** "ค่าส่วนกลาง" */
    const val STICKER_COMMON_FEE = "sticker_common_fee"

    /** "ค่าผ่อน" */
    const val STICKER_INSTALLMENT = "sticker_installment"

    /** "จ่ายภาษี" */
    const val STICKER_PAY_TAX = "sticker_pay_tax"

    /** "ต่อทะเบียน" */
    const val STICKER_VEHICLE_REG = "sticker_vehicle_reg"

    /** "เงินผู้สูงอายุ" */
    const val STICKER_ELDERLY_ALLOWANCE = "sticker_elderly_allowance"

    /** "เงินบำนาญ" */
    const val STICKER_PENSION = "sticker_pension"

    /** "ไปธนาคาร" */
    const val STICKER_GO_BANK = "sticker_go_bank"

    /** "ทำความสะอาด" */
    const val STICKER_CLEAN_HOME = "sticker_clean_home"

    /** "เปลี่ยนผ้าปู" */
    const val STICKER_CHANGE_BEDDING = "sticker_change_bedding"

    /** "เปลี่ยนไส้กรอง" */
    const val STICKER_CHANGE_FILTER = "sticker_change_filter"

    /** "ทำสวน" */
    const val STICKER_GARDENING = "sticker_gardening"

    /** "ฉีดปลวก" */
    const val STICKER_PEST_CONTROL = "sticker_pest_control"

    /** "ช่างมาซ่อม" */
    const val STICKER_TECHNICIAN_REPAIR = "sticker_technician_repair"

    /** "ล้างรถ" */
    const val STICKER_CAR_WASH = "sticker_car_wash"

    /** "เปลี่ยนถังแก๊ส" */
    const val STICKER_REPLACE_GAS_TANK = "sticker_replace_gas_tank"

    /** "ไปวัด" */
    const val STICKER_GO_TEMPLE = "sticker_go_temple"

    /** "เวียนเทียน" */
    const val STICKER_CANDLE_PROCESSION = "sticker_candle_procession"

    /** "เยี่ยมญาติ" */
    const val STICKER_VISIT_RELATIVES = "sticker_visit_relatives"

    /** "งานบวช" */
    const val STICKER_ORDINATION = "sticker_ordination"

    /** "งานแต่ง" */
    const val STICKER_WEDDING = "sticker_wedding"

    /** "งานศพ" */
    const val STICKER_FUNERAL = "sticker_funeral"

    /** "งานเลี้ยง" */
    const val STICKER_PARTY_BANQUET = "sticker_party_banquet"

    /** "กินข้าวครอบครัว" */
    const val STICKER_FAMILY_DINNER = "sticker_family_dinner"

    /** "รับส่งหลาน" */
    const val STICKER_GRANDCHILD_PICKUP = "sticker_grandchild_pickup"

    /** "เยี่ยมคนป่วย" */
    const val STICKER_VISIT_PATIENT = "sticker_visit_patient"

    /** "ไปสนามบิน" */
    const val STICKER_AIRPORT = "sticker_airport"

    /** "ทำงาน" */
    const val STICKER_WORK = "sticker_work"

    /** "ทำงานที่บ้าน" */
    const val STICKER_WFH = "sticker_wfh"

    /** "ประชุม" */
    const val STICKER_WORK_MEETING = "sticker_work_meeting"

    /** "นัดลูกค้า" */
    const val STICKER_CLIENT_VISIT = "sticker_client_visit"

    /** "อบรม" */
    const val STICKER_TRAINING = "sticker_training"

    /** "ดูงาน" */
    const val STICKER_SITE_VISIT = "sticker_site_visit"

    /** "ส่งงาน" */
    const val STICKER_SUBMIT_WORK = "sticker_submit_work"

    /** "สอบ" */
    const val STICKER_EXAM = "sticker_exam"

    /** "เข้าเวร" */
    const val STICKER_DUTY_SHIFT = "sticker_duty_shift"

    /** "ทำโอที" */
    const val STICKER_OVERTIME = "sticker_overtime"

    /** "ลางาน" */
    const val STICKER_DAY_OFF = "sticker_day_off"

    /** "วิ่ง" */
    const val STICKER_RUNNING = "sticker_running"

    /** "ว่ายน้ำ" */
    const val STICKER_SWIMMING = "sticker_swimming"

    /** "เตะบอล" */
    const val STICKER_FOOTBALL = "sticker_football"

    /** "ตีแบด" */
    const val STICKER_BADMINTON = "sticker_badminton"

    /** "ปั่นจักรยาน" */
    const val STICKER_CYCLING = "sticker_cycling"

    /** "เดินออกกำลัง" */
    const val STICKER_WALKING = "sticker_walking"

    /** "โยคะ" */
    const val STICKER_YOGA = "sticker_yoga"

    /** "ฟิตเนส" */
    const val STICKER_FITNESS = "sticker_fitness"

    /** "ตีกอล์ฟ" */
    const val STICKER_GOLF = "sticker_golf"

    /** "รำไทเก๊ก" */
    const val STICKER_TAI_CHI = "sticker_tai_chi"

    /** "แข่งกีฬา" */
    const val STICKER_SPORTS_MATCH = "sticker_sports_match"

    /** "เรียนร้องเพลง" */
    const val STICKER_SINGING_CLASS = "sticker_singing_class"

    /** "เรียนดนตรี" */
    const val STICKER_MUSIC_CLASS = "sticker_music_class"

    /** "เรียนพิเศษ" */
    const val STICKER_TUTORING = "sticker_tutoring"

    /** "เรียนภาษา" */
    const val STICKER_LANGUAGE_CLASS = "sticker_language_class"

    /** "เรียนศิลปะ" */
    const val STICKER_ART_CLASS = "sticker_art_class"

    /** "เรียนทำอาหาร" */
    const val STICKER_COOKING_CLASS = "sticker_cooking_class"

    /** "เรียนเต้น" */
    const val STICKER_DANCE_CLASS = "sticker_dance_class"

    /** "ดูหนัง" */
    const val STICKER_MOVIE_CONCERT = "sticker_movie_concert"

    /** "อ่านหนังสือ" */
    const val STICKER_READING = "sticker_reading"

    /** "ถ่ายรูป" */
    const val STICKER_PHOTOGRAPHY = "sticker_photography"

    /** "กิจกรรมอาสา" */
    const val STICKER_VOLUNTEER = "sticker_volunteer"

    /** "ชมรม" */
    const val STICKER_CLUB = "sticker_club"

    /** "พาสัตว์หาหมอ" */
    const val STICKER_PET_VET = "sticker_pet_vet"

    /** "อาบน้ำสัตว์" */
    const val STICKER_PET_GROOM = "sticker_pet_groom"

    /** "ซื้ออาหารสัตว์" */
    const val STICKER_PET_FOOD = "sticker_pet_food"

    /** "ส่งพัสดุ" */
    const val STICKER_SEND_PARCEL = "sticker_send_parcel"

    /** "ต่อบัตร" */
    const val STICKER_RENEW_ID = "sticker_renew_id"

    /** "งดน้ำงดไฟ" */
    const val STICKER_UTILITY_OUTAGE = "sticker_utility_outage"

    /** คีย์ทั้งหมด 159 รายการ เรียงตาม manifest */
    val ALL: List<String> = listOf(
        LEAD_EVE_WAN_PHRA,
        LEAD_MORNING_WAN_PHRA,
        LEAD_EVE_HOLIDAY,
        LEAD_MORNING_HOLIDAY,
        LEAD_EVE_BOTH,
        LEAD_MORNING_BOTH,
        LEAD_EVE_STICKER,
        LEAD_MORNING_STICKER,
        OBS_EVE_MAKHA_BUCHA,
        OBS_MORNING_MAKHA_BUCHA,
        OBS_EVE_VISAKHA_BUCHA,
        OBS_MORNING_VISAKHA_BUCHA,
        OBS_EVE_ASALHA_BUCHA,
        OBS_MORNING_ASALHA_BUCHA,
        OBS_EVE_KHAO_PHANSA,
        OBS_MORNING_KHAO_PHANSA,
        OBS_EVE_OK_PHANSA,
        OBS_MORNING_OK_PHANSA,
        AND_HOLIDAY,
        SUBSTITUTE,
        AND_STICKER,
        AND_CONJUNCTION,
        HOLIDAY_NEW_YEAR,
        HOLIDAY_NEW_YEAR_EVE,
        HOLIDAY_CHAKRI,
        HOLIDAY_SONGKRAN,
        HOLIDAY_LABOUR,
        HOLIDAY_CORONATION,
        HOLIDAY_ROYAL_PLOUGHING,
        HOLIDAY_VISAKHA,
        HOLIDAY_MAKHA,
        HOLIDAY_ASALHA,
        HOLIDAY_KHAO_PHANSA,
        HOLIDAY_KING_BIRTHDAY,
        HOLIDAY_QUEEN_BIRTHDAY,
        HOLIDAY_MOTHERS_DAY,
        HOLIDAY_NAWAMIN,
        HOLIDAY_PIYAMAHARAJ,
        HOLIDAY_FATHERS_DAY,
        HOLIDAY_CONSTITUTION,
        HOLIDAY_SPECIAL,
        HOLIDAY_ROYAL_FUNERAL,
        STICKER_DOCTOR,
        STICKER_MEDICINE,
        STICKER_ALMS,
        STICKER_ELECTRIC_BILL,
        STICKER_WATER_BILL,
        STICKER_GENERAL_BILL,
        STICKER_BLOOD_TEST,
        STICKER_VACCINE,
        STICKER_DENTIST,
        STICKER_PHYSIO,
        STICKER_PICKUP_MEDICINE,
        STICKER_HEALTH_CHECK,
        STICKER_EXERCISE,
        STICKER_INTERNET_BILL,
        STICKER_GAS_BILL,
        STICKER_RENT_FEE,
        STICKER_CREDIT_BILL,
        STICKER_INSURANCE_TAX,
        STICKER_INCOME,
        STICKER_TRANSFER_SAVE,
        STICKER_TRASH,
        STICKER_HOME_REPAIR,
        STICKER_WATER_PLANTS,
        STICKER_LAUNDRY,
        STICKER_REFUEL,
        STICKER_CAR_SERVICE,
        STICKER_BIRTHDAY,
        STICKER_MERIT,
        STICKER_PRAY,
        STICKER_FAMILY_VISIT,
        STICKER_ANNIVERSARY,
        STICKER_TRAVEL,
        STICKER_MEETING,
        STICKER_PARCEL,
        STICKER_PET,
        STICKER_IMPORTANT,
        STICKER_GROCERY_MARKET,
        STICKER_FLEA_MARKET,
        STICKER_BUY_SUPPLIES,
        STICKER_COOK_MEAL,
        STICKER_EAT_OUT,
        STICKER_ORDER_WATER,
        STICKER_EYE_EXAM,
        STICKER_BLOOD_SUGAR,
        STICKER_BLOOD_PRESSURE,
        STICKER_FASTING,
        STICKER_THAI_MASSAGE,
        STICKER_WOUND_CARE,
        STICKER_BUY_MEDICINE,
        STICKER_HAIRCUT,
        STICKER_PHONE_BILL,
        STICKER_COMMON_FEE,
        STICKER_INSTALLMENT,
        STICKER_PAY_TAX,
        STICKER_VEHICLE_REG,
        STICKER_ELDERLY_ALLOWANCE,
        STICKER_PENSION,
        STICKER_GO_BANK,
        STICKER_CLEAN_HOME,
        STICKER_CHANGE_BEDDING,
        STICKER_CHANGE_FILTER,
        STICKER_GARDENING,
        STICKER_PEST_CONTROL,
        STICKER_TECHNICIAN_REPAIR,
        STICKER_CAR_WASH,
        STICKER_REPLACE_GAS_TANK,
        STICKER_GO_TEMPLE,
        STICKER_CANDLE_PROCESSION,
        STICKER_VISIT_RELATIVES,
        STICKER_ORDINATION,
        STICKER_WEDDING,
        STICKER_FUNERAL,
        STICKER_PARTY_BANQUET,
        STICKER_FAMILY_DINNER,
        STICKER_GRANDCHILD_PICKUP,
        STICKER_VISIT_PATIENT,
        STICKER_AIRPORT,
        STICKER_WORK,
        STICKER_WFH,
        STICKER_WORK_MEETING,
        STICKER_CLIENT_VISIT,
        STICKER_TRAINING,
        STICKER_SITE_VISIT,
        STICKER_SUBMIT_WORK,
        STICKER_EXAM,
        STICKER_DUTY_SHIFT,
        STICKER_OVERTIME,
        STICKER_DAY_OFF,
        STICKER_RUNNING,
        STICKER_SWIMMING,
        STICKER_FOOTBALL,
        STICKER_BADMINTON,
        STICKER_CYCLING,
        STICKER_WALKING,
        STICKER_YOGA,
        STICKER_FITNESS,
        STICKER_GOLF,
        STICKER_TAI_CHI,
        STICKER_SPORTS_MATCH,
        STICKER_SINGING_CLASS,
        STICKER_MUSIC_CLASS,
        STICKER_TUTORING,
        STICKER_LANGUAGE_CLASS,
        STICKER_ART_CLASS,
        STICKER_COOKING_CLASS,
        STICKER_DANCE_CLASS,
        STICKER_MOVIE_CONCERT,
        STICKER_READING,
        STICKER_PHOTOGRAPHY,
        STICKER_VOLUNTEER,
        STICKER_CLUB,
        STICKER_PET_VET,
        STICKER_PET_GROOM,
        STICKER_PET_FOOD,
        STICKER_SEND_PARCEL,
        STICKER_RENEW_ID,
        STICKER_UTILITY_OUTAGE,
    )

    /** วลีนำเต็มตามตาราง "ข้อความเตือน" (ไม่ต่อคำเพื่อลดรอยต่อ) */
    val LEADS: List<String> = listOf(
        LEAD_EVE_WAN_PHRA,
        LEAD_MORNING_WAN_PHRA,
        LEAD_EVE_HOLIDAY,
        LEAD_MORNING_HOLIDAY,
        LEAD_EVE_BOTH,
        LEAD_MORNING_BOTH,
        LEAD_EVE_STICKER,
        LEAD_MORNING_STICKER,
    )

    /** ชื่อวันสำคัญทางพุทธ → คีย์ "พรุ่งนี้ + ชื่อ" */
    val OBSERVANCE_EVE_BY_NAME: Map<String, String> = mapOf(
        "วันมาฆบูชา" to OBS_EVE_MAKHA_BUCHA,
        "วันวิสาขบูชา" to OBS_EVE_VISAKHA_BUCHA,
        "วันอาสาฬหบูชา" to OBS_EVE_ASALHA_BUCHA,
        "วันเข้าพรรษา" to OBS_EVE_KHAO_PHANSA,
        "วันออกพรรษา" to OBS_EVE_OK_PHANSA,
    )

    /** ชื่อวันสำคัญทางพุทธ → คีย์ "วันนี้ + ชื่อ" */
    val OBSERVANCE_MORNING_BY_NAME: Map<String, String> = mapOf(
        "วันมาฆบูชา" to OBS_MORNING_MAKHA_BUCHA,
        "วันวิสาขบูชา" to OBS_MORNING_VISAKHA_BUCHA,
        "วันอาสาฬหบูชา" to OBS_MORNING_ASALHA_BUCHA,
        "วันเข้าพรรษา" to OBS_MORNING_KHAO_PHANSA,
        "วันออกพรรษา" to OBS_MORNING_OK_PHANSA,
    )

    /** ชื่อวันหยุด (ตัดคำนำ "ชดเชย" แล้ว) → คีย์คลิปชื่อวันหยุด */
    val HOLIDAY_BY_NAME: Map<String, String> = mapOf(
        "วันขึ้นปีใหม่" to HOLIDAY_NEW_YEAR, 
        "วันสิ้นปี" to HOLIDAY_NEW_YEAR_EVE, 
        "วันจักรี" to HOLIDAY_CHAKRI, 
        "วันสงกรานต์" to HOLIDAY_SONGKRAN, 
        "วันแรงงานแห่งชาติ" to HOLIDAY_LABOUR, 
        "วันฉัตรมงคล" to HOLIDAY_CORONATION, 
        "วันพืชมงคล" to HOLIDAY_ROYAL_PLOUGHING, 
        "วันวิสาขบูชา" to HOLIDAY_VISAKHA, 
        "วันมาฆบูชา" to HOLIDAY_MAKHA, 
        "วันอาสาฬหบูชา" to HOLIDAY_ASALHA, 
        "วันเข้าพรรษา" to HOLIDAY_KHAO_PHANSA, 
        "วันเฉลิมพระชนมพรรษาพระบาทสมเด็จพระเจ้าอยู่หัว" to HOLIDAY_KING_BIRTHDAY, 
        "วันเฉลิมพระชนมพรรษาพระราชินี" to HOLIDAY_QUEEN_BIRTHDAY, 
        "วันแม่แห่งชาติ" to HOLIDAY_MOTHERS_DAY, 
        "วันนวมินทรมหาราช" to HOLIDAY_NAWAMIN, 
        "วันปิยมหาราช" to HOLIDAY_PIYAMAHARAJ, 
        "วันพ่อแห่งชาติ" to HOLIDAY_FATHERS_DAY, 
        "วันรัฐธรรมนูญ" to HOLIDAY_CONSTITUTION, 
        "วันหยุดเพิ่มเป็นกรณีพิเศษ" to HOLIDAY_SPECIAL, 
        "วันหยุดพิเศษ พระราชพิธีถวายพระเพลิงพระบรมศพ" to HOLIDAY_ROYAL_FUNERAL, 
    )

    /** id สติ๊กเกอร์มาตรฐาน (117 ชนิด) → คีย์คลิปชื่อสติ๊กเกอร์ */
    val STICKER_BY_ID: Map<String, String> = mapOf(
        "doctor" to STICKER_DOCTOR,
        "medicine" to STICKER_MEDICINE,
        "alms" to STICKER_ALMS,
        "electric_bill" to STICKER_ELECTRIC_BILL,
        "water_bill" to STICKER_WATER_BILL,
        "general_bill" to STICKER_GENERAL_BILL,
        "blood_test" to STICKER_BLOOD_TEST,
        "vaccine" to STICKER_VACCINE,
        "dentist" to STICKER_DENTIST,
        "physio" to STICKER_PHYSIO,
        "pickup_medicine" to STICKER_PICKUP_MEDICINE,
        "health_check" to STICKER_HEALTH_CHECK,
        "exercise" to STICKER_EXERCISE,
        "internet_bill" to STICKER_INTERNET_BILL,
        "gas_bill" to STICKER_GAS_BILL,
        "rent_fee" to STICKER_RENT_FEE,
        "credit_bill" to STICKER_CREDIT_BILL,
        "insurance_tax" to STICKER_INSURANCE_TAX,
        "income" to STICKER_INCOME,
        "transfer_save" to STICKER_TRANSFER_SAVE,
        "trash" to STICKER_TRASH,
        "home_repair" to STICKER_HOME_REPAIR,
        "water_plants" to STICKER_WATER_PLANTS,
        "laundry" to STICKER_LAUNDRY,
        "refuel" to STICKER_REFUEL,
        "car_service" to STICKER_CAR_SERVICE,
        "birthday" to STICKER_BIRTHDAY,
        "merit" to STICKER_MERIT,
        "pray" to STICKER_PRAY,
        "family_visit" to STICKER_FAMILY_VISIT,
        "anniversary" to STICKER_ANNIVERSARY,
        "travel" to STICKER_TRAVEL,
        "meeting" to STICKER_MEETING,
        "parcel" to STICKER_PARCEL,
        "pet" to STICKER_PET,
        "important" to STICKER_IMPORTANT,
        "grocery_market" to STICKER_GROCERY_MARKET,
        "flea_market" to STICKER_FLEA_MARKET,
        "buy_supplies" to STICKER_BUY_SUPPLIES,
        "cook_meal" to STICKER_COOK_MEAL,
        "eat_out" to STICKER_EAT_OUT,
        "order_water" to STICKER_ORDER_WATER,
        "eye_exam" to STICKER_EYE_EXAM,
        "blood_sugar" to STICKER_BLOOD_SUGAR,
        "blood_pressure" to STICKER_BLOOD_PRESSURE,
        "fasting" to STICKER_FASTING,
        "thai_massage" to STICKER_THAI_MASSAGE,
        "wound_care" to STICKER_WOUND_CARE,
        "buy_medicine" to STICKER_BUY_MEDICINE,
        "haircut" to STICKER_HAIRCUT,
        "phone_bill" to STICKER_PHONE_BILL,
        "common_fee" to STICKER_COMMON_FEE,
        "installment" to STICKER_INSTALLMENT,
        "pay_tax" to STICKER_PAY_TAX,
        "vehicle_reg" to STICKER_VEHICLE_REG,
        "elderly_allowance" to STICKER_ELDERLY_ALLOWANCE,
        "pension" to STICKER_PENSION,
        "go_bank" to STICKER_GO_BANK,
        "clean_home" to STICKER_CLEAN_HOME,
        "change_bedding" to STICKER_CHANGE_BEDDING,
        "change_filter" to STICKER_CHANGE_FILTER,
        "gardening" to STICKER_GARDENING,
        "pest_control" to STICKER_PEST_CONTROL,
        "technician_repair" to STICKER_TECHNICIAN_REPAIR,
        "car_wash" to STICKER_CAR_WASH,
        "replace_gas_tank" to STICKER_REPLACE_GAS_TANK,
        "go_temple" to STICKER_GO_TEMPLE,
        "candle_procession" to STICKER_CANDLE_PROCESSION,
        "visit_relatives" to STICKER_VISIT_RELATIVES,
        "ordination" to STICKER_ORDINATION,
        "wedding" to STICKER_WEDDING,
        "funeral" to STICKER_FUNERAL,
        "party_banquet" to STICKER_PARTY_BANQUET,
        "family_dinner" to STICKER_FAMILY_DINNER,
        "grandchild_pickup" to STICKER_GRANDCHILD_PICKUP,
        "visit_patient" to STICKER_VISIT_PATIENT,
        "airport" to STICKER_AIRPORT,
        "work" to STICKER_WORK,
        "wfh" to STICKER_WFH,
        "work_meeting" to STICKER_WORK_MEETING,
        "client_visit" to STICKER_CLIENT_VISIT,
        "training" to STICKER_TRAINING,
        "site_visit" to STICKER_SITE_VISIT,
        "submit_work" to STICKER_SUBMIT_WORK,
        "exam" to STICKER_EXAM,
        "duty_shift" to STICKER_DUTY_SHIFT,
        "overtime" to STICKER_OVERTIME,
        "day_off" to STICKER_DAY_OFF,
        "running" to STICKER_RUNNING,
        "swimming" to STICKER_SWIMMING,
        "football" to STICKER_FOOTBALL,
        "badminton" to STICKER_BADMINTON,
        "cycling" to STICKER_CYCLING,
        "walking" to STICKER_WALKING,
        "yoga" to STICKER_YOGA,
        "fitness" to STICKER_FITNESS,
        "golf" to STICKER_GOLF,
        "tai_chi" to STICKER_TAI_CHI,
        "sports_match" to STICKER_SPORTS_MATCH,
        "singing_class" to STICKER_SINGING_CLASS,
        "music_class" to STICKER_MUSIC_CLASS,
        "tutoring" to STICKER_TUTORING,
        "language_class" to STICKER_LANGUAGE_CLASS,
        "art_class" to STICKER_ART_CLASS,
        "cooking_class" to STICKER_COOKING_CLASS,
        "dance_class" to STICKER_DANCE_CLASS,
        "movie_concert" to STICKER_MOVIE_CONCERT,
        "reading" to STICKER_READING,
        "photography" to STICKER_PHOTOGRAPHY,
        "volunteer" to STICKER_VOLUNTEER,
        "club" to STICKER_CLUB,
        "pet_vet" to STICKER_PET_VET,
        "pet_groom" to STICKER_PET_GROOM,
        "pet_food" to STICKER_PET_FOOD,
        "send_parcel" to STICKER_SEND_PARCEL,
        "renew_id" to STICKER_RENEW_ID,
        "utility_outage" to STICKER_UTILITY_OUTAGE,
    )

    /** ข้อความไทยของทุกคีย์ (ใช้ตรวจจำนวนตัวอักษรและกันข้อความหลุดจาก manifest) */
    val TEXT_BY_KEY: Map<String, String> = mapOf(
        LEAD_EVE_WAN_PHRA to "พรุ่งนี้วันพระ",
        LEAD_MORNING_WAN_PHRA to "วันนี้วันพระ",
        LEAD_EVE_HOLIDAY to "พรุ่งนี้วันหยุด",
        LEAD_MORNING_HOLIDAY to "วันนี้วันหยุด",
        LEAD_EVE_BOTH to "พรุ่งนี้วันพระ และวันหยุด",
        LEAD_MORNING_BOTH to "วันนี้วันพระ และวันหยุด",
        LEAD_EVE_STICKER to "พรุ่งนี้มีนัด",
        LEAD_MORNING_STICKER to "วันนี้มีนัด",
        OBS_EVE_MAKHA_BUCHA to "พรุ่งนี้วันมาฆบูชา",
        OBS_MORNING_MAKHA_BUCHA to "วันนี้วันมาฆบูชา",
        OBS_EVE_VISAKHA_BUCHA to "พรุ่งนี้วันวิสาขบูชา",
        OBS_MORNING_VISAKHA_BUCHA to "วันนี้วันวิสาขบูชา",
        OBS_EVE_ASALHA_BUCHA to "พรุ่งนี้วันอาสาฬหบูชา",
        OBS_MORNING_ASALHA_BUCHA to "วันนี้วันอาสาฬหบูชา",
        OBS_EVE_KHAO_PHANSA to "พรุ่งนี้วันเข้าพรรษา",
        OBS_MORNING_KHAO_PHANSA to "วันนี้วันเข้าพรรษา",
        OBS_EVE_OK_PHANSA to "พรุ่งนี้วันออกพรรษา",
        OBS_MORNING_OK_PHANSA to "วันนี้วันออกพรรษา",
        AND_HOLIDAY to "และวันหยุด",
        SUBSTITUTE to "ชดเชย",
        AND_STICKER to "และมีนัด",
        AND_CONJUNCTION to "และ",
        HOLIDAY_NEW_YEAR to "วันขึ้นปีใหม่",
        HOLIDAY_NEW_YEAR_EVE to "วันสิ้นปี",
        HOLIDAY_CHAKRI to "วันจักรี",
        HOLIDAY_SONGKRAN to "วันสงกรานต์",
        HOLIDAY_LABOUR to "วันแรงงานแห่งชาติ",
        HOLIDAY_CORONATION to "วันฉัตรมงคล",
        HOLIDAY_ROYAL_PLOUGHING to "วันพืชมงคล",
        HOLIDAY_VISAKHA to "วันวิสาขบูชา",
        HOLIDAY_MAKHA to "วันมาฆบูชา",
        HOLIDAY_ASALHA to "วันอาสาฬหบูชา",
        HOLIDAY_KHAO_PHANSA to "วันเข้าพรรษา",
        HOLIDAY_KING_BIRTHDAY to "วันเฉลิมพระชนมพรรษาพระบาทสมเด็จพระเจ้าอยู่หัว",
        HOLIDAY_QUEEN_BIRTHDAY to "วันเฉลิมพระชนมพรรษาพระราชินี",
        HOLIDAY_MOTHERS_DAY to "วันแม่แห่งชาติ",
        HOLIDAY_NAWAMIN to "วันนวมินทรมหาราช",
        HOLIDAY_PIYAMAHARAJ to "วันปิยมหาราช",
        HOLIDAY_FATHERS_DAY to "วันพ่อแห่งชาติ",
        HOLIDAY_CONSTITUTION to "วันรัฐธรรมนูญ",
        HOLIDAY_SPECIAL to "วันหยุดเพิ่มเป็นกรณีพิเศษ",
        HOLIDAY_ROYAL_FUNERAL to "วันหยุดพิเศษ พระราชพิธีถวายพระเพลิงพระบรมศพ",
        STICKER_DOCTOR to "หาหมอ",
        STICKER_MEDICINE to "กินยา",
        STICKER_ALMS to "ใส่บาตร",
        STICKER_ELECTRIC_BILL to "จ่ายค่าไฟ",
        STICKER_WATER_BILL to "จ่ายค่าน้ำ",
        STICKER_GENERAL_BILL to "จ่ายบิล",
        STICKER_BLOOD_TEST to "เจาะเลือด",
        STICKER_VACCINE to "ฉีดวัคซีน",
        STICKER_DENTIST to "ทำฟัน",
        STICKER_PHYSIO to "กายภาพ",
        STICKER_PICKUP_MEDICINE to "รับยา",
        STICKER_HEALTH_CHECK to "ตรวจสุขภาพ",
        STICKER_EXERCISE to "ออกกำลังกาย",
        STICKER_INTERNET_BILL to "ค่าเน็ต",
        STICKER_GAS_BILL to "ค่าแก๊ส",
        STICKER_RENT_FEE to "ค่าเช่า",
        STICKER_CREDIT_BILL to "ค่าบัตร",
        STICKER_INSURANCE_TAX to "ต่อประกัน",
        STICKER_INCOME to "เงินออก",
        STICKER_TRANSFER_SAVE to "โอนเงิน",
        STICKER_TRASH to "ทิ้งขยะ",
        STICKER_HOME_REPAIR to "ล้างแอร์",
        STICKER_WATER_PLANTS to "รดน้ำต้นไม้",
        STICKER_LAUNDRY to "ซักผ้า",
        STICKER_REFUEL to "เติมน้ำมัน",
        STICKER_CAR_SERVICE to "เช็ครถ",
        STICKER_BIRTHDAY to "วันเกิด",
        STICKER_MERIT to "ทำบุญ",
        STICKER_PRAY to "ไหว้พระ",
        STICKER_FAMILY_VISIT to "ลูกหลานมา",
        STICKER_ANNIVERSARY to "ครบรอบ",
        STICKER_TRAVEL to "เดินทาง",
        STICKER_MEETING to "นัดหมาย",
        STICKER_PARCEL to "รับพัสดุ",
        STICKER_PET to "สัตว์เลี้ยง",
        STICKER_IMPORTANT to "สำคัญ",
        STICKER_GROCERY_MARKET to "จ่ายตลาด",
        STICKER_FLEA_MARKET to "ตลาดนัด",
        STICKER_BUY_SUPPLIES to "ซื้อของใช้",
        STICKER_COOK_MEAL to "ทำกับข้าว",
        STICKER_EAT_OUT to "กินข้าวนอกบ้าน",
        STICKER_ORDER_WATER to "สั่งน้ำดื่ม",
        STICKER_EYE_EXAM to "ตรวจตา",
        STICKER_BLOOD_SUGAR to "ตรวจน้ำตาล",
        STICKER_BLOOD_PRESSURE to "วัดความดัน",
        STICKER_FASTING to "งดอาหาร",
        STICKER_THAI_MASSAGE to "นวดแผนไทย",
        STICKER_WOUND_CARE to "ทำแผล",
        STICKER_BUY_MEDICINE to "ซื้อยา",
        STICKER_HAIRCUT to "ตัดผม",
        STICKER_PHONE_BILL to "ค่ามือถือ",
        STICKER_COMMON_FEE to "ค่าส่วนกลาง",
        STICKER_INSTALLMENT to "ค่าผ่อน",
        STICKER_PAY_TAX to "จ่ายภาษี",
        STICKER_VEHICLE_REG to "ต่อทะเบียน",
        STICKER_ELDERLY_ALLOWANCE to "เงินผู้สูงอายุ",
        STICKER_PENSION to "เงินบำนาญ",
        STICKER_GO_BANK to "ไปธนาคาร",
        STICKER_CLEAN_HOME to "ทำความสะอาด",
        STICKER_CHANGE_BEDDING to "เปลี่ยนผ้าปู",
        STICKER_CHANGE_FILTER to "เปลี่ยนไส้กรอง",
        STICKER_GARDENING to "ทำสวน",
        STICKER_PEST_CONTROL to "ฉีดปลวก",
        STICKER_TECHNICIAN_REPAIR to "ช่างมาซ่อม",
        STICKER_CAR_WASH to "ล้างรถ",
        STICKER_REPLACE_GAS_TANK to "เปลี่ยนถังแก๊ส",
        STICKER_GO_TEMPLE to "ไปวัด",
        STICKER_CANDLE_PROCESSION to "เวียนเทียน",
        STICKER_VISIT_RELATIVES to "เยี่ยมญาติ",
        STICKER_ORDINATION to "งานบวช",
        STICKER_WEDDING to "งานแต่ง",
        STICKER_FUNERAL to "งานศพ",
        STICKER_PARTY_BANQUET to "งานเลี้ยง",
        STICKER_FAMILY_DINNER to "กินข้าวครอบครัว",
        STICKER_GRANDCHILD_PICKUP to "รับส่งหลาน",
        STICKER_VISIT_PATIENT to "เยี่ยมคนป่วย",
        STICKER_AIRPORT to "ไปสนามบิน",
        STICKER_WORK to "ทำงาน",
        STICKER_WFH to "ทำงานที่บ้าน",
        STICKER_WORK_MEETING to "ประชุม",
        STICKER_CLIENT_VISIT to "นัดลูกค้า",
        STICKER_TRAINING to "อบรม",
        STICKER_SITE_VISIT to "ดูงาน",
        STICKER_SUBMIT_WORK to "ส่งงาน",
        STICKER_EXAM to "สอบ",
        STICKER_DUTY_SHIFT to "เข้าเวร",
        STICKER_OVERTIME to "ทำโอที",
        STICKER_DAY_OFF to "ลางาน",
        STICKER_RUNNING to "วิ่ง",
        STICKER_SWIMMING to "ว่ายน้ำ",
        STICKER_FOOTBALL to "เตะบอล",
        STICKER_BADMINTON to "ตีแบด",
        STICKER_CYCLING to "ปั่นจักรยาน",
        STICKER_WALKING to "เดินออกกำลัง",
        STICKER_YOGA to "โยคะ",
        STICKER_FITNESS to "ฟิตเนส",
        STICKER_GOLF to "ตีกอล์ฟ",
        STICKER_TAI_CHI to "รำไทเก๊ก",
        STICKER_SPORTS_MATCH to "แข่งกีฬา",
        STICKER_SINGING_CLASS to "เรียนร้องเพลง",
        STICKER_MUSIC_CLASS to "เรียนดนตรี",
        STICKER_TUTORING to "เรียนพิเศษ",
        STICKER_LANGUAGE_CLASS to "เรียนภาษา",
        STICKER_ART_CLASS to "เรียนศิลปะ",
        STICKER_COOKING_CLASS to "เรียนทำอาหาร",
        STICKER_DANCE_CLASS to "เรียนเต้น",
        STICKER_MOVIE_CONCERT to "ดูหนัง",
        STICKER_READING to "อ่านหนังสือ",
        STICKER_PHOTOGRAPHY to "ถ่ายรูป",
        STICKER_VOLUNTEER to "กิจกรรมอาสา",
        STICKER_CLUB to "ชมรม",
        STICKER_PET_VET to "พาสัตว์หาหมอ",
        STICKER_PET_GROOM to "อาบน้ำสัตว์",
        STICKER_PET_FOOD to "ซื้ออาหารสัตว์",
        STICKER_SEND_PARCEL to "ส่งพัสดุ",
        STICKER_RENEW_ID to "ต่อบัตร",
        STICKER_UTILITY_OUTAGE to "งดน้ำงดไฟ",
    )

    /** จำนวนตัวอักษรทั้งหมดของชุดคลิป (1632) */
    const val TOTAL_CHARS: Int = 1632
}
