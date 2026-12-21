package com.thaicalendar.desk.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * เวกเตอร์ดอกบัวสำหรับวันพระ (แทนรูปพระ ตาม DESIGN.md และข้อตกลง A13)
 * อ้างอิง path และสัดส่วน viewBox 40×34 จาก build-mockups.py
 */
@Composable
fun LotusMark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val petals = remember {
        listOf(
            // กลีบนอกซ้าย-ขวา และกลีบกลางซ้าย-ขวา (พื้นขาว ขอบแดง)
            PathParser().parsePathString("M20 30C8 31 2 24 1 15c7 0 13 4 19 15Z").toPath() to CalendarColors.Paper,
            PathParser().parsePathString("M20 30c12 1 18-6 19-15-7 0-13 4-19 15Z").toPath() to CalendarColors.Paper,
            PathParser().parsePathString("M20 30C9 25 7 15 9 7c7 3 11 11 11 23Z").toPath() to CalendarColors.Paper,
            PathParser().parsePathString("M20 30c11-5 13-15 11-23-7 3-11 11-11 23Z").toPath() to CalendarColors.Paper,
            // กลีบยอดตรงกลาง (พื้นชมพูอ่อน #F9C9C6 ขอบแดง)
            PathParser().parsePathString("M20 30c-7-8-7-19 0-28 7 9 7 20 0 28Z").toPath() to CalendarColors.LotusFill,
        )
    }

    val semanticModifier = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        modifier
    }

    Canvas(modifier = semanticModifier.aspectRatio(40f / 34f)) {
        val sx = size.width / 40f
        val sy = size.height / 34f
        withTransform({ scale(scaleX = sx, scaleY = sy, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            val stroke = Stroke(width = 2.4f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            for ((path, fillColor) in petals) {
                drawPath(path = path, color = fillColor)
                drawPath(path = path, color = CalendarColors.Red, style = stroke)
            }
        }
    }
}

/** ไอคอนปากกาในแถบเครื่องมือ (viewBox 36×36 ตาม build-mockups.py) */
@Composable
fun PenToolIcon(
    inkColor: Color,
    modifier: Modifier = Modifier,
) {
    val bodyPath = remember {
        PathParser().parsePathString("M6 30 9 21 25 5l6 6L15 27Z").toPath()
    }
    val tipPath = remember {
        PathParser().parsePathString("M6 30 9 21l6 6Z").toPath()
    }
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val scale = size.width / 36f
        withTransform({ scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            val stroke = Stroke(width = 1.5f, join = StrokeJoin.Round)
            drawPath(path = bodyPath, color = inkColor)
            drawPath(path = bodyPath, color = CalendarColors.PrintInk, style = stroke)
            drawPath(path = tipPath, color = CalendarColors.Paper)
            drawPath(path = tipPath, color = CalendarColors.PrintInk, style = stroke)
        }
    }
}

/** ไอคอนยางลบในแถบเครื่องมือ (viewBox 36×36 ตาม build-mockups.py) */
@Composable
fun EraserToolIcon(
    modifier: Modifier = Modifier,
) {
    val bodyPath = remember {
        PathParser().parsePathString("M5 23 19 8l12 9-13 14h-7Z").toPath()
    }
    val gripPath = remember {
        PathParser().parsePathString("m5 23 6.5-7L24 25l-6 6h-7Z").toPath()
    }
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val scale = size.width / 36f
        withTransform({ scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            val stroke = Stroke(width = 2.0f, join = StrokeJoin.Round)
            drawPath(path = bodyPath, color = CalendarColors.Paper)
            drawPath(path = bodyPath, color = CalendarColors.PrintInk, style = stroke)
            drawPath(path = gripPath, color = CalendarColors.EraserPink)
            drawPath(path = gripPath, color = CalendarColors.PrintInk, style = stroke)
        }
    }
}

/** ไอคอนทำซ้ำ = ลูกศรของ [UndoToolIcon] กลับด้านซ้าย-ขวา (ไม่วาดใหม่) */
@Composable
fun RedoToolIcon(
    modifier: Modifier = Modifier,
) {
    UndoToolIcon(modifier = modifier.graphicsLayer { scaleX = -1f })
}

/** ไอคอนย้อนกลับในแถบเครื่องมือ (viewBox 36×36 ตาม build-mockups.py) */
@Composable
fun UndoToolIcon(
    modifier: Modifier = Modifier,
) {
    val arrowPath: Path = remember {
        PathParser().parsePathString("m13 7-8 8 8 8M6 15h16a7.5 7.5 0 0 1 0 15h-9").toPath()
    }
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val scale = size.width / 36f
        withTransform({ scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            drawPath(
                path = arrowPath,
                color = CalendarColors.PrintInk,
                style = Stroke(width = 4.0f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * ภาพประกอบการ์ดวิธีใช้ บรรทัด 1: ช่องวันกับเส้นหมึกสีน้ำเงิน (viewBox 36×36 ตาม mockups/help-card.html)
 */
val HelpWriteCellIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "HelpWriteCellIcon",
        defaultWidth = 44.dp,
        defaultHeight = 44.dp,
        viewportWidth = 36f,
        viewportHeight = 36f,
    ).apply {
        // กรอบช่องวันพื้นขาว ขอบ grid-line
        path(
            fill = SolidColor(CalendarColors.Paper),
            stroke = SolidColor(CalendarColors.GridLine),
            strokeLineWidth = 2f,
            strokeLineJoin = StrokeJoin.Miter,
        ) {
            moveTo(2f, 4f)
            lineTo(34f, 4f)
            lineTo(34f, 32f)
            lineTo(2f, 32f)
            close()
        }
        // เส้นแบ่งแถบจด
        path(
            stroke = SolidColor(CalendarColors.StripLine),
            strokeLineWidth = 1.2f,
        ) {
            moveTo(3f, 20f)
            lineTo(33f, 20f)
        }
        // เลข "17" กรมท่า
        path(
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // เลข 1
            moveTo(11f, 9.5f)
            lineTo(13.5f, 8f)
            lineTo(13.5f, 17f)
            // เลข 7
            moveTo(18f, 8.2f)
            lineTo(24.5f, 8.2f)
            lineTo(20.5f, 17f)
        }
        // เส้นหมึกสีน้ำเงินในแถบจด
        path(
            stroke = SolidColor(CalendarColors.PenBlue),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(7f, 26.5f)
            curveTo(10f, 23.5f, 12f, 27.5f, 15f, 24.5f)
            curveTo(18f, 21.5f, 20f, 27.5f, 23f, 25.5f)
            curveTo(25f, 24.2f, 27f, 25.5f, 29f, 24.5f)
        }
    }.build()
}

/**
 * ภาพประกอบการ์ดวิธีใช้ บรรทัด 3: วงแดงรอบเลขวันที่ + ด้ามแว่นขยาย (viewBox 36×36 ตาม mockups/help-card.html)
 */
val HelpZoomDayIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "HelpZoomDayIcon",
        defaultWidth = 44.dp,
        defaultHeight = 44.dp,
        viewportWidth = 36f,
        viewportHeight = 36f,
    ).apply {
        // กรอบช่องวัน
        path(
            fill = SolidColor(CalendarColors.Paper),
            stroke = SolidColor(CalendarColors.GridLine),
            strokeLineWidth = 2f,
        ) {
            moveTo(2f, 4f)
            lineTo(34f, 4f)
            lineTo(34f, 32f)
            lineTo(2f, 32f)
            close()
        }
        // วงแดงรอบเลขวันที่ (cx=16, cy=15, r=9)
        path(
            fill = SolidColor(CalendarColors.Paper),
            stroke = SolidColor(CalendarColors.Red),
            strokeLineWidth = 2.5f,
        ) {
            moveTo(25f, 15f)
            arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 7f, 15f)
            arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 25f, 15f)
            close()
        }
        // เลข "10" กรมท่าในวงแดง
        path(
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // เลข 1
            moveTo(11f, 12.2f)
            lineTo(12.8f, 11f)
            lineTo(12.8f, 19f)
            // เลข 0
            moveTo(21.2f, 15f)
            arcTo(2.7f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15.8f, 15f)
            arcTo(2.7f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = true, 21.2f, 15f)
            close()
        }
        // ด้ามแว่นขยาย
        path(
            stroke = SolidColor(CalendarColors.PrintInk),
            strokeLineWidth = 3f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(23.5f, 22f)
            lineTo(31f, 29.5f)
        }
    }.build()
}

/**
 * ภาพประกอบการ์ดวิธีใช้ บรรทัด 4: ป้ายชื่อเดือนกับลูกศรลง (viewBox 36×36 ตาม mockups/help-card.html)
 */
val HelpMonthPickerIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "HelpMonthPickerIcon",
        defaultWidth = 44.dp,
        defaultHeight = 44.dp,
        viewportWidth = 36f,
        viewportHeight = 36f,
    ).apply {
        // ป้ายกรอบกรมท่ามุมมน (x=1..35, y=9..27, rx=3)
        path(
            fill = SolidColor(CalendarColors.Paper),
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2f,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(4f, 9f)
            lineTo(32f, 9f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, 35f, 12f)
            lineTo(35f, 24f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, 32f, 27f)
            lineTo(4f, 27f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, 1f, 24f)
            lineTo(1f, 12f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4f, 9f)
            close()
        }
        // แถบแทนชื่อเดือน (กรมท่า) และปีนักษัตร (แดง) ฝั่งซ้ายของป้าย
        path(
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2.8f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(5.5f, 15.5f)
            lineTo(19.5f, 15.5f)
        }
        path(
            stroke = SolidColor(CalendarColors.Red),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(5.5f, 21f)
            lineTo(14.5f, 21f)
        }
        // ลูกศรชี้ลงสีแดงฝั่งขวา
        path(
            stroke = SolidColor(CalendarColors.Red),
            strokeLineWidth = 2.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(24f, 15.5f)
            lineTo(28f, 19.8f)
            lineTo(32f, 15.5f)
        }
    }.build()
}

/**
 * ภาพประกอบการ์ดวิธีใช้ บรรทัด 5: นาฬิกากับแม่กุญแจ (viewBox 36×36 ตาม mockups/help-card.html)
 */
val HelpSettingsHoldIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "HelpSettingsHoldIcon",
        defaultWidth = 44.dp,
        defaultHeight = 44.dp,
        viewportWidth = 36f,
        viewportHeight = 36f,
    ).apply {
        // หน้าปัดนาฬิกา (cx=14, cy=16, r=11)
        path(
            fill = SolidColor(CalendarColors.Paper),
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2.5f,
        ) {
            moveTo(25f, 16f)
            arcTo(11f, 11f, 0f, isMoreThanHalf = true, isPositiveArc = true, 3f, 16f)
            arcTo(11f, 11f, 0f, isMoreThanHalf = true, isPositiveArc = true, 25f, 16f)
            close()
        }
        // เข็มนาฬิกา
        path(
            stroke = SolidColor(CalendarColors.Navy),
            strokeLineWidth = 2.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(14f, 9f)
            lineTo(14f, 16f)
            lineTo(19f, 19f)
        }
        // ห่วงแม่กุญแจสีแดง
        path(
            stroke = SolidColor(CalendarColors.Red),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(24f, 22f)
            lineTo(24f, 19f)
            arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 31f, 19f)
            lineTo(31f, 22f)
        }
        // ตัวแม่กุญแจสีแดง (x=21..34, y=22..33, rx=2)
        path(
            fill = SolidColor(CalendarColors.Red),
        ) {
            moveTo(23f, 22f)
            lineTo(32f, 22f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 34f, 24f)
            lineTo(34f, 31f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 32f, 33f)
            lineTo(23f, 33f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 21f, 31f)
            lineTo(21f, 24f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 23f, 22f)
            close()
        }
        // รูกุญแจสีขาว
        path(
            stroke = SolidColor(CalendarColors.Paper),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(27.5f, 26f)
            lineTo(27.5f, 29.5f)
        }
    }.build()
}
