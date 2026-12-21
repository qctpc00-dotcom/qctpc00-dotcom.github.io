# เครื่องมือตรวจสอบและอัปเดตข้อมูลวันหยุดไทย (`tools/holidays/`)

ไฟล์ข้อมูลวันหยุดและชนิดปีจันทรคติสำหรับแอป ThaiCalendar เก็บเป็น JSON เวอร์ชันเดียว (`schemaVersion = 1`) สองจุดให้ตรงกันเสมอ:
1. ชุดฝังในแอป: `holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json`
2. ชุดเผยแพร่บน repo สาธารณะ `somboonsrs/thai-calendar-data` ที่ path `v1/calendar-data.json` (เตรียมไฟล์ต้นแบบไว้ใน `tools/holidays/public-data-repo/`)

> ห้ามใส่ข้อมูลครอบครัว ความลับ หรือ API key ในไฟล์เหล่านี้เด็ดขาด

## 1. ตรวจสคีมาและเทียบกับแหล่งอ้างอิงฟรี

รันก่อน commit หรือเผยแพร่ทุกครั้ง (ไม่แก้ไฟล์และไม่ commit อัตโนมัติ):

```powershell
# เทียบทั้ง Python holidays (ออฟไลน์) + Google Thai ICS + thailand-open-data (เมื่อมีเน็ต)
uv run tools/holidays/check_holidays.py holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json

# โหมดออฟไลน์ล้วน (ตรวจสคีมา + เทียบ Python holidays)
uv run tools/holidays/check_holidays.py --offline holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json
```

จุดที่ต้องตรวจด้วยตาคนทุกครั้งเมื่ออัปเดตปีใหม่:
- **วันเด็กแห่งชาติ** ไม่ใช่วันหยุดราชการหรือธนาคาร (Python `holidays` มักใส่มาด้วย ให้ตัดออก)
- **วันหยุดพิเศษ ครม./ธปท.** ที่ประกาศระหว่างปี (เช่น 16 ธ.ค. 2569) มักยังไม่อยู่ในไลบรารีเปิด ให้ยึดประกาศทางการ
- **วันพืชมงคล** (`gov=true, bank=false`) และ **วันเข้าพรรษา** (`gov=true, bank=false`) หยุดเฉพาะราชการ ส่วน **วันแรงงานแห่งชาติ** (`gov=false, bank=true`) หยุดเฉพาะธนาคาร
- **สถานะปี (`years`)**: ตั้ง `partial` จนกว่าจะมีประกาศครบทั้ง ครม. และ ธปท. แล้วจึงเปลี่ยนเป็น `complete`
- **เลขรุ่น (`dataVersion`)**: เพิ่มเป็นรูปแบบ `YYYYMMDDNN` (เช่น `2026120401`) ให้สูงกว่าเวอร์ชันก่อนหน้าเสมอ
- **ชนิดปีจันทรคติ (`thaiLunarYearTypes`)**: เมื่อ ธปท. ประกาศวันหยุดปีถัดไป ให้ปรับปีนั้นเป็น `ANNOUNCED` และเพิ่มปีคาดการณ์ถัดไปแบบต่อเนื่อง

## 2. สร้างและอัปเดต repo สาธารณะ `somboonsrs/thai-calendar-data`

ชุดไฟล์สำหรับเผยแพร่เตรียมไว้ครบใน `tools/holidays/public-data-repo/`:
- `v1/calendar-data.json` — ไฟล์ JSON ที่แอปดึงจาก `https://raw.githubusercontent.com/somboonsrs/thai-calendar-data/main/v1/calendar-data.json`
- `README.md` — อธิบายรูปแบบไฟล์และแหล่งอ้างอิง
- `NOTICE` — ระบุลิขสิทธิ์และที่มาของข้อมูล (`ppraserts/thailand-open-data` MIT และประกาศทางการ)

**สร้าง repo ครั้งแรก (ต้องได้รับอนุญาตจากผู้ใช้ก่อนรัน):**

```powershell
# คัดลอกโฟลเดอร์ public-data-repo ออกไปเป็น git repo แยก แล้วสร้าง repo สาธารณะบน GitHub
Copy-Item -Recurse tools/holidays/public-data-repo C:\dev\thai-calendar-data
Set-Location C:\dev\thai-calendar-data
git init -b main
git add v1/calendar-data.json README.md NOTICE
git commit -m "chore: initial Thai holidays and lunar year types (v2026120401)"
gh repo create somboonsrs/thai-calendar-data --public --source=. --remote=origin --push
```

**อัปเดตครั้งถัดไป (ปีละ 1–2 ครั้งเมื่อมีประกาศ ครม./ธปท.):**
1. แก้ `v1/calendar-data.json` (เพิ่ม `dataVersion` และอัปเดต `updatedAt`)
2. รัน `uv run tools/holidays/check_holidays.py <path-to-json>` และตรวจส่วนต่าง
3. คัดลอกไฟล์เดียวกันมาอัปเดต `holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json` และ `tools/holidays/public-data-repo/v1/calendar-data.json` แล้วรัน `./gradlew :holidays:test`
4. commit และ push ขึ้น `somboonsrs/thai-calendar-data`
