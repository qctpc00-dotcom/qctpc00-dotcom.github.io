package com.thaicalendar.desk.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType

/**
 * คู่สีพื้น ขอบ และเส้น/ตัวหนังสือของสติ๊กเกอร์แต่ละชนิด (คอนทราสต์ตัวอักษร >= 7:1 ทุกคู่)
 */
data class StickerColorPair(
    val background: Color,
    val border: Color,
    val foreground: Color,
)

/** รายการชุดสีสำหรับเลือกสร้าง Custom Sticker */
data class StickerPaletteOption(
    val key: String,
    val labelThai: String,
    val colors: StickerColorPair,
)

/** ชุดสีคอนทราสต์สูง 8 ชุด (WCAG >= 7:1 ระหว่าง foreground และ background) */
object StickerPalette {
    val Red = StickerColorPair(
        background = Color(0xFFFEE2E2),
        border = Color(0xFFC4101A),
        foreground = Color(0xFF7F1D1D),
    )
    val Blue = StickerColorPair(
        background = Color(0xFFDBEAFE),
        border = Color(0xFF1D4ED8),
        foreground = Color(0xFF1E3A8A),
    )
    val Green = StickerColorPair(
        background = Color(0xFFDCFCE7),
        border = Color(0xFF15803D),
        foreground = Color(0xFF14532D),
    )
    val Amber = StickerColorPair(
        background = Color(0xFFFEF3C7),
        border = Color(0xFFB45309),
        foreground = Color(0xFF78350F),
    )
    val Sky = StickerColorPair(
        background = Color(0xFFE0F2FE),
        border = Color(0xFF0369A1),
        foreground = Color(0xFF0C4A6E),
    )
    val Purple = StickerColorPair(
        background = Color(0xFFEDE9FE),
        border = Color(0xFF6D28D9),
        foreground = Color(0xFF4C1D95),
    )
    val Pink = StickerColorPair(
        background = Color(0xFFFCE7F3),
        border = Color(0xFFBE185D),
        foreground = Color(0xFF831843),
    )
    val Slate = StickerColorPair(
        background = Color(0xFFF1F5F9),
        border = Color(0xFF334155),
        foreground = Color(0xFF0F172A),
    )

    val options: List<StickerPaletteOption> = listOf(
        StickerPaletteOption("red", "แดง", Red),
        StickerPaletteOption("blue", "น้ำเงิน", Blue),
        StickerPaletteOption("green", "เขียว", Green),
        StickerPaletteOption("amber", "อำพัน", Amber),
        StickerPaletteOption("sky", "ฟ้า", Sky),
        StickerPaletteOption("purple", "ม่วง", Purple),
        StickerPaletteOption("pink", "ชมพู", Pink),
        StickerPaletteOption("slate", "เทาเข้ม", Slate),
    )

    private val byKey: Map<String, StickerColorPair> = options.associate { it.key to it.colors }

    fun colorsForKey(colorKey: String): StickerColorPair = byKey[colorKey] ?: Slate
}

/** คลังไอคอนเวกเตอร์สำหรับสร้าง Custom Sticker (22 ไอคอน ครอบคลุมกลาง + ทุกหมวด) */
object CustomStickerIconRegistry {
    val selectableKeys: List<String> = listOf(
        "star",
        "heart",
        "home",
        "car",
        "flag",
        "calendar",
        "bookmark",
        "clock",
        "doctor",
        "medicine",
        "dentist",
        "exercise",
        "electric_bill",
        "water_bill",
        "general_bill",
        "income",
        "trash",
        "water_plants",
        "alms",
        "birthday",
        "parcel",
        "pet",
    )

    fun drawByKey(drawScope: DrawScope, iconKey: String, tint: Color) {
        with(drawScope) {
            when (iconKey) {
                "star" -> drawStar(tint)
                "heart" -> drawHeart(tint)
                "home" -> drawHome(tint)
                "car" -> drawCar(tint)
                "flag" -> drawFlag(tint)
                "calendar" -> drawCalendarIcon(tint)
                "bookmark" -> drawBookmark(tint)
                "clock" -> drawClock(tint)
                else -> {
                    val type = StickerType.fromId(iconKey)
                    if (type != null) {
                        drawStickerTypeIcon(type, tint)
                    } else {
                        drawStar(tint)
                    }
                }
            }
        }
    }
}

object StickerVisuals {
    fun colorsForColorKey(colorKey: String): StickerColorPair =
        StickerPalette.colorsForKey(colorKey)

    fun colorsFor(type: StickerType): StickerColorPair = when (type) {
        // สุขภาพ & ยา
        StickerType.DOCTOR -> StickerPalette.Red
        StickerType.MEDICINE -> StickerPalette.Blue
        StickerType.BLOOD_TEST -> StickerPalette.Red
        StickerType.VACCINE -> StickerPalette.Sky
        StickerType.DENTIST -> StickerPalette.Sky
        StickerType.PHYSIO -> StickerPalette.Green
        StickerType.PICKUP_MEDICINE -> StickerPalette.Blue
        StickerType.HEALTH_CHECK -> StickerPalette.Green
        StickerType.EXERCISE -> StickerPalette.Green

        // บิล & การเงิน
        StickerType.ELECTRIC_BILL -> StickerPalette.Amber
        StickerType.WATER_BILL -> StickerPalette.Sky
        StickerType.GENERAL_BILL -> StickerPalette.Purple
        StickerType.INTERNET_BILL -> StickerPalette.Blue
        StickerType.GAS_BILL -> StickerPalette.Red
        StickerType.RENT_FEE -> StickerPalette.Slate
        StickerType.CREDIT_BILL -> StickerPalette.Purple
        StickerType.INSURANCE_TAX -> StickerPalette.Slate
        StickerType.INCOME -> StickerPalette.Green
        StickerType.TRANSFER_SAVE -> StickerPalette.Blue

        // บ้าน & รถ
        StickerType.TRASH -> StickerPalette.Slate
        StickerType.HOME_REPAIR -> StickerPalette.Sky
        StickerType.WATER_PLANTS -> StickerPalette.Green
        StickerType.LAUNDRY -> StickerPalette.Blue
        StickerType.REFUEL -> StickerPalette.Amber
        StickerType.CAR_SERVICE -> StickerPalette.Slate

        // ทำบุญ & ครอบครัว
        StickerType.ALMS -> StickerPalette.Amber
        StickerType.BIRTHDAY -> StickerPalette.Pink
        StickerType.MERIT -> StickerPalette.Amber
        StickerType.PRAY -> StickerPalette.Amber
        StickerType.FAMILY_VISIT -> StickerPalette.Pink
        StickerType.ANNIVERSARY -> StickerPalette.Pink
        StickerType.TRAVEL -> StickerPalette.Sky
        StickerType.MEETING -> StickerPalette.Purple

        // อื่นๆ & สัตว์เลี้ยง
        StickerType.PARCEL -> StickerPalette.Amber
        StickerType.PET -> StickerPalette.Pink
        StickerType.IMPORTANT -> StickerPalette.Red

        // ช้อปปิ้ง & อาหาร
        StickerType.GROCERY_MARKET -> StickerPalette.Green
        StickerType.FLEA_MARKET -> StickerPalette.Amber
        StickerType.BUY_SUPPLIES -> StickerPalette.Blue
        StickerType.COOK_MEAL -> StickerPalette.Red
        StickerType.EAT_OUT -> StickerPalette.Pink
        StickerType.ORDER_WATER -> StickerPalette.Sky

        // สุขภาพ & ยา (+8)
        StickerType.EYE_EXAM -> StickerPalette.Sky
        StickerType.BLOOD_SUGAR -> StickerPalette.Amber
        StickerType.BLOOD_PRESSURE -> StickerPalette.Red
        StickerType.FASTING -> StickerPalette.Purple
        StickerType.THAI_MASSAGE -> StickerPalette.Green
        StickerType.WOUND_CARE -> StickerPalette.Red
        StickerType.BUY_MEDICINE -> StickerPalette.Blue
        StickerType.HAIRCUT -> StickerPalette.Slate

        // บิล & การเงิน (+8)
        StickerType.PHONE_BILL -> StickerPalette.Blue
        StickerType.COMMON_FEE -> StickerPalette.Slate
        StickerType.INSTALLMENT -> StickerPalette.Purple
        StickerType.PAY_TAX -> StickerPalette.Red
        StickerType.VEHICLE_REG -> StickerPalette.Sky
        StickerType.ELDERLY_ALLOWANCE -> StickerPalette.Green
        StickerType.PENSION -> StickerPalette.Green
        StickerType.GO_BANK -> StickerPalette.Blue

        // บ้าน & รถ (+8)
        StickerType.CLEAN_HOME -> StickerPalette.Sky
        StickerType.CHANGE_BEDDING -> StickerPalette.Purple
        StickerType.CHANGE_FILTER -> StickerPalette.Blue
        StickerType.GARDENING -> StickerPalette.Green
        StickerType.PEST_CONTROL -> StickerPalette.Amber
        StickerType.TECHNICIAN_REPAIR -> StickerPalette.Slate
        StickerType.CAR_WASH -> StickerPalette.Sky
        StickerType.REPLACE_GAS_TANK -> StickerPalette.Red

        // ทำบุญ & ครอบครัว (+11)
        StickerType.GO_TEMPLE -> StickerPalette.Amber
        StickerType.CANDLE_PROCESSION -> StickerPalette.Amber
        StickerType.VISIT_RELATIVES -> StickerPalette.Pink
        StickerType.ORDINATION -> StickerPalette.Amber
        StickerType.WEDDING -> StickerPalette.Pink
        StickerType.FUNERAL -> StickerPalette.Slate
        StickerType.PARTY_BANQUET -> StickerPalette.Purple
        StickerType.FAMILY_DINNER -> StickerPalette.Red
        StickerType.GRANDCHILD_PICKUP -> StickerPalette.Pink
        StickerType.VISIT_PATIENT -> StickerPalette.Green
        StickerType.AIRPORT -> StickerPalette.Sky

        // งาน & ประชุม (+11)
        StickerType.WORK -> StickerPalette.Slate
        StickerType.WFH -> StickerPalette.Blue
        StickerType.WORK_MEETING -> StickerPalette.Purple
        StickerType.CLIENT_VISIT -> StickerPalette.Blue
        StickerType.TRAINING -> StickerPalette.Sky
        StickerType.SITE_VISIT -> StickerPalette.Amber
        StickerType.SUBMIT_WORK -> StickerPalette.Green
        StickerType.EXAM -> StickerPalette.Red
        StickerType.DUTY_SHIFT -> StickerPalette.Slate
        StickerType.OVERTIME -> StickerPalette.Amber
        StickerType.DAY_OFF -> StickerPalette.Green

        // กีฬา & ออกกำลัง (+11)
        StickerType.RUNNING -> StickerPalette.Red
        StickerType.SWIMMING -> StickerPalette.Sky
        StickerType.FOOTBALL -> StickerPalette.Green
        StickerType.BADMINTON -> StickerPalette.Blue
        StickerType.CYCLING -> StickerPalette.Amber
        StickerType.WALKING -> StickerPalette.Green
        StickerType.YOGA -> StickerPalette.Purple
        StickerType.FITNESS -> StickerPalette.Slate
        StickerType.GOLF -> StickerPalette.Green
        StickerType.TAI_CHI -> StickerPalette.Amber
        StickerType.SPORTS_MATCH -> StickerPalette.Red

        // เรียนเสริม & งานอดิเรก (+12)
        StickerType.SINGING_CLASS -> StickerPalette.Pink
        StickerType.MUSIC_CLASS -> StickerPalette.Purple
        StickerType.TUTORING -> StickerPalette.Blue
        StickerType.LANGUAGE_CLASS -> StickerPalette.Sky
        StickerType.ART_CLASS -> StickerPalette.Pink
        StickerType.COOKING_CLASS -> StickerPalette.Amber
        StickerType.DANCE_CLASS -> StickerPalette.Red
        StickerType.MOVIE_CONCERT -> StickerPalette.Purple
        StickerType.READING -> StickerPalette.Blue
        StickerType.PHOTOGRAPHY -> StickerPalette.Slate
        StickerType.VOLUNTEER -> StickerPalette.Green
        StickerType.CLUB -> StickerPalette.Sky

        // อื่นๆ & สัตว์เลี้ยง (+6)
        StickerType.PET_VET -> StickerPalette.Red
        StickerType.PET_GROOM -> StickerPalette.Sky
        StickerType.PET_FOOD -> StickerPalette.Amber
        StickerType.SEND_PARCEL -> StickerPalette.Blue
        StickerType.RENEW_ID -> StickerPalette.Slate
        StickerType.UTILITY_OUTAGE -> StickerPalette.Amber
    }

    fun colorsFor(sticker: ResolvedSticker): StickerColorPair {
        val builtIn = sticker.type
        if (builtIn != null) return colorsFor(builtIn)
        return colorsForColorKey(sticker.colorKey ?: "slate")
    }

    fun recurrenceDisplayLabel(recurrence: StickerRecurrence): String = when (recurrence) {
        StickerRecurrence.NONE -> "เฉพาะวันนี้"
        StickerRecurrence.MONTHLY -> "ทุกเดือน"
        StickerRecurrence.YEARLY -> "ทุกปี"
    }

    fun recurrenceChipSuffix(recurrence: StickerRecurrence): String? = when (recurrence) {
        StickerRecurrence.NONE -> null
        StickerRecurrence.MONTHLY -> "ทุกเดือน"
        StickerRecurrence.YEARLY -> "ทุกปี"
    }
}

/**
 * ไอคอนเวกเตอร์สำหรับสติ๊กเกอร์มาตรฐาน (viewBox 24×24, ไม่ใช้รูปพระ/บุคคล)
 */
@Composable
fun StickerVectorIcon(
    type: StickerType,
    modifier: Modifier = Modifier,
    tint: Color = StickerVisuals.colorsFor(type).foreground,
    contentDescription: String? = null,
) {
    val semanticModifier = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        modifier
    }

    Canvas(modifier = semanticModifier.aspectRatio(1f)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        withTransform({ scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) }) {
            drawStickerTypeIcon(type, tint)
        }
    }
}

/** ไอคอนเวกเตอร์จาก `iconKey` (สำหรับ Custom Sticker และคลังเลือกไอคอน) */
@Composable
fun StickerVectorIcon(
    iconKey: String,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val semanticModifier = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        modifier
    }

    Canvas(modifier = semanticModifier.aspectRatio(1f)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        withTransform({ scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) }) {
            CustomStickerIconRegistry.drawByKey(this, iconKey, tint)
        }
    }
}

/** ไอคอนเวกเตอร์สำหรับ [ResolvedSticker] ทั้งชนิดมาตรฐานและสร้างเอง */
@Composable
fun StickerVectorIcon(
    sticker: ResolvedSticker,
    tint: Color = StickerVisuals.colorsFor(sticker).foreground,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val builtIn = sticker.type
    if (builtIn != null) {
        StickerVectorIcon(
            type = builtIn,
            tint = tint,
            modifier = modifier,
            contentDescription = contentDescription,
        )
    } else {
        StickerVectorIcon(
            iconKey = sticker.iconKey ?: "star",
            tint = tint,
            modifier = modifier,
            contentDescription = contentDescription,
        )
    }
}

/** ไอคอนกระดิ่งเวกเตอร์ขนาดเล็กสำหรับบอกสถานะเปิดเตือนบนชิปใน day-sheet */
@Composable
fun StickerBellIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        withTransform({ scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero) }) {
            val bellPath = Path().apply {
                moveTo(12f, 3f)
                cubicTo(8.2f, 3f, 6f, 5.8f, 6f, 9.8f)
                lineTo(6f, 14.5f)
                lineTo(4f, 17f)
                lineTo(20f, 17f)
                lineTo(18f, 14.5f)
                lineTo(18f, 9.8f)
                cubicTo(18f, 5.8f, 15.8f, 3f, 12f, 3f)
                close()
            }
            drawPath(path = bellPath, color = tint)
            drawArc(
                color = tint,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(9.5f, 17.5f),
                size = Size(5f, 4.4f),
            )
        }
    }
}

private fun DrawScope.drawStickerTypeIcon(type: StickerType, tint: Color) {
    when (type) {
        // สุขภาพ & ยา
        StickerType.DOCTOR -> drawDoctorCross(tint)
        StickerType.MEDICINE -> drawMedicineCapsule(tint)
        StickerType.BLOOD_TEST -> drawBloodTest(tint)
        StickerType.VACCINE -> drawVaccineSyringe(tint)
        StickerType.DENTIST -> drawTooth(tint)
        StickerType.PHYSIO -> drawPulseLine(tint)
        StickerType.PICKUP_MEDICINE -> drawMedBag(tint)
        StickerType.HEALTH_CHECK -> drawClipboardCheck(tint)
        StickerType.EXERCISE -> drawDumbbell(tint)

        // บิล & การเงิน
        StickerType.ELECTRIC_BILL -> drawElectricBolt(tint)
        StickerType.WATER_BILL -> drawWaterDrop(tint)
        StickerType.GENERAL_BILL -> drawReceiptBill(tint)
        StickerType.INTERNET_BILL -> drawWifiWave(tint)
        StickerType.GAS_BILL -> drawFlame(tint)
        StickerType.RENT_FEE -> drawHome(tint)
        StickerType.CREDIT_BILL -> drawCreditCard(tint)
        StickerType.INSURANCE_TAX -> drawShieldCheck(tint)
        StickerType.INCOME -> drawCoin(tint)
        StickerType.TRANSFER_SAVE -> drawTransferArrows(tint)

        // บ้าน & รถ
        StickerType.TRASH -> drawTrashBin(tint)
        StickerType.HOME_REPAIR -> drawWrench(tint)
        StickerType.WATER_PLANTS -> drawLeaf(tint)
        StickerType.LAUNDRY -> drawTShirt(tint)
        StickerType.REFUEL -> drawFuelPump(tint)
        StickerType.CAR_SERVICE -> drawCar(tint)

        // ทำบุญ & ครอบครัว
        StickerType.ALMS -> drawAlmsBowl(tint)
        StickerType.BIRTHDAY -> drawCake(tint)
        StickerType.MERIT -> drawLotusIcon(tint)
        StickerType.PRAY -> drawCandle(tint)
        StickerType.FAMILY_VISIT -> drawHeart(tint)
        StickerType.ANNIVERSARY -> drawGiftBox(tint)
        StickerType.TRAVEL -> drawCompass(tint)
        StickerType.MEETING -> drawCalendarIcon(tint)

        // อื่นๆ & สัตว์เลี้ยง
        StickerType.PARCEL -> drawParcelBox(tint)
        StickerType.PET -> drawPawPrint(tint)
        StickerType.IMPORTANT -> drawStar(tint)

        // ช้อปปิ้ง & อาหาร
        StickerType.GROCERY_MARKET -> drawShoppingBasket(tint)
        StickerType.FLEA_MARKET -> drawStoreTent(tint)
        StickerType.BUY_SUPPLIES -> drawShoppingBag(tint)
        StickerType.COOK_MEAL -> drawCookingPot(tint)
        StickerType.EAT_OUT -> drawUtensils(tint)
        StickerType.ORDER_WATER -> drawWaterBottle(tint)

        // สุขภาพ & ยา (+8)
        StickerType.EYE_EXAM -> drawEye(tint)
        StickerType.BLOOD_SUGAR -> drawWaterDrop(tint)
        StickerType.BLOOD_PRESSURE -> drawHeart(tint)
        StickerType.FASTING -> drawNoMealClock(tint)
        StickerType.THAI_MASSAGE -> drawLotusIcon(tint)
        StickerType.WOUND_CARE -> drawBandage(tint)
        StickerType.BUY_MEDICINE -> drawMedBag(tint)
        StickerType.HAIRCUT -> drawScissors(tint)

        // บิล & การเงิน (+8)
        StickerType.PHONE_BILL -> drawSmartphone(tint)
        StickerType.COMMON_FEE -> drawBuilding(tint)
        StickerType.INSTALLMENT -> drawCalendarIcon(tint)
        StickerType.PAY_TAX -> drawReceiptBill(tint)
        StickerType.VEHICLE_REG -> drawLicensePlate(tint)
        StickerType.ELDERLY_ALLOWANCE -> drawCoin(tint)
        StickerType.PENSION -> drawWallet(tint)
        StickerType.GO_BANK -> drawBankBuilding(tint)

        // บ้าน & รถ (+8)
        StickerType.CLEAN_HOME -> drawBroom(tint)
        StickerType.CHANGE_BEDDING -> drawBed(tint)
        StickerType.CHANGE_FILTER -> drawFilterDrop(tint)
        StickerType.GARDENING -> drawFlower(tint)
        StickerType.PEST_CONTROL -> drawSprayBottle(tint)
        StickerType.TECHNICIAN_REPAIR -> drawWrench(tint)
        StickerType.CAR_WASH -> drawCarWash(tint)
        StickerType.REPLACE_GAS_TANK -> drawGasTank(tint)

        // ทำบุญ & ครอบครัว (+11)
        StickerType.GO_TEMPLE -> drawTempleRoof(tint)
        StickerType.CANDLE_PROCESSION -> drawCandle(tint)
        StickerType.VISIT_RELATIVES -> drawHome(tint)
        StickerType.ORDINATION -> drawLotusIcon(tint)
        StickerType.WEDDING -> drawHeart(tint)
        StickerType.FUNERAL -> drawRibbon(tint)
        StickerType.PARTY_BANQUET -> drawGiftBox(tint)
        StickerType.FAMILY_DINNER -> drawUtensils(tint)
        StickerType.GRANDCHILD_PICKUP -> drawCar(tint)
        StickerType.VISIT_PATIENT -> drawFlower(tint)
        StickerType.AIRPORT -> drawAirplane(tint)

        // งาน & ประชุม (+11)
        StickerType.WORK -> drawBriefcase(tint)
        StickerType.WFH -> drawLaptop(tint)
        StickerType.WORK_MEETING -> drawClipboardCheck(tint)
        StickerType.CLIENT_VISIT -> drawBriefcase(tint)
        StickerType.TRAINING -> drawBookOpen(tint)
        StickerType.SITE_VISIT -> drawCompass(tint)
        StickerType.SUBMIT_WORK -> drawSendArrow(tint)
        StickerType.EXAM -> drawPencilNote(tint)
        StickerType.DUTY_SHIFT -> drawClock(tint)
        StickerType.OVERTIME -> drawMoonStar(tint)
        StickerType.DAY_OFF -> drawBookmark(tint)

        // กีฬา & ออกกำลัง (+11)
        StickerType.RUNNING -> drawShoe(tint)
        StickerType.SWIMMING -> drawWaveLines(tint)
        StickerType.FOOTBALL -> drawBall(tint)
        StickerType.BADMINTON -> drawRacket(tint)
        StickerType.CYCLING -> drawBike(tint)
        StickerType.WALKING -> drawFootsteps(tint)
        StickerType.YOGA -> drawLotusIcon(tint)
        StickerType.FITNESS -> drawDumbbell(tint)
        StickerType.GOLF -> drawFlag(tint)
        StickerType.TAI_CHI -> drawSunIcon(tint)
        StickerType.SPORTS_MATCH -> drawTrophy(tint)

        // เรียนเสริม & งานอดิเรก (+12)
        StickerType.SINGING_CLASS -> drawMicrophone(tint)
        StickerType.MUSIC_CLASS -> drawMusicNote(tint)
        StickerType.TUTORING -> drawBookOpen(tint)
        StickerType.LANGUAGE_CLASS -> drawChatBubble(tint)
        StickerType.ART_CLASS -> drawPalette(tint)
        StickerType.COOKING_CLASS -> drawCookingPot(tint)
        StickerType.DANCE_CLASS -> drawMusicNote(tint)
        StickerType.MOVIE_CONCERT -> drawFilmFrame(tint)
        StickerType.READING -> drawBookOpen(tint)
        StickerType.PHOTOGRAPHY -> drawCamera(tint)
        StickerType.VOLUNTEER -> drawHeart(tint)
        StickerType.CLUB -> drawStar(tint)

        // อื่นๆ & สัตว์เลี้ยง (+6)
        StickerType.PET_VET -> drawDoctorCross(tint)
        StickerType.PET_GROOM -> drawPawPrint(tint)
        StickerType.PET_FOOD -> drawFoodBowl(tint)
        StickerType.SEND_PARCEL -> drawSendArrow(tint)
        StickerType.RENEW_ID -> drawIdCard(tint)
        StickerType.UTILITY_OUTAGE -> drawWarningTriangle(tint)
    }
}

// --- Original 6 ---

private fun DrawScope.drawDoctorCross(tint: Color) {
    drawRoundRect(tint, Offset(9f, 2.5f), Size(6f, 19f), CornerRadius(1.8f, 1.8f))
    drawRoundRect(tint, Offset(2.5f, 9f), Size(19f, 6f), CornerRadius(1.8f, 1.8f))
}

private fun DrawScope.drawMedicineCapsule(tint: Color) {
    rotate(degrees = -45f, pivot = Offset(12f, 12f)) {
        val capsuleRect = Rect(3.5f, 7.6f, 20.5f, 16.4f)
        val radius = capsuleRect.height / 2f
        val capsulePath = Path().apply {
            addRoundRect(RoundRect(rect = capsuleRect, cornerRadius = CornerRadius(radius, radius)))
        }
        drawPath(path = capsulePath, color = CalendarColors.Paper)
        clipPath(capsulePath) {
            drawRect(tint, Offset(12f, capsuleRect.top - 1f), Size(10f, capsuleRect.height + 2f))
        }
        drawPath(capsulePath, tint, style = Stroke(2.0f, join = StrokeJoin.Round))
        drawLine(tint, Offset(12f, capsuleRect.top), Offset(12f, capsuleRect.bottom), strokeWidth = 1.8f)
    }
}

private fun DrawScope.drawAlmsBowl(tint: Color) {
    val lotusBud = Path().apply {
        moveTo(12f, 2.4f)
        cubicTo(9.8f, 4.8f, 9.8f, 7.6f, 12f, 9.2f)
        cubicTo(14.2f, 7.6f, 14.2f, 4.8f, 12f, 2.4f)
        close()
    }
    drawPath(lotusBud, tint)
    val bowlPath = Path().apply {
        moveTo(4.2f, 11.2f)
        lineTo(19.8f, 11.2f)
        cubicTo(20.6f, 15.8f, 17.5f, 19.2f, 12f, 19.2f)
        cubicTo(6.5f, 19.2f, 3.4f, 15.8f, 4.2f, 11.2f)
        close()
    }
    drawPath(bowlPath, tint)
    drawLine(CalendarColors.Paper, Offset(5.6f, 12.6f), Offset(18.4f, 12.6f), 1.4f, StrokeCap.Round)
    drawRoundRect(tint, Offset(7.2f, 19.8f), Size(9.6f, 2.2f), CornerRadius(1.1f, 1.1f))
}

private fun DrawScope.drawElectricBolt(tint: Color) {
    val bolt = Path().apply {
        moveTo(13.8f, 2.0f)
        lineTo(5.2f, 13.2f)
        lineTo(11.4f, 13.2f)
        lineTo(9.8f, 22.0f)
        lineTo(18.8f, 10.6f)
        lineTo(12.6f, 10.6f)
        close()
    }
    drawPath(bolt, tint)
    drawPath(bolt, tint, style = Stroke(1.0f, join = StrokeJoin.Round, cap = StrokeCap.Round))
}

private fun DrawScope.drawWaterDrop(tint: Color) {
    val drop = Path().apply {
        moveTo(12f, 2.4f)
        cubicTo(12f, 2.4f, 5.4f, 10.2f, 5.4f, 14.8f)
        cubicTo(5.4f, 18.6f, 8.3f, 21.6f, 12f, 21.6f)
        cubicTo(15.7f, 21.6f, 18.6f, 18.6f, 18.6f, 14.8f)
        cubicTo(18.6f, 10.2f, 12f, 2.4f, 12f, 2.4f)
        close()
    }
    drawPath(drop, tint)
    val highlight = Path().apply {
        moveTo(8.8f, 13.8f)
        cubicTo(8.6f, 16.0f, 9.8f, 17.8f, 11.6f, 18.4f)
    }
    drawPath(highlight, CalendarColors.Paper, style = Stroke(1.8f, cap = StrokeCap.Round))
}

private fun DrawScope.drawReceiptBill(tint: Color) {
    val sheet = Path().apply {
        moveTo(5f, 3f)
        lineTo(19f, 3f)
        lineTo(19f, 20.8f)
        lineTo(16.7f, 19.0f)
        lineTo(14.3f, 20.8f)
        lineTo(12.0f, 19.0f)
        lineTo(9.7f, 20.8f)
        lineTo(7.3f, 19.0f)
        lineTo(5f, 20.8f)
        close()
    }
    drawPath(sheet, CalendarColors.Paper)
    drawPath(sheet, tint, style = Stroke(2.0f, join = StrokeJoin.Round))
    drawLine(tint, Offset(8.2f, 7.6f), Offset(15.8f, 7.6f), 2.0f, StrokeCap.Round)
    drawLine(tint, Offset(8.2f, 11.6f), Offset(15.8f, 11.6f), 2.0f, StrokeCap.Round)
    drawLine(tint, Offset(8.2f, 15.6f), Offset(13.2f, 15.6f), 2.0f, StrokeCap.Round)
}

// --- Health & Medicine ---

private fun DrawScope.drawBloodTest(tint: Color) {
    drawWaterDrop(tint)
    drawLine(CalendarColors.Paper, Offset(12f, 12.2f), Offset(12f, 17.6f), 1.9f, StrokeCap.Round)
    drawLine(CalendarColors.Paper, Offset(9.3f, 14.9f), Offset(14.7f, 14.9f), 1.9f, StrokeCap.Round)
}

private fun DrawScope.drawVaccineSyringe(tint: Color) {
    rotate(degrees = -45f, pivot = Offset(12f, 12f)) {
        drawRoundRect(tint, Offset(6.5f, 9f), Size(10f, 6f), CornerRadius(1.2f, 1.2f), style = Stroke(2f))
        drawRect(tint, Offset(10.5f, 9.8f), Size(5.5f, 4.4f))
        drawLine(tint, Offset(16.5f, 12f), Offset(21.5f, 12f), 2f, StrokeCap.Round)
        drawLine(tint, Offset(3.5f, 12f), Offset(6.5f, 12f), 2f, StrokeCap.Round)
        drawLine(tint, Offset(3.5f, 8.8f), Offset(3.5f, 15.2f), 2.2f, StrokeCap.Round)
    }
}

private fun DrawScope.drawTooth(tint: Color) {
    val path = Path().apply {
        moveTo(7.5f, 4f)
        cubicTo(4.5f, 4f, 4f, 8f, 5.5f, 12.5f)
        lineTo(7.5f, 20f)
        cubicTo(8f, 21f, 9.5f, 20.5f, 10f, 18.5f)
        lineTo(11f, 14.5f)
        cubicTo(11.3f, 13.4f, 12.7f, 13.4f, 13f, 14.5f)
        lineTo(14f, 18.5f)
        cubicTo(14.5f, 20.5f, 16f, 21f, 16.5f, 20f)
        lineTo(18.5f, 12.5f)
        cubicTo(20f, 8f, 19.5f, 4f, 16.5f, 4f)
        cubicTo(14.2f, 4f, 13f, 5.4f, 12f, 5.4f)
        cubicTo(11f, 5.4f, 9.8f, 4f, 7.5f, 4f)
        close()
    }
    drawPath(path, CalendarColors.Paper)
    drawPath(path, tint, style = Stroke(2.1f, join = StrokeJoin.Round))
}

private fun DrawScope.drawPulseLine(tint: Color) {
    val p = Path().apply {
        moveTo(2.5f, 12.5f)
        lineTo(7f, 12.5f)
        lineTo(9.5f, 5.5f)
        lineTo(13.5f, 18.5f)
        lineTo(16.5f, 10f)
        lineTo(18f, 12.5f)
        lineTo(21.5f, 12.5f)
    }
    drawPath(p, tint, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawMedBag(tint: Color) {
    drawRoundRect(tint, Offset(3.5f, 7.5f), Size(17f, 13f), CornerRadius(2.4f, 2.4f))
    drawRoundRect(tint, Offset(8.5f, 4f), Size(7f, 4.5f), CornerRadius(1.5f, 1.5f), style = Stroke(2f))
    drawLine(CalendarColors.Paper, Offset(12f, 10.8f), Offset(12f, 17.2f), 2.2f, StrokeCap.Round)
    drawLine(CalendarColors.Paper, Offset(8.8f, 14f), Offset(15.2f, 14f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawClipboardCheck(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(5f, 4.5f), Size(14f, 16.5f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(5f, 4.5f), Size(14f, 16.5f), CornerRadius(2f, 2f), style = Stroke(2f))
    drawRoundRect(tint, Offset(8.5f, 2.5f), Size(7f, 3.8f), CornerRadius(1f, 1f))
    val check = Path().apply {
        moveTo(8.5f, 13.5f)
        lineTo(11f, 16f)
        lineTo(15.8f, 10.6f)
    }
    drawPath(check, tint, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawDumbbell(tint: Color) {
    drawLine(tint, Offset(5.5f, 12f), Offset(18.5f, 12f), 3f, StrokeCap.Round)
    drawRoundRect(tint, Offset(3f, 7f), Size(3.6f, 10f), CornerRadius(1.4f, 1.4f))
    drawRoundRect(tint, Offset(17.4f, 7f), Size(3.6f, 10f), CornerRadius(1.4f, 1.4f))
    drawRoundRect(tint, Offset(6.8f, 8.6f), Size(2.2f, 6.8f), CornerRadius(0.8f, 0.8f))
    drawRoundRect(tint, Offset(15f, 8.6f), Size(2.2f, 6.8f), CornerRadius(0.8f, 0.8f))
}

// --- Bills & Finance ---

private fun DrawScope.drawWifiWave(tint: Color) {
    drawArc(tint, 220f, 100f, false, Offset(2.5f, 5.5f), Size(19f, 19f), style = Stroke(2.2f, cap = StrokeCap.Round))
    drawArc(tint, 220f, 100f, false, Offset(6f, 9.5f), Size(12f, 12f), style = Stroke(2.2f, cap = StrokeCap.Round))
    drawCircle(tint, radius = 2.2f, center = Offset(12f, 18.2f))
}

private fun DrawScope.drawFlame(tint: Color) {
    val outer = Path().apply {
        moveTo(12f, 2.5f)
        cubicTo(16f, 7.2f, 18.8f, 10.5f, 18.8f, 14.5f)
        cubicTo(18.8f, 18.5f, 15.8f, 21.5f, 12f, 21.5f)
        cubicTo(8.2f, 21.5f, 5.2f, 18.5f, 5.2f, 14.5f)
        cubicTo(5.2f, 10.8f, 7.8f, 8f, 12f, 2.5f)
        close()
    }
    drawPath(outer, tint)
    val inner = Path().apply {
        moveTo(12f, 11.2f)
        cubicTo(14f, 13.4f, 14.8f, 15f, 14.8f, 16.5f)
        cubicTo(14.8f, 18.2f, 13.6f, 19.3f, 12f, 19.3f)
        cubicTo(10.4f, 19.3f, 9.2f, 18.2f, 9.2f, 16.5f)
        cubicTo(9.2f, 15f, 10f, 13.4f, 12f, 11.2f)
        close()
    }
    drawPath(inner, CalendarColors.Paper)
}

private fun DrawScope.drawCreditCard(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(2.5f, 5.5f), Size(19f, 13f), CornerRadius(2.2f, 2.2f))
    drawRoundRect(tint, Offset(2.5f, 5.5f), Size(19f, 13f), CornerRadius(2.2f, 2.2f), style = Stroke(2f))
    drawRect(tint, Offset(2.5f, 8.8f), Size(19f, 3f))
    drawLine(tint, Offset(6f, 14.8f), Offset(11.5f, 14.8f), 2f, StrokeCap.Round)
}

private fun DrawScope.drawShieldCheck(tint: Color) {
    val shield = Path().apply {
        moveTo(12f, 2.6f)
        lineTo(19.5f, 5.8f)
        lineTo(19.5f, 11.8f)
        cubicTo(19.5f, 16.8f, 16.2f, 19.8f, 12f, 21.4f)
        cubicTo(7.8f, 19.8f, 4.5f, 16.8f, 4.5f, 11.8f)
        lineTo(4.5f, 5.8f)
        close()
    }
    drawPath(shield, tint)
    val check = Path().apply {
        moveTo(8.6f, 12.2f)
        lineTo(11f, 14.6f)
        lineTo(15.6f, 9.8f)
    }
    drawPath(check, CalendarColors.Paper, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawCoin(tint: Color) {
    drawCircle(CalendarColors.Paper, radius = 8.8f, center = Offset(12f, 12f))
    drawCircle(tint, radius = 8.8f, center = Offset(12f, 12f), style = Stroke(2.2f))
    drawLine(tint, Offset(12f, 6.8f), Offset(12f, 17.2f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 9.5f), Offset(14.5f, 9.5f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 12f), Offset(14.5f, 12f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 14.5f), Offset(14.5f, 14.5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawTransferArrows(tint: Color) {
    val top = Path().apply {
        moveTo(4f, 8.5f)
        lineTo(19f, 8.5f)
        moveTo(15.5f, 5f)
        lineTo(19.5f, 8.5f)
        lineTo(15.5f, 12f)
    }
    val bottom = Path().apply {
        moveTo(20f, 15.5f)
        lineTo(5f, 15.5f)
        moveTo(8.5f, 12f)
        lineTo(4.5f, 15.5f)
        lineTo(8.5f, 19f)
    }
    drawPath(top, tint, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(bottom, tint, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// --- Home & Car ---

private fun DrawScope.drawTrashBin(tint: Color) {
    drawLine(tint, Offset(4.5f, 6.5f), Offset(19.5f, 6.5f), 2.2f, StrokeCap.Round)
    drawRoundRect(tint, Offset(9f, 3.5f), Size(6f, 2.5f), CornerRadius(1f, 1f))
    val bin = Path().apply {
        moveTo(6.2f, 7.5f)
        lineTo(7.4f, 20.4f)
        lineTo(16.6f, 20.4f)
        lineTo(17.8f, 7.5f)
        close()
    }
    drawPath(bin, CalendarColors.Paper)
    drawPath(bin, tint, style = Stroke(2f, join = StrokeJoin.Round))
    drawLine(tint, Offset(10.2f, 10.5f), Offset(10.6f, 17.5f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(13.8f, 10.5f), Offset(13.4f, 17.5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawWrench(tint: Color) {
    drawLine(tint, Offset(6f, 18.5f), Offset(14.5f, 10f), 4.2f, StrokeCap.Round)
    drawCircle(tint, radius = 4.6f, center = Offset(16.5f, 7.5f))
    drawCircle(CalendarColors.Paper, radius = 2.0f, center = Offset(18f, 6f))
}

private fun DrawScope.drawLeaf(tint: Color) {
    val leaf = Path().apply {
        moveTo(5f, 19f)
        cubicTo(5f, 10.5f, 11f, 4.5f, 19.5f, 4.5f)
        cubicTo(19.5f, 13f, 13.5f, 19f, 5f, 19f)
        close()
    }
    drawPath(leaf, tint)
    drawLine(CalendarColors.Paper, Offset(6.5f, 17.5f), Offset(15.5f, 8.5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawTShirt(tint: Color) {
    val shirt = Path().apply {
        moveTo(8f, 4f)
        lineTo(16f, 4f)
        lineTo(21f, 8f)
        lineTo(18.5f, 12f)
        lineTo(16.5f, 10.5f)
        lineTo(16.5f, 20f)
        lineTo(7.5f, 20f)
        lineTo(7.5f, 10.5f)
        lineTo(5.5f, 12f)
        lineTo(3f, 8f)
        close()
    }
    drawPath(shirt, tint)
    drawArc(CalendarColors.Paper, 0f, 180f, true, Offset(9.5f, 2.5f), Size(5f, 4.2f))
}

private fun DrawScope.drawFuelPump(tint: Color) {
    drawRoundRect(tint, Offset(4f, 4f), Size(11f, 16.5f), CornerRadius(1.8f, 1.8f))
    drawRect(CalendarColors.Paper, Offset(6f, 6.4f), Size(7f, 4.8f))
    val hose = Path().apply {
        moveTo(15f, 8.5f)
        lineTo(18.5f, 8.5f)
        lineTo(18.5f, 16.5f)
        cubicTo(18.5f, 18.2f, 20.5f, 18.2f, 20.5f, 16.5f)
        lineTo(20.5f, 11f)
    }
    drawPath(hose, tint, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// --- Merit & Family ---

private fun DrawScope.drawCake(tint: Color) {
    drawRoundRect(tint, Offset(4f, 11f), Size(16f, 9.5f), CornerRadius(2f, 2f))
    drawLine(CalendarColors.Paper, Offset(4.5f, 15.2f), Offset(19.5f, 15.2f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 6.5f), Offset(12f, 11f), 2.2f, StrokeCap.Round)
    drawCircle(tint, radius = 1.8f, center = Offset(12f, 4.5f))
}

private fun DrawScope.drawLotusIcon(tint: Color) {
    val center = Path().apply {
        moveTo(12f, 4f)
        cubicTo(9f, 8f, 9f, 13f, 12f, 17f)
        cubicTo(15f, 13f, 15f, 8f, 12f, 4f)
        close()
    }
    val left = Path().apply {
        moveTo(11f, 17f)
        cubicTo(6f, 16f, 3.5f, 12.5f, 4f, 8.5f)
        cubicTo(7.5f, 9.5f, 9.8f, 12.5f, 11f, 17f)
        close()
    }
    val right = Path().apply {
        moveTo(13f, 17f)
        cubicTo(18f, 16f, 20.5f, 12.5f, 20f, 8.5f)
        cubicTo(16.5f, 9.5f, 14.2f, 12.5f, 13f, 17f)
        close()
    }
    drawPath(left, tint)
    drawPath(right, tint)
    drawPath(center, tint)
    drawLine(tint, Offset(6f, 19.5f), Offset(18f, 19.5f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawCandle(tint: Color) {
    drawRoundRect(tint, Offset(9f, 10.5f), Size(6f, 10.5f), CornerRadius(1.2f, 1.2f))
    val flame = Path().apply {
        moveTo(12f, 3f)
        cubicTo(14.5f, 5.8f, 14.5f, 8.4f, 12f, 9.8f)
        cubicTo(9.5f, 8.4f, 9.5f, 5.8f, 12f, 3f)
        close()
    }
    drawPath(flame, tint)
}

private fun DrawScope.drawGiftBox(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(4f, 9.5f), Size(16f, 11f), CornerRadius(1.5f, 1.5f))
    drawRoundRect(tint, Offset(4f, 9.5f), Size(16f, 11f), CornerRadius(1.5f, 1.5f), style = Stroke(2f))
    drawRect(tint, Offset(3.2f, 6.5f), Size(17.6f, 3.6f))
    drawLine(tint, Offset(12f, 6.5f), Offset(12f, 20.5f), 2.2f)
}

private fun DrawScope.drawCompass(tint: Color) {
    drawCircle(CalendarColors.Paper, radius = 9f, center = Offset(12f, 12f))
    drawCircle(tint, radius = 9f, center = Offset(12f, 12f), style = Stroke(2.1f))
    val needle = Path().apply {
        moveTo(16f, 8f)
        lineTo(13.2f, 13.2f)
        lineTo(8f, 16f)
        lineTo(10.8f, 10.8f)
        close()
    }
    drawPath(needle, tint)
}

// --- Other & Pets ---

private fun DrawScope.drawParcelBox(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(3.5f, 6f), Size(17f, 14f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(3.5f, 6f), Size(17f, 14f), CornerRadius(2f, 2f), style = Stroke(2.1f))
    drawLine(tint, Offset(3.5f, 10.5f), Offset(20.5f, 10.5f), 2f)
    drawLine(tint, Offset(12f, 6f), Offset(12f, 14f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawPawPrint(tint: Color) {
    drawCircle(tint, radius = 2.2f, center = Offset(6.5f, 9.5f))
    drawCircle(tint, radius = 2.2f, center = Offset(10f, 6f))
    drawCircle(tint, radius = 2.2f, center = Offset(14f, 6f))
    drawCircle(tint, radius = 2.2f, center = Offset(17.5f, 9.5f))
    drawOval(tint, topLeft = Offset(7f, 11.2f), size = Size(10f, 8.2f))
}

// --- Neutral Custom Sticker Icons ---

private fun DrawScope.drawStar(tint: Color) {
    val p = Path().apply {
        moveTo(12f, 2.5f)
        lineTo(14.9f, 8.6f)
        lineTo(21.5f, 9.5f)
        lineTo(16.7f, 14.1f)
        lineTo(17.8f, 20.6f)
        lineTo(12f, 17.5f)
        lineTo(6.2f, 20.6f)
        lineTo(7.3f, 14.1f)
        lineTo(2.5f, 9.5f)
        lineTo(9.1f, 8.6f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawHeart(tint: Color) {
    val p = Path().apply {
        moveTo(12f, 20.4f)
        cubicTo(5.5f, 15.8f, 3f, 12.2f, 3f, 8.6f)
        cubicTo(3f, 5.5f, 5.4f, 3.6f, 8.1f, 3.6f)
        cubicTo(9.8f, 3.6f, 11.2f, 4.5f, 12f, 6f)
        cubicTo(12.8f, 4.5f, 14.2f, 3.6f, 15.9f, 3.6f)
        cubicTo(18.6f, 3.6f, 21f, 5.5f, 21f, 8.6f)
        cubicTo(21f, 12.2f, 18.5f, 15.8f, 12f, 20.4f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawHome(tint: Color) {
    val roof = Path().apply {
        moveTo(12f, 3.2f)
        lineTo(2.8f, 11f)
        lineTo(5.2f, 11f)
        lineTo(5.2f, 20.2f)
        lineTo(18.8f, 20.2f)
        lineTo(18.8f, 11f)
        lineTo(21.2f, 11f)
        close()
    }
    drawPath(roof, tint)
    drawRect(CalendarColors.Paper, Offset(9.8f, 13.6f), Size(4.4f, 6.6f))
}

private fun DrawScope.drawCar(tint: Color) {
    val body = Path().apply {
        moveTo(4f, 13.5f)
        lineTo(6.5f, 7.5f)
        lineTo(17.5f, 7.5f)
        lineTo(20f, 13.5f)
        lineTo(21f, 14f)
        lineTo(21f, 18.2f)
        lineTo(3f, 18.2f)
        lineTo(3f, 14f)
        close()
    }
    drawPath(body, tint)
    drawRect(CalendarColors.Paper, Offset(7.2f, 9.2f), Size(9.6f, 3.4f))
    drawCircle(CalendarColors.Paper, radius = 2f, center = Offset(7.5f, 18.2f))
    drawCircle(CalendarColors.Paper, radius = 2f, center = Offset(16.5f, 18.2f))
}

private fun DrawScope.drawFlag(tint: Color) {
    drawLine(tint, Offset(6f, 3.5f), Offset(6f, 21f), 2.4f, StrokeCap.Round)
    val banner = Path().apply {
        moveTo(6f, 4.5f)
        lineTo(19f, 4.5f)
        lineTo(15.8f, 9f)
        lineTo(19f, 13.5f)
        lineTo(6f, 13.5f)
        close()
    }
    drawPath(banner, tint)
}

private fun DrawScope.drawCalendarIcon(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(3.5f, 5.5f), Size(17f, 15f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(3.5f, 5.5f), Size(17f, 15f), CornerRadius(2f, 2f), style = Stroke(2f))
    drawRect(tint, Offset(3.5f, 5.5f), Size(17f, 4.5f))
    drawLine(tint, Offset(8f, 3f), Offset(8f, 6.5f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(16f, 3f), Offset(16f, 6.5f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawBookmark(tint: Color) {
    val p = Path().apply {
        moveTo(6f, 3.5f)
        lineTo(18f, 3.5f)
        lineTo(18f, 20.5f)
        lineTo(12f, 16f)
        lineTo(6f, 20.5f)
        close()
    }
    drawPath(p, tint)
}

private fun DrawScope.drawClock(tint: Color) {
    drawCircle(CalendarColors.Paper, radius = 9f, center = Offset(12f, 12f))
    drawCircle(tint, radius = 9f, center = Offset(12f, 12f), style = Stroke(2.2f))
    drawLine(tint, Offset(12f, 12f), Offset(12f, 7f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 12f), Offset(16f, 13.5f), 2.2f, StrokeCap.Round)
}

// --- Story 23 additional vector icons (24x24, no human/monk figures) ---

private fun DrawScope.drawShoppingBasket(tint: Color) {
    val body = Path().apply {
        moveTo(3.5f, 10f)
        lineTo(20.5f, 10f)
        lineTo(18.5f, 19.8f)
        lineTo(5.5f, 19.8f)
        close()
    }
    drawPath(body, CalendarColors.Paper)
    drawPath(body, tint, style = Stroke(2f, join = StrokeJoin.Round))
    drawLine(tint, Offset(7.5f, 10f), Offset(10f, 4.5f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(16.5f, 10f), Offset(14f, 4.5f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 13f), Offset(9.5f, 17f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(14.5f, 13f), Offset(14.5f, 17f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawStoreTent(tint: Color) {
    val roof = Path().apply {
        moveTo(3f, 9.5f)
        lineTo(5.2f, 4f)
        lineTo(18.8f, 4f)
        lineTo(21f, 9.5f)
        close()
    }
    drawPath(roof, tint)
    drawRoundRect(CalendarColors.Paper, Offset(5f, 9.5f), Size(14f, 10.5f), CornerRadius(1f, 1f))
    drawRoundRect(tint, Offset(5f, 9.5f), Size(14f, 10.5f), CornerRadius(1f, 1f), style = Stroke(2f))
    drawRect(tint, Offset(9.5f, 13.5f), Size(5f, 6.5f))
}

private fun DrawScope.drawShoppingBag(tint: Color) {
    drawRoundRect(tint, Offset(5f, 8f), Size(14f, 12.5f), CornerRadius(2f, 2f))
    drawArc(tint, 180f, 180f, false, Offset(8.2f, 3.8f), Size(7.6f, 8.4f), style = Stroke(2.2f, cap = StrokeCap.Round))
    drawLine(CalendarColors.Paper, Offset(8f, 11.5f), Offset(16f, 11.5f), 1.6f, StrokeCap.Round)
}

private fun DrawScope.drawCookingPot(tint: Color) {
    drawLine(tint, Offset(7f, 6.5f), Offset(17f, 6.5f), 2.4f, StrokeCap.Round)
    drawLine(tint, Offset(10.5f, 4.2f), Offset(13.5f, 4.2f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(2.8f, 10f), Offset(5f, 10f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(19f, 10f), Offset(21.2f, 10f), 2.2f, StrokeCap.Round)
    drawRoundRect(tint, Offset(5f, 8.5f), Size(14f, 11f), CornerRadius(3f, 3f))
}

private fun DrawScope.drawUtensils(tint: Color) {
    drawLine(tint, Offset(7.5f, 3.5f), Offset(7.5f, 20.5f), 2.1f, StrokeCap.Round)
    drawLine(tint, Offset(5.2f, 3.5f), Offset(5.2f, 9.2f), 1.6f, StrokeCap.Round)
    drawLine(tint, Offset(9.8f, 3.5f), Offset(9.8f, 9.2f), 1.6f, StrokeCap.Round)
    drawLine(tint, Offset(5.2f, 9.2f), Offset(9.8f, 9.2f), 1.6f, StrokeCap.Round)
    drawOval(tint, topLeft = Offset(14f, 3.5f), size = Size(5.2f, 7.2f))
    drawLine(tint, Offset(16.6f, 10f), Offset(16.6f, 20.5f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawWaterBottle(tint: Color) {
    drawRoundRect(tint, Offset(9.2f, 2.5f), Size(5.6f, 2.8f), CornerRadius(1f, 1f))
    drawRoundRect(CalendarColors.Paper, Offset(7.2f, 6.2f), Size(9.6f, 14.8f), CornerRadius(2.4f, 2.4f))
    drawRoundRect(tint, Offset(7.2f, 6.2f), Size(9.6f, 14.8f), CornerRadius(2.4f, 2.4f), style = Stroke(2f))
    drawRect(tint, Offset(7.2f, 11.5f), Size(9.6f, 5.2f))
}

private fun DrawScope.drawEye(tint: Color) {
    val eye = Path().apply {
        moveTo(2.5f, 12f)
        cubicTo(6.2f, 6.2f, 17.8f, 6.2f, 21.5f, 12f)
        cubicTo(17.8f, 17.8f, 6.2f, 17.8f, 2.5f, 12f)
        close()
    }
    drawPath(eye, CalendarColors.Paper)
    drawPath(eye, tint, style = Stroke(2.1f, join = StrokeJoin.Round))
    drawCircle(tint, radius = 3.4f, center = Offset(12f, 12f))
}

private fun DrawScope.drawNoMealClock(tint: Color) {
    drawClock(tint)
    drawLine(tint, Offset(4.5f, 4.5f), Offset(19.5f, 19.5f), 2.3f, StrokeCap.Round)
}

private fun DrawScope.drawBandage(tint: Color) {
    rotate(degrees = -45f, pivot = Offset(12f, 12f)) {
        drawRoundRect(CalendarColors.Paper, Offset(3.5f, 8.2f), Size(17f, 7.6f), CornerRadius(3.8f, 3.8f))
        drawRoundRect(tint, Offset(3.5f, 8.2f), Size(17f, 7.6f), CornerRadius(3.8f, 3.8f), style = Stroke(2f))
        drawRect(tint, Offset(9.2f, 8.2f), Size(5.6f, 7.6f))
    }
}

private fun DrawScope.drawScissors(tint: Color) {
    drawCircle(tint, radius = 3f, center = Offset(6.5f, 7f), style = Stroke(2f))
    drawCircle(tint, radius = 3f, center = Offset(6.5f, 17f), style = Stroke(2f))
    drawLine(tint, Offset(9f, 8.5f), Offset(20f, 17.5f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(9f, 15.5f), Offset(20f, 6.5f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawSmartphone(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(6.5f, 2.5f), Size(11f, 19f), CornerRadius(2.4f, 2.4f))
    drawRoundRect(tint, Offset(6.5f, 2.5f), Size(11f, 19f), CornerRadius(2.4f, 2.4f), style = Stroke(2.1f))
    drawLine(tint, Offset(10f, 18.2f), Offset(14f, 18.2f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 5.5f), Offset(14.5f, 5.5f), 1.6f, StrokeCap.Round)
}

private fun DrawScope.drawBuilding(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(5f, 3.5f), Size(14f, 17.5f), CornerRadius(1.2f, 1.2f))
    drawRoundRect(tint, Offset(5f, 3.5f), Size(14f, 17.5f), CornerRadius(1.2f, 1.2f), style = Stroke(2f))
    drawRect(tint, Offset(8f, 7f), Size(2.6f, 2.6f))
    drawRect(tint, Offset(13.4f, 7f), Size(2.6f, 2.6f))
    drawRect(tint, Offset(8f, 11.6f), Size(2.6f, 2.6f))
    drawRect(tint, Offset(13.4f, 11.6f), Size(2.6f, 2.6f))
    drawRect(tint, Offset(10.5f, 16f), Size(3f, 5f))
}

private fun DrawScope.drawLicensePlate(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(2.5f, 6.5f), Size(19f, 11f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(2.5f, 6.5f), Size(19f, 11f), CornerRadius(2f, 2f), style = Stroke(2f))
    drawLine(tint, Offset(6f, 11f), Offset(18f, 11f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(8f, 14.5f), Offset(16f, 14.5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawWallet(tint: Color) {
    drawRoundRect(tint, Offset(3f, 6f), Size(18f, 13f), CornerRadius(2.4f, 2.4f))
    drawRoundRect(CalendarColors.Paper, Offset(13.8f, 10.2f), Size(7.2f, 4.6f), CornerRadius(1.6f, 1.6f))
    drawCircle(tint, radius = 1.4f, center = Offset(16.4f, 12.5f))
}

private fun DrawScope.drawBankBuilding(tint: Color) {
    val roof = Path().apply {
        moveTo(12f, 3f)
        lineTo(3f, 8.2f)
        lineTo(21f, 8.2f)
        close()
    }
    drawPath(roof, tint)
    drawLine(tint, Offset(6.2f, 9.8f), Offset(6.2f, 17.6f), 2.3f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 9.8f), Offset(12f, 17.6f), 2.3f, StrokeCap.Round)
    drawLine(tint, Offset(17.8f, 9.8f), Offset(17.8f, 17.6f), 2.3f, StrokeCap.Round)
    drawLine(tint, Offset(3.5f, 19.6f), Offset(20.5f, 19.6f), 2.6f, StrokeCap.Round)
}

private fun DrawScope.drawBroom(tint: Color) {
    drawLine(tint, Offset(16.5f, 3.2f), Offset(9.5f, 13.8f), 2.4f, StrokeCap.Round)
    val head = Path().apply {
        moveTo(5.8f, 12.6f)
        lineTo(12.2f, 16.4f)
        lineTo(9.2f, 21f)
        lineTo(3f, 17.8f)
        close()
    }
    drawPath(head, tint)
}

private fun DrawScope.drawBed(tint: Color) {
    drawLine(tint, Offset(3f, 7f), Offset(3f, 19.5f), 2.3f, StrokeCap.Round)
    drawLine(tint, Offset(21f, 11.5f), Offset(21f, 19.5f), 2.3f, StrokeCap.Round)
    drawLine(tint, Offset(3f, 15.5f), Offset(21f, 15.5f), 2.3f, StrokeCap.Round)
    drawRoundRect(tint, Offset(4.8f, 9.5f), Size(5f, 4.2f), CornerRadius(1.4f, 1.4f))
    drawRoundRect(tint, Offset(10.8f, 10.5f), Size(9.2f, 3.6f), CornerRadius(1.2f, 1.2f))
}

private fun DrawScope.drawFilterDrop(tint: Color) {
    val funnel = Path().apply {
        moveTo(3.5f, 4.5f)
        lineTo(20.5f, 4.5f)
        lineTo(14f, 12.5f)
        lineTo(14f, 20f)
        lineTo(10f, 18.2f)
        lineTo(10f, 12.5f)
        close()
    }
    drawPath(funnel, tint)
}

private fun DrawScope.drawFlower(tint: Color) {
    drawCircle(tint, radius = 3f, center = Offset(12f, 6.2f))
    drawCircle(tint, radius = 3f, center = Offset(7.5f, 10f))
    drawCircle(tint, radius = 3f, center = Offset(16.5f, 10f))
    drawCircle(tint, radius = 3f, center = Offset(9.2f, 14.5f))
    drawCircle(tint, radius = 3f, center = Offset(14.8f, 14.5f))
    drawCircle(CalendarColors.Paper, radius = 2.4f, center = Offset(12f, 11f))
    drawLine(tint, Offset(12f, 15f), Offset(12f, 21f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawSprayBottle(tint: Color) {
    drawRoundRect(tint, Offset(6.5f, 9.5f), Size(9.5f, 11f), CornerRadius(2.4f, 2.4f))
    drawLine(tint, Offset(9.5f, 6f), Offset(14.5f, 6f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(11.2f, 6f), Offset(11.2f, 9.5f), 2.2f, StrokeCap.Round)
    drawCircle(tint, radius = 1.2f, center = Offset(18.5f, 6f))
    drawCircle(tint, radius = 1.2f, center = Offset(19.8f, 9.2f))
}

private fun DrawScope.drawCarWash(tint: Color) {
    drawCar(tint)
    drawCircle(tint, radius = 1.6f, center = Offset(7f, 4.5f))
    drawCircle(tint, radius = 1.4f, center = Offset(12f, 3.6f))
    drawCircle(tint, radius = 1.6f, center = Offset(17f, 4.5f))
}

private fun DrawScope.drawGasTank(tint: Color) {
    drawLine(tint, Offset(9f, 3.5f), Offset(15f, 3.5f), 2.4f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 3.5f), Offset(12f, 6.2f), 2.2f, StrokeCap.Round)
    drawRoundRect(tint, Offset(6.2f, 6.2f), Size(11.6f, 14.5f), CornerRadius(4.2f, 4.2f))
    drawLine(CalendarColors.Paper, Offset(6.5f, 13.5f), Offset(17.5f, 13.5f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawTempleRoof(tint: Color) {
    val spire = Path().apply {
        moveTo(12f, 2.2f)
        lineTo(8.5f, 8f)
        lineTo(15.5f, 8f)
        close()
    }
    val roof = Path().apply {
        moveTo(12f, 6.8f)
        lineTo(3.5f, 12.2f)
        lineTo(20.5f, 12.2f)
        close()
    }
    drawPath(spire, tint)
    drawPath(roof, tint)
    drawRect(tint, Offset(6f, 12.2f), Size(12f, 8.2f))
    drawRect(CalendarColors.Paper, Offset(10f, 14.6f), Size(4f, 5.8f))
}

private fun DrawScope.drawRibbon(tint: Color) {
    drawCircle(tint, radius = 4.6f, center = Offset(12f, 8.2f), style = Stroke(2.4f))
    drawLine(tint, Offset(10.2f, 12.2f), Offset(7f, 20.6f), 2.8f, StrokeCap.Round)
    drawLine(tint, Offset(13.8f, 12.2f), Offset(17f, 20.6f), 2.8f, StrokeCap.Round)
}

private fun DrawScope.drawAirplane(tint: Color) {
    val plane = Path().apply {
        moveTo(12f, 2.5f)
        lineTo(14f, 9f)
        lineTo(21f, 13.2f)
        lineTo(21f, 15.6f)
        lineTo(14f, 13.2f)
        lineTo(14f, 18.2f)
        lineTo(16.8f, 20.2f)
        lineTo(16.8f, 21.6f)
        lineTo(12f, 20.4f)
        lineTo(7.2f, 21.6f)
        lineTo(7.2f, 20.2f)
        lineTo(10f, 18.2f)
        lineTo(10f, 13.2f)
        lineTo(3f, 15.6f)
        lineTo(3f, 13.2f)
        lineTo(10f, 9f)
        close()
    }
    drawPath(plane, tint)
}

private fun DrawScope.drawBriefcase(tint: Color) {
    drawRoundRect(tint, Offset(3.5f, 7.5f), Size(17f, 12.5f), CornerRadius(2.2f, 2.2f))
    drawRoundRect(tint, Offset(8.5f, 4f), Size(7f, 4f), CornerRadius(1.2f, 1.2f), style = Stroke(2f))
    drawLine(CalendarColors.Paper, Offset(3.5f, 12.2f), Offset(20.5f, 12.2f), 1.6f)
    drawRect(CalendarColors.Paper, Offset(10.6f, 10.6f), Size(2.8f, 3.2f))
}

private fun DrawScope.drawLaptop(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(4.5f, 5.5f), Size(15f, 10.5f), CornerRadius(1.8f, 1.8f))
    drawRoundRect(tint, Offset(4.5f, 5.5f), Size(15f, 10.5f), CornerRadius(1.8f, 1.8f), style = Stroke(2f))
    drawLine(tint, Offset(2.5f, 18.2f), Offset(21.5f, 18.2f), 2.8f, StrokeCap.Round)
}

private fun DrawScope.drawBookOpen(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(3.2f, 5f), Size(8.8f, 14f), CornerRadius(1.6f, 1.6f))
    drawRoundRect(CalendarColors.Paper, Offset(12f, 5f), Size(8.8f, 14f), CornerRadius(1.6f, 1.6f))
    drawRoundRect(tint, Offset(3.2f, 5f), Size(8.8f, 14f), CornerRadius(1.6f, 1.6f), style = Stroke(2f))
    drawRoundRect(tint, Offset(12f, 5f), Size(8.8f, 14f), CornerRadius(1.6f, 1.6f), style = Stroke(2f))
    drawLine(tint, Offset(5.5f, 9.5f), Offset(9.5f, 9.5f), 1.6f, StrokeCap.Round)
    drawLine(tint, Offset(14.5f, 9.5f), Offset(18.5f, 9.5f), 1.6f, StrokeCap.Round)
}

private fun DrawScope.drawSendArrow(tint: Color) {
    val arrow = Path().apply {
        moveTo(21f, 3.5f)
        lineTo(3f, 10.6f)
        lineTo(10.5f, 13.5f)
        lineTo(13.4f, 21f)
        close()
    }
    drawPath(arrow, tint)
    drawLine(CalendarColors.Paper, Offset(10.5f, 13.5f), Offset(19f, 5.2f), 1.6f, StrokeCap.Round)
}

private fun DrawScope.drawPencilNote(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(4f, 4f), Size(13f, 16f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(4f, 4f), Size(13f, 16f), CornerRadius(2f, 2f), style = Stroke(2f))
    drawLine(tint, Offset(7f, 8.5f), Offset(14f, 8.5f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(7f, 12.5f), Offset(12f, 12.5f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(13.5f, 18f), Offset(20.5f, 11f), 2.8f, StrokeCap.Round)
}

private fun DrawScope.drawMoonStar(tint: Color) {
    drawCircle(tint, radius = 7.8f, center = Offset(11.5f, 12.5f))
    drawCircle(CalendarColors.Paper, radius = 6.2f, center = Offset(14.8f, 9.8f))
    drawCircle(tint, radius = 1.8f, center = Offset(18.2f, 5.5f))
}

private fun DrawScope.drawShoe(tint: Color) {
    val shoe = Path().apply {
        moveTo(3f, 15.5f)
        lineTo(7.5f, 9.5f)
        lineTo(12f, 12.5f)
        lineTo(18.5f, 13f)
        cubicTo(20.5f, 13f, 21f, 15f, 20.5f, 16.8f)
        lineTo(3f, 16.8f)
        close()
    }
    drawPath(shoe, tint)
    drawLine(tint, Offset(3f, 19f), Offset(21f, 19f), 2f, StrokeCap.Round)
}

private fun DrawScope.drawWaveLines(tint: Color) {
    val w1 = Path().apply {
        moveTo(3f, 8.5f)
        cubicTo(6.5f, 5.5f, 9.5f, 11.5f, 13f, 8.5f)
        cubicTo(16.5f, 5.5f, 18.5f, 10.5f, 21f, 8.5f)
    }
    val w2 = Path().apply {
        moveTo(3f, 15.5f)
        cubicTo(6.5f, 12.5f, 9.5f, 18.5f, 13f, 15.5f)
        cubicTo(16.5f, 12.5f, 18.5f, 17.5f, 21f, 15.5f)
    }
    drawPath(w1, tint, style = Stroke(2.4f, cap = StrokeCap.Round))
    drawPath(w2, tint, style = Stroke(2.4f, cap = StrokeCap.Round))
}

private fun DrawScope.drawBall(tint: Color) {
    drawCircle(CalendarColors.Paper, radius = 9f, center = Offset(12f, 12f))
    drawCircle(tint, radius = 9f, center = Offset(12f, 12f), style = Stroke(2.2f))
    drawCircle(tint, radius = 3.2f, center = Offset(12f, 12f))
    drawLine(tint, Offset(12f, 3f), Offset(12f, 8.8f), 1.8f)
    drawLine(tint, Offset(4.5f, 16.5f), Offset(9.2f, 13.5f), 1.8f)
    drawLine(tint, Offset(19.5f, 16.5f), Offset(14.8f, 13.5f), 1.8f)
}

private fun DrawScope.drawRacket(tint: Color) {
    drawOval(tint, topLeft = Offset(7.5f, 3f), size = Size(10f, 11.5f), style = Stroke(2.2f))
    drawLine(tint, Offset(10f, 13.8f), Offset(5.2f, 20.4f), 2.8f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 8.5f), Offset(15.5f, 8.5f), 1.5f)
    drawLine(tint, Offset(12.5f, 4.5f), Offset(12.5f, 12.5f), 1.5f)
}

private fun DrawScope.drawBike(tint: Color) {
    drawCircle(tint, radius = 4f, center = Offset(6.5f, 16f), style = Stroke(2f))
    drawCircle(tint, radius = 4f, center = Offset(17.5f, 16f), style = Stroke(2f))
    drawLine(tint, Offset(6.5f, 16f), Offset(11f, 9.5f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(11f, 9.5f), Offset(17.5f, 16f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(11f, 9.5f), Offset(14.5f, 9.5f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(14.5f, 7f), Offset(17.5f, 16f), 2f, StrokeCap.Round)
}

private fun DrawScope.drawFootsteps(tint: Color) {
    drawOval(tint, topLeft = Offset(5.5f, 4.5f), size = Size(5f, 8f))
    drawCircle(tint, radius = 2f, center = Offset(8f, 15.2f))
    drawOval(tint, topLeft = Offset(13.5f, 9f), size = Size(5f, 8f))
    drawCircle(tint, radius = 2f, center = Offset(16f, 19.6f))
}

private fun DrawScope.drawSunIcon(tint: Color) {
    drawCircle(tint, radius = 4.8f, center = Offset(12f, 12f))
    drawLine(tint, Offset(12f, 2.5f), Offset(12f, 5.2f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 18.8f), Offset(12f, 21.5f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(2.5f, 12f), Offset(5.2f, 12f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(18.8f, 12f), Offset(21.5f, 12f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(5.2f, 5.2f), Offset(7.2f, 7.2f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(16.8f, 16.8f), Offset(18.8f, 18.8f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(18.8f, 5.2f), Offset(16.8f, 7.2f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(7.2f, 16.8f), Offset(5.2f, 18.8f), 2f, StrokeCap.Round)
}

private fun DrawScope.drawTrophy(tint: Color) {
    drawRoundRect(tint, Offset(7f, 4f), Size(10f, 9.5f), CornerRadius(3f, 3f))
    drawArc(tint, 90f, 180f, false, Offset(3.5f, 5.2f), Size(4.5f, 5.5f), style = Stroke(2f))
    drawArc(tint, -90f, 180f, false, Offset(16f, 5.2f), Size(4.5f, 5.5f), style = Stroke(2f))
    drawLine(tint, Offset(12f, 13.5f), Offset(12f, 18.2f), 2.6f)
    drawLine(tint, Offset(7.5f, 19.6f), Offset(16.5f, 19.6f), 2.6f, StrokeCap.Round)
}

private fun DrawScope.drawMicrophone(tint: Color) {
    drawRoundRect(tint, Offset(9f, 3f), Size(6f, 10.5f), CornerRadius(3f, 3f))
    drawArc(tint, 0f, 180f, false, Offset(6.2f, 7.5f), Size(11.6f, 9.2f), style = Stroke(2.2f, cap = StrokeCap.Round))
    drawLine(tint, Offset(12f, 16.7f), Offset(12f, 20.5f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(8.5f, 20.5f), Offset(15.5f, 20.5f), 2.2f, StrokeCap.Round)
}

private fun DrawScope.drawMusicNote(tint: Color) {
    drawLine(tint, Offset(9.5f, 5f), Offset(9.5f, 17f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(18.5f, 4f), Offset(18.5f, 15.5f), 2.2f, StrokeCap.Round)
    drawLine(tint, Offset(9.5f, 5f), Offset(18.5f, 4f), 2.6f, StrokeCap.Round)
    drawCircle(tint, radius = 2.8f, center = Offset(7.2f, 17.6f))
    drawCircle(tint, radius = 2.8f, center = Offset(16.2f, 16.1f))
}

private fun DrawScope.drawChatBubble(tint: Color) {
    val bubble = Path().apply {
        addRoundRect(RoundRect(rect = Rect(3f, 4f, 21f, 16f), cornerRadius = CornerRadius(3f, 3f)))
        moveTo(7.5f, 16f)
        lineTo(6f, 20.5f)
        lineTo(12f, 16f)
        close()
    }
    drawPath(bubble, CalendarColors.Paper)
    drawPath(bubble, tint, style = Stroke(2f, join = StrokeJoin.Round))
    drawLine(tint, Offset(7f, 8.8f), Offset(17f, 8.8f), 1.8f, StrokeCap.Round)
    drawLine(tint, Offset(7f, 12.2f), Offset(13.5f, 12.2f), 1.8f, StrokeCap.Round)
}

private fun DrawScope.drawPalette(tint: Color) {
    drawCircle(CalendarColors.Paper, radius = 8.8f, center = Offset(12f, 12f))
    drawCircle(tint, radius = 8.8f, center = Offset(12f, 12f), style = Stroke(2.2f))
    drawCircle(tint, radius = 1.6f, center = Offset(8.5f, 9f))
    drawCircle(tint, radius = 1.6f, center = Offset(13f, 7.5f))
    drawCircle(tint, radius = 1.6f, center = Offset(16.5f, 10.5f))
    drawCircle(tint, radius = 1.6f, center = Offset(9f, 14f))
}

private fun DrawScope.drawFilmFrame(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(3f, 5f), Size(18f, 14f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(3f, 5f), Size(18f, 14f), CornerRadius(2f, 2f), style = Stroke(2f))
    val play = Path().apply {
        moveTo(10f, 8.6f)
        lineTo(16.2f, 12f)
        lineTo(10f, 15.4f)
        close()
    }
    drawPath(play, tint)
}

private fun DrawScope.drawCamera(tint: Color) {
    drawRoundRect(tint, Offset(3f, 7f), Size(18f, 12.5f), CornerRadius(2.4f, 2.4f))
    drawRoundRect(tint, Offset(8f, 4.5f), Size(8f, 3f), CornerRadius(1f, 1f))
    drawCircle(CalendarColors.Paper, radius = 4.2f, center = Offset(12f, 13.2f))
    drawCircle(tint, radius = 2.2f, center = Offset(12f, 13.2f))
}

private fun DrawScope.drawFoodBowl(tint: Color) {
    val bowl = Path().apply {
        moveTo(4f, 11.5f)
        lineTo(20f, 11.5f)
        lineTo(18f, 19.5f)
        lineTo(6f, 19.5f)
        close()
    }
    drawPath(bowl, tint)
    drawCircle(tint, radius = 1.7f, center = Offset(8.5f, 8.2f))
    drawCircle(tint, radius = 1.7f, center = Offset(12f, 6.8f))
    drawCircle(tint, radius = 1.7f, center = Offset(15.5f, 8.2f))
}

private fun DrawScope.drawIdCard(tint: Color) {
    drawRoundRect(CalendarColors.Paper, Offset(2.5f, 5.5f), Size(19f, 13f), CornerRadius(2f, 2f))
    drawRoundRect(tint, Offset(2.5f, 5.5f), Size(19f, 13f), CornerRadius(2f, 2f), style = Stroke(2f))
    drawRect(tint, Offset(5.5f, 8.5f), Size(4.6f, 6.2f))
    drawLine(tint, Offset(12f, 9.6f), Offset(18.5f, 9.6f), 2f, StrokeCap.Round)
    drawLine(tint, Offset(12f, 13.4f), Offset(16.8f, 13.4f), 2f, StrokeCap.Round)
}

private fun DrawScope.drawWarningTriangle(tint: Color) {
    val tri = Path().apply {
        moveTo(12f, 3.2f)
        lineTo(21f, 19.8f)
        lineTo(3f, 19.8f)
        close()
    }
    drawPath(tri, tint)
    drawLine(CalendarColors.Paper, Offset(12f, 9.2f), Offset(12f, 14.5f), 2.3f, StrokeCap.Round)
    drawCircle(CalendarColors.Paper, radius = 1.4f, center = Offset(12f, 17.2f))
}
