package com.thaicalendar.desk.settings

/** ชิ้นข้อความของหน้า "ใบอนุญาตโอเพนซอร์ส" ที่แปลงจาก THIRD_PARTY_NOTICES.md แบบง่าย (ไม่ใช้ไลบรารี markdown) */
sealed interface NoticeBlock {
    data class Heading(val text: String) : NoticeBlock
    data class Bullet(val text: String) : NoticeBlock
    data class Paragraph(val text: String) : NoticeBlock
    data object Divider : NoticeBlock
}

private val TABLE_SEPARATOR = Regex("""^\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)*\|?$""")

/**
 * แปลงข้อความ markdown อย่างง่าย:
 * - `#`/`##`/`###` → [NoticeBlock.Heading] (ตัด `#` ออก)
 * - แถวตาราง `| a | b |` → [NoticeBlock.Bullet] `• a — b` ; แถวคั่น `|---|` ตัดทิ้ง
 *   และแถวหัวตาราง (แถวที่อยู่ก่อนแถวคั่นทันที) → [NoticeBlock.Heading] `a — b`
 * - `---` เดี่ยว → [NoticeBlock.Divider]
 * - บรรทัดอื่นที่ติดกัน (คั่นด้วยบรรทัดว่าง) → [NoticeBlock.Paragraph] ต่อกันด้วยช่องว่าง
 */
fun parseNotice(text: String): List<NoticeBlock> {
    val blocks = mutableListOf<NoticeBlock>()
    val paragraph = mutableListOf<String>()
    var lastHeaderCandidate: NoticeBlock.Bullet? = null

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += NoticeBlock.Paragraph(paragraph.joinToString(" "))
            paragraph.clear()
        }
    }

    for (rawLine in text.lineSequence()) {
        val line = rawLine.trim()
        val previousTableRow = lastHeaderCandidate
        lastHeaderCandidate = null
        when {
            line.isEmpty() -> flushParagraph()
            line == "---" -> {
                flushParagraph()
                blocks += NoticeBlock.Divider
            }
            line.startsWith("#") -> {
                flushParagraph()
                val heading = line.trimStart('#').trim()
                if (heading.isNotEmpty()) blocks += NoticeBlock.Heading(heading)
            }
            line.startsWith("|") -> {
                flushParagraph()
                if (TABLE_SEPARATOR.matches(line)) {
                    // แถวก่อนแถวคั่นคือหัวตาราง ไม่ใช่รายการ
                    if (previousTableRow != null && blocks.lastOrNull() === previousTableRow) {
                        blocks[blocks.lastIndex] = NoticeBlock.Heading(previousTableRow.text.removePrefix("• "))
                    }
                } else {
                    val cells = line.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }
                    if (cells.isNotEmpty()) {
                        val bullet = NoticeBlock.Bullet("• " + cells.joinToString(" — "))
                        blocks += bullet
                        lastHeaderCandidate = bullet
                    }
                }
            }
            else -> paragraph += line
        }
    }
    flushParagraph()
    return blocks
}
