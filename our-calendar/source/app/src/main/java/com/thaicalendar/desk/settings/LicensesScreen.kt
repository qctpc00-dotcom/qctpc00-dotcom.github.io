package com.thaicalendar.desk.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** ไฟล์ใบอนุญาตของรุ่นที่ build อยู่ (`src/public/assets/` หรือ `src/home/assets/` — แสดงเฉพาะฟอนต์ที่ฝังในรุ่นนั้น) */
const val THIRD_PARTY_NOTICES_ASSET = "THIRD_PARTY_NOTICES.md"

private sealed interface LicensesState {
    data object Loading : LicensesState
    data class Loaded(val blocks: List<NoticeBlock>) : LicensesState
    data object Failed : LicensesState
}

/**
 * หน้าย่อย "ใบอนุญาตโอเพนซอร์ส": อ่าน asset นอก main thread แล้วแสดงเป็น Column ธรรมดา
 * (อยู่ใน `verticalScroll` ของ [SettingsFlow] แล้ว ห้ามใช้ LazyColumn ซ้อน)
 */
@Composable
fun LicensesSubScreen(
    modifier: Modifier = Modifier,
    assetName: String = THIRD_PARTY_NOTICES_ASSET,
) {
    val assets = LocalContext.current.applicationContext.assets
    var state by remember { mutableStateOf<LicensesState>(LicensesState.Loading) }

    LaunchedEffect(assetName) {
        state = try {
            val blocks = withContext(Dispatchers.IO) {
                val text = assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseNotice(text)
            }
            if (blocks.isEmpty()) LicensesState.Failed else LicensesState.Loaded(blocks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LicensesState.Failed
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsTags.LICENSES_ROOT),
    ) {
        when (val current = state) {
            LicensesState.Loading -> Text(
                text = "กำลังเปิด…",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = CalendarColors.Navy,
            )
            LicensesState.Failed -> Text(
                text = "เปิดรายละเอียดใบอนุญาตไม่ได้",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = CalendarColors.Red,
                modifier = Modifier.testTag(SettingsTags.LICENSES_ERROR),
            )
            is LicensesState.Loaded -> current.blocks.forEach { block -> NoticeBlockView(block) }
        }
    }
}

@Composable
private fun NoticeBlockView(block: NoticeBlock) {
    when (block) {
        is NoticeBlock.Heading -> Text(
            text = block.text,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = CalendarColors.Navy,
            modifier = Modifier
                .padding(top = 16.dp, bottom = 8.dp)
                .semantics { heading() },
        )

        is NoticeBlock.Bullet -> Text(
            text = block.text,
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 18.sp,
            color = CalendarColors.PrintInk,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        is NoticeBlock.Paragraph -> Text(
            text = block.text,
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 18.sp,
            color = CalendarColors.PrintInk,
            modifier = Modifier.padding(vertical = 6.dp),
        )

        NoticeBlock.Divider -> HorizontalDivider(
            thickness = 1.dp,
            color = CalendarColors.GridLine,
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
