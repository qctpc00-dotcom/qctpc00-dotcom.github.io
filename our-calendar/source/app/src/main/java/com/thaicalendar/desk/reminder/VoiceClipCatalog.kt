package com.thaicalendar.desk.reminder

import com.thaicalendar.desk.R

/**
 * สร้างโดย `tools/reminder/make_voice_clips.py` จาก `tools/reminder/clips.json` — **ห้ามแก้ด้วยมือ**
 *
 * แมปคีย์ของ [VoiceClipKeys] → `R.raw.voice_*` เฉพาะไฟล์ WAV ที่มีอยู่จริงบนดิสก์ ·
 * คีย์ที่ยังไม่มีไฟล์ WAV หรือไม่รู้จัก = `null` (ผู้เรียกใช้เสียงสัญญาณแทน)
 */
object VoiceClipCatalog {

    /** resource ของคลิปเสียงพูดตาม [key] หรือ `null` ถ้าไม่มีไฟล์ WAV ของคลิปนี้ */
    fun resId(key: String): Int? = when (key) {
        VoiceClipKeys.LEAD_EVE_WAN_PHRA -> R.raw.voice_lead_eve_wan_phra
        VoiceClipKeys.LEAD_MORNING_WAN_PHRA -> R.raw.voice_lead_morning_wan_phra
        VoiceClipKeys.LEAD_EVE_HOLIDAY -> R.raw.voice_lead_eve_holiday
        VoiceClipKeys.LEAD_MORNING_HOLIDAY -> R.raw.voice_lead_morning_holiday
        VoiceClipKeys.LEAD_EVE_BOTH -> R.raw.voice_lead_eve_both
        VoiceClipKeys.LEAD_MORNING_BOTH -> R.raw.voice_lead_morning_both
        VoiceClipKeys.LEAD_EVE_STICKER -> R.raw.voice_lead_eve_sticker
        VoiceClipKeys.LEAD_MORNING_STICKER -> R.raw.voice_lead_morning_sticker
        VoiceClipKeys.OBS_EVE_MAKHA_BUCHA -> R.raw.voice_obs_eve_makha_bucha
        VoiceClipKeys.OBS_MORNING_MAKHA_BUCHA -> R.raw.voice_obs_morning_makha_bucha
        VoiceClipKeys.OBS_EVE_VISAKHA_BUCHA -> R.raw.voice_obs_eve_visakha_bucha
        VoiceClipKeys.OBS_MORNING_VISAKHA_BUCHA -> R.raw.voice_obs_morning_visakha_bucha
        VoiceClipKeys.OBS_EVE_ASALHA_BUCHA -> R.raw.voice_obs_eve_asalha_bucha
        VoiceClipKeys.OBS_MORNING_ASALHA_BUCHA -> R.raw.voice_obs_morning_asalha_bucha
        VoiceClipKeys.OBS_EVE_KHAO_PHANSA -> R.raw.voice_obs_eve_khao_phansa
        VoiceClipKeys.OBS_MORNING_KHAO_PHANSA -> R.raw.voice_obs_morning_khao_phansa
        VoiceClipKeys.OBS_EVE_OK_PHANSA -> R.raw.voice_obs_eve_ok_phansa
        VoiceClipKeys.OBS_MORNING_OK_PHANSA -> R.raw.voice_obs_morning_ok_phansa
        VoiceClipKeys.AND_HOLIDAY -> R.raw.voice_and_holiday
        VoiceClipKeys.SUBSTITUTE -> R.raw.voice_substitute
        VoiceClipKeys.AND_STICKER -> R.raw.voice_and_sticker
        VoiceClipKeys.AND_CONJUNCTION -> R.raw.voice_and_conjunction
        VoiceClipKeys.HOLIDAY_NEW_YEAR -> R.raw.voice_holiday_new_year
        VoiceClipKeys.HOLIDAY_NEW_YEAR_EVE -> R.raw.voice_holiday_new_year_eve
        VoiceClipKeys.HOLIDAY_CHAKRI -> R.raw.voice_holiday_chakri
        VoiceClipKeys.HOLIDAY_SONGKRAN -> R.raw.voice_holiday_songkran
        VoiceClipKeys.HOLIDAY_LABOUR -> R.raw.voice_holiday_labour
        VoiceClipKeys.HOLIDAY_CORONATION -> R.raw.voice_holiday_coronation
        VoiceClipKeys.HOLIDAY_ROYAL_PLOUGHING -> R.raw.voice_holiday_royal_ploughing
        VoiceClipKeys.HOLIDAY_VISAKHA -> R.raw.voice_holiday_visakha
        VoiceClipKeys.HOLIDAY_MAKHA -> R.raw.voice_holiday_makha
        VoiceClipKeys.HOLIDAY_ASALHA -> R.raw.voice_holiday_asalha
        VoiceClipKeys.HOLIDAY_KHAO_PHANSA -> R.raw.voice_holiday_khao_phansa
        VoiceClipKeys.HOLIDAY_KING_BIRTHDAY -> R.raw.voice_holiday_king_birthday
        VoiceClipKeys.HOLIDAY_QUEEN_BIRTHDAY -> R.raw.voice_holiday_queen_birthday
        VoiceClipKeys.HOLIDAY_MOTHERS_DAY -> R.raw.voice_holiday_mothers_day
        VoiceClipKeys.HOLIDAY_NAWAMIN -> R.raw.voice_holiday_nawamin
        VoiceClipKeys.HOLIDAY_PIYAMAHARAJ -> R.raw.voice_holiday_piyamaharaj
        VoiceClipKeys.HOLIDAY_FATHERS_DAY -> R.raw.voice_holiday_fathers_day
        VoiceClipKeys.HOLIDAY_CONSTITUTION -> R.raw.voice_holiday_constitution
        VoiceClipKeys.HOLIDAY_SPECIAL -> R.raw.voice_holiday_special
        VoiceClipKeys.HOLIDAY_ROYAL_FUNERAL -> R.raw.voice_holiday_royal_funeral
        VoiceClipKeys.STICKER_DOCTOR -> R.raw.voice_sticker_doctor
        VoiceClipKeys.STICKER_MEDICINE -> R.raw.voice_sticker_medicine
        VoiceClipKeys.STICKER_ALMS -> R.raw.voice_sticker_alms
        VoiceClipKeys.STICKER_ELECTRIC_BILL -> R.raw.voice_sticker_electric_bill
        VoiceClipKeys.STICKER_WATER_BILL -> R.raw.voice_sticker_water_bill
        VoiceClipKeys.STICKER_GENERAL_BILL -> R.raw.voice_sticker_general_bill
        VoiceClipKeys.STICKER_BLOOD_TEST -> R.raw.voice_sticker_blood_test
        VoiceClipKeys.STICKER_VACCINE -> R.raw.voice_sticker_vaccine
        VoiceClipKeys.STICKER_DENTIST -> R.raw.voice_sticker_dentist
        VoiceClipKeys.STICKER_PHYSIO -> R.raw.voice_sticker_physio
        VoiceClipKeys.STICKER_PICKUP_MEDICINE -> R.raw.voice_sticker_pickup_medicine
        VoiceClipKeys.STICKER_HEALTH_CHECK -> R.raw.voice_sticker_health_check
        VoiceClipKeys.STICKER_EXERCISE -> R.raw.voice_sticker_exercise
        VoiceClipKeys.STICKER_INTERNET_BILL -> R.raw.voice_sticker_internet_bill
        VoiceClipKeys.STICKER_GAS_BILL -> R.raw.voice_sticker_gas_bill
        VoiceClipKeys.STICKER_RENT_FEE -> R.raw.voice_sticker_rent_fee
        VoiceClipKeys.STICKER_CREDIT_BILL -> R.raw.voice_sticker_credit_bill
        VoiceClipKeys.STICKER_INSURANCE_TAX -> R.raw.voice_sticker_insurance_tax
        VoiceClipKeys.STICKER_INCOME -> R.raw.voice_sticker_income
        VoiceClipKeys.STICKER_TRANSFER_SAVE -> R.raw.voice_sticker_transfer_save
        VoiceClipKeys.STICKER_TRASH -> R.raw.voice_sticker_trash
        VoiceClipKeys.STICKER_HOME_REPAIR -> R.raw.voice_sticker_home_repair
        VoiceClipKeys.STICKER_WATER_PLANTS -> R.raw.voice_sticker_water_plants
        VoiceClipKeys.STICKER_LAUNDRY -> R.raw.voice_sticker_laundry
        VoiceClipKeys.STICKER_REFUEL -> R.raw.voice_sticker_refuel
        VoiceClipKeys.STICKER_CAR_SERVICE -> R.raw.voice_sticker_car_service
        VoiceClipKeys.STICKER_BIRTHDAY -> R.raw.voice_sticker_birthday
        VoiceClipKeys.STICKER_MERIT -> R.raw.voice_sticker_merit
        VoiceClipKeys.STICKER_PRAY -> R.raw.voice_sticker_pray
        VoiceClipKeys.STICKER_FAMILY_VISIT -> R.raw.voice_sticker_family_visit
        VoiceClipKeys.STICKER_ANNIVERSARY -> R.raw.voice_sticker_anniversary
        VoiceClipKeys.STICKER_TRAVEL -> R.raw.voice_sticker_travel
        VoiceClipKeys.STICKER_MEETING -> R.raw.voice_sticker_meeting
        VoiceClipKeys.STICKER_PARCEL -> R.raw.voice_sticker_parcel
        VoiceClipKeys.STICKER_PET -> R.raw.voice_sticker_pet
        VoiceClipKeys.STICKER_IMPORTANT -> R.raw.voice_sticker_important
        VoiceClipKeys.STICKER_GROCERY_MARKET -> R.raw.voice_sticker_grocery_market
        VoiceClipKeys.STICKER_FLEA_MARKET -> R.raw.voice_sticker_flea_market
        VoiceClipKeys.STICKER_BUY_SUPPLIES -> R.raw.voice_sticker_buy_supplies
        VoiceClipKeys.STICKER_COOK_MEAL -> R.raw.voice_sticker_cook_meal
        VoiceClipKeys.STICKER_EAT_OUT -> R.raw.voice_sticker_eat_out
        VoiceClipKeys.STICKER_ORDER_WATER -> R.raw.voice_sticker_order_water
        VoiceClipKeys.STICKER_EYE_EXAM -> R.raw.voice_sticker_eye_exam
        VoiceClipKeys.STICKER_BLOOD_SUGAR -> R.raw.voice_sticker_blood_sugar
        VoiceClipKeys.STICKER_BLOOD_PRESSURE -> R.raw.voice_sticker_blood_pressure
        VoiceClipKeys.STICKER_FASTING -> R.raw.voice_sticker_fasting
        VoiceClipKeys.STICKER_THAI_MASSAGE -> R.raw.voice_sticker_thai_massage
        VoiceClipKeys.STICKER_WOUND_CARE -> R.raw.voice_sticker_wound_care
        VoiceClipKeys.STICKER_BUY_MEDICINE -> R.raw.voice_sticker_buy_medicine
        VoiceClipKeys.STICKER_HAIRCUT -> R.raw.voice_sticker_haircut
        VoiceClipKeys.STICKER_PHONE_BILL -> R.raw.voice_sticker_phone_bill
        VoiceClipKeys.STICKER_COMMON_FEE -> R.raw.voice_sticker_common_fee
        VoiceClipKeys.STICKER_INSTALLMENT -> R.raw.voice_sticker_installment
        VoiceClipKeys.STICKER_PAY_TAX -> R.raw.voice_sticker_pay_tax
        VoiceClipKeys.STICKER_VEHICLE_REG -> R.raw.voice_sticker_vehicle_reg
        VoiceClipKeys.STICKER_ELDERLY_ALLOWANCE -> R.raw.voice_sticker_elderly_allowance
        VoiceClipKeys.STICKER_PENSION -> R.raw.voice_sticker_pension
        VoiceClipKeys.STICKER_GO_BANK -> R.raw.voice_sticker_go_bank
        VoiceClipKeys.STICKER_CLEAN_HOME -> R.raw.voice_sticker_clean_home
        VoiceClipKeys.STICKER_CHANGE_BEDDING -> R.raw.voice_sticker_change_bedding
        VoiceClipKeys.STICKER_CHANGE_FILTER -> R.raw.voice_sticker_change_filter
        VoiceClipKeys.STICKER_GARDENING -> R.raw.voice_sticker_gardening
        VoiceClipKeys.STICKER_PEST_CONTROL -> R.raw.voice_sticker_pest_control
        VoiceClipKeys.STICKER_TECHNICIAN_REPAIR -> R.raw.voice_sticker_technician_repair
        VoiceClipKeys.STICKER_CAR_WASH -> R.raw.voice_sticker_car_wash
        VoiceClipKeys.STICKER_REPLACE_GAS_TANK -> R.raw.voice_sticker_replace_gas_tank
        VoiceClipKeys.STICKER_GO_TEMPLE -> R.raw.voice_sticker_go_temple
        VoiceClipKeys.STICKER_CANDLE_PROCESSION -> R.raw.voice_sticker_candle_procession
        VoiceClipKeys.STICKER_VISIT_RELATIVES -> R.raw.voice_sticker_visit_relatives
        VoiceClipKeys.STICKER_ORDINATION -> R.raw.voice_sticker_ordination
        VoiceClipKeys.STICKER_WEDDING -> R.raw.voice_sticker_wedding
        VoiceClipKeys.STICKER_FUNERAL -> R.raw.voice_sticker_funeral
        VoiceClipKeys.STICKER_PARTY_BANQUET -> R.raw.voice_sticker_party_banquet
        VoiceClipKeys.STICKER_FAMILY_DINNER -> R.raw.voice_sticker_family_dinner
        VoiceClipKeys.STICKER_GRANDCHILD_PICKUP -> R.raw.voice_sticker_grandchild_pickup
        VoiceClipKeys.STICKER_VISIT_PATIENT -> R.raw.voice_sticker_visit_patient
        VoiceClipKeys.STICKER_AIRPORT -> R.raw.voice_sticker_airport
        VoiceClipKeys.STICKER_WORK -> R.raw.voice_sticker_work
        VoiceClipKeys.STICKER_WFH -> R.raw.voice_sticker_wfh
        VoiceClipKeys.STICKER_WORK_MEETING -> R.raw.voice_sticker_work_meeting
        VoiceClipKeys.STICKER_CLIENT_VISIT -> R.raw.voice_sticker_client_visit
        VoiceClipKeys.STICKER_TRAINING -> R.raw.voice_sticker_training
        VoiceClipKeys.STICKER_SITE_VISIT -> R.raw.voice_sticker_site_visit
        VoiceClipKeys.STICKER_SUBMIT_WORK -> R.raw.voice_sticker_submit_work
        VoiceClipKeys.STICKER_EXAM -> R.raw.voice_sticker_exam
        VoiceClipKeys.STICKER_DUTY_SHIFT -> R.raw.voice_sticker_duty_shift
        VoiceClipKeys.STICKER_OVERTIME -> R.raw.voice_sticker_overtime
        VoiceClipKeys.STICKER_DAY_OFF -> R.raw.voice_sticker_day_off
        VoiceClipKeys.STICKER_RUNNING -> R.raw.voice_sticker_running
        VoiceClipKeys.STICKER_SWIMMING -> R.raw.voice_sticker_swimming
        VoiceClipKeys.STICKER_FOOTBALL -> R.raw.voice_sticker_football
        VoiceClipKeys.STICKER_BADMINTON -> R.raw.voice_sticker_badminton
        VoiceClipKeys.STICKER_CYCLING -> R.raw.voice_sticker_cycling
        VoiceClipKeys.STICKER_WALKING -> R.raw.voice_sticker_walking
        VoiceClipKeys.STICKER_YOGA -> R.raw.voice_sticker_yoga
        VoiceClipKeys.STICKER_FITNESS -> R.raw.voice_sticker_fitness
        VoiceClipKeys.STICKER_GOLF -> R.raw.voice_sticker_golf
        VoiceClipKeys.STICKER_TAI_CHI -> R.raw.voice_sticker_tai_chi
        VoiceClipKeys.STICKER_SPORTS_MATCH -> R.raw.voice_sticker_sports_match
        VoiceClipKeys.STICKER_SINGING_CLASS -> R.raw.voice_sticker_singing_class
        VoiceClipKeys.STICKER_MUSIC_CLASS -> R.raw.voice_sticker_music_class
        VoiceClipKeys.STICKER_TUTORING -> R.raw.voice_sticker_tutoring
        VoiceClipKeys.STICKER_LANGUAGE_CLASS -> R.raw.voice_sticker_language_class
        VoiceClipKeys.STICKER_ART_CLASS -> R.raw.voice_sticker_art_class
        VoiceClipKeys.STICKER_COOKING_CLASS -> R.raw.voice_sticker_cooking_class
        VoiceClipKeys.STICKER_DANCE_CLASS -> R.raw.voice_sticker_dance_class
        VoiceClipKeys.STICKER_MOVIE_CONCERT -> R.raw.voice_sticker_movie_concert
        VoiceClipKeys.STICKER_READING -> R.raw.voice_sticker_reading
        VoiceClipKeys.STICKER_PHOTOGRAPHY -> R.raw.voice_sticker_photography
        VoiceClipKeys.STICKER_VOLUNTEER -> R.raw.voice_sticker_volunteer
        VoiceClipKeys.STICKER_CLUB -> R.raw.voice_sticker_club
        VoiceClipKeys.STICKER_PET_VET -> R.raw.voice_sticker_pet_vet
        VoiceClipKeys.STICKER_PET_GROOM -> R.raw.voice_sticker_pet_groom
        VoiceClipKeys.STICKER_PET_FOOD -> R.raw.voice_sticker_pet_food
        VoiceClipKeys.STICKER_SEND_PARCEL -> R.raw.voice_sticker_send_parcel
        VoiceClipKeys.STICKER_RENEW_ID -> R.raw.voice_sticker_renew_id
        VoiceClipKeys.STICKER_UTILITY_OUTAGE -> R.raw.voice_sticker_utility_outage
        else -> null
    }

    /** แปลงคีย์หลายตัวเป็น resource ตามลำดับ; คีย์ใดแปลงไม่ได้ → `null` (ต้องเล่นเสียงสัญญาณแทนทั้งการเตือน) */
    fun resIds(keys: List<String>): List<Int>? {
        val out = ArrayList<Int>(keys.size)
        for (key in keys) out += resId(key) ?: return null
        return out
    }
}
