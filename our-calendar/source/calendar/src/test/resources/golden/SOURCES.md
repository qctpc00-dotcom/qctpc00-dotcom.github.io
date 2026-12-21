# แหล่งข้อมูลอ้างอิงชุดทดสอบ (Golden Test Sources)

ทุกไฟล์ในโฟลเดอร์นี้มาจากประกาศทางการหรือข้อมูลต้นฉบับภายนอก ไม่ได้สร้างจากผลของเอนจิน

## 1. `official-buddhist-days.csv`
วันสำคัญทางพุทธศาสนา (มาฆบูชา วิสาขบูชา อาสาฬหบูชา) จากประกาศทางการที่เปิดอ่านต้นฉบับเอง:
- **พ.ศ. 2563 (อธิกวาร):** ประกาศวันหยุดตามประเพณีของสถาบันการเงิน ประจำปี พ.ศ. 2563 ธนาคารแห่งประเทศไทย (Internet Archive: https://web.archive.org/web/20220131/https://www.bot.or.th/Thai/FinancialInstitutions/FIholiday/Pages/2020.aspx)
- **พ.ศ. 2564 (อธิกมาส):** มติมหาเถรสมาคม ที่ 548/2563 (https://mahathera.onab.go.th/index.php?id=9913&url=mati) เอกสารประกอบ 2 ระบุ "อธิกมาส ปกติวาร"
- **พ.ศ. 2569 (อธิกมาส):** ประกาศธนาคารแห่งประเทศไทย ที่ สกส2. 31/2568 (https://www.bot.or.th/content/dam/bot/fipcs/documents/FPG/2568/ThaiPDF/25680162.pdf)
- **พ.ศ. 2570 (ปกติ):** ประกาศธนาคารแห่งประเทศไทย ที่ สกส2. 37/2569 (https://www.bot.or.th/content/dam/bot/fipcs/documents/FPG/2569/ThaiPDF/25690175.pdf) และราชกิจจานุเบกษา เล่ม 143 ตอนพิเศษ 202 ง

## 2. `hko-csv/nongli_calendar_2023.csv` ถึง `nongli_calendar_2028.csv`
- **ที่มา:** Hong Kong Observatory (HKO), "Gregorian-Lunar Calendar Conversion Table" ดาวน์โหลดจาก DATA.GOV.HK (https://data.gov.hk/en-data/dataset/hk-hko-rss-gregorian-lunar-calendar-conversion-table) URL ไฟล์จริง: `https://data.weather.gov.hk/weatherAPI/hko_data/calendar/nongli_calendar_{2023..2028}.csv`
- **จำนวน:** 2,192 วัน (2023–2028) รวมปีที่มีเดือนซ้ำ 3 ปี (2023 閏二月, 2025 閏六月, 2028 閏五月)
- **เงื่อนไขการใช้งาน:** Terms and Conditions of Use ของ DATA.GOV.HK (https://data.gov.hk/en/terms-and-conditions) อนุญาตให้ทำซ้ำและแจกจ่ายได้ทั้งเชิงพาณิชย์และไม่ใช่ โดยระบุที่มาและเจ้าของสิทธิ์ (Hong Kong Observatory / Government of the HKSAR)

## 3. `lanna-cmu-new-moons-2568-2569.csv`
- **ที่มา:** ปฏิทินล้านนา มหาวิทยาลัยเชียงใหม่ ปี พ.ศ. 2568 (อธิกวาร) และ พ.ศ. 2569 (อธิกมาส) คำนวณโดย อาจารย์สนั่น ธรรมธิ เผยแพร่โดย สำนักส่งเสริมศิลปวัฒนธรรมและล้านนาสร้างสรรค์ มหาวิทยาลัยเชียงใหม่
  - https://accl.cmu.ac.th/Lanna/calendar/2568
  - https://accl.cmu.ac.th/Lanna/calendar/2569
- **การแปลงเดือน:** เลขเดือนล้านนา = เลขเดือนไทยกลาง + 2 (เดือนเกี๋ยง = 1, เดือนยี่ = 2)
- **หมายเหตุลิขสิทธิ์:** เก็บเฉพาะตารางข้อเท็จจริงวันขึ้น 1 ค่ำ 24 ครั้ง (ไม่ commit ภาพต้นฉบับเพราะมีลิขสิทธิ์) การเทียบรายวันครบ 730 วันรันในเครื่องผู้พัฒนาและบันทึกผลใน Implementation Notes ของสเปก Story 2

## 4. `desk-calendar-2570-01.csv`
- **ที่มา:** ปฏิทินตั้งโต๊ะที่จำหน่ายทั่วไป ถอดข้อมูลวันที่ด้วยตา เดือนมกราคม พ.ศ. 2570 ครบทั้ง 31 วัน (ข้างขึ้น-แรม วันพระ วันจีน ฤดูลักษณ์ และปีนักษัตร มะแม/羊年)
