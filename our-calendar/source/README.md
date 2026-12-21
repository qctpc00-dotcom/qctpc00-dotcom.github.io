# ปฏิทินของเรา (OurCalendar)

แอป Android ปฏิทินไทยแบบตั้งโต๊ะ สำหรับแท็บเล็ต/มือถือ — เขียนลายมือลงช่องวันได้โดยตรง

- หน้าเดือนแบบปฏิทินตั้งโต๊ะ: วันที่ไทย ข้างขึ้น-ข้างแรม วันพระ วันหยุดราชการ/ธนาคาร และปฏิทินจีน (เปิด-ปิดได้)
- เขียนลายมือลงช่องวัน ปากกา 3 สี ยางลบ ย้อนกลับ/ทำซ้ำ หน้าขยายช่องวัน
- ทำงาน offline ไม่ใช้ Google Play Services
- โหมดตั้งเป็นหน้าหลัก (launcher) พร้อม PIN, สำรองและกู้คืนลายมือ
- Android 9 (API 28) ขึ้นไป · Kotlin + Jetpack Compose

## ดาวน์โหลด APK

ดาวน์โหลดได้ที่ https://qctpc00-dotcom.github.io/our-calendar/ (build อัตโนมัติด้วย GitHub Actions ทุกครั้งที่แก้โค้ดในโฟลเดอร์นี้)

หรือจากแท็บ Actions:

1. เปิดแท็บ **Actions** → เลือก **Build ปฏิทินของเรา (APK)** → เลือกรอบล่าสุดที่ขึ้นเครื่องหมายถูกสีเขียว
2. เลื่อนลงไปที่ **Artifacts** → กด **ourcalendar-apk** (ได้ไฟล์ .zip ข้างในเป็น .apk)

ติดตั้งบนเครื่อง: ต้องอนุญาต "ติดตั้งจากแหล่งที่ไม่รู้จัก"
แอปนี้ใช้ package `com.qctpc00.ourcalendar` จึงติดตั้งคู่กับแอปปฏิทินไทยต้นฉบับได้ ไม่ทับกัน
และเซ็นด้วยกุญแจของเราเอง (`app/our-debug.keystore`) — APK รุ่นใหม่ติดตั้งทับรุ่นเก่าได้ ลายมือไม่หาย

## Build เองในเครื่อง

ต้องมี JDK 17+ และ Android SDK (หรือเปิดด้วย Android Studio)

```sh
./gradlew :app:assemblePublicDebug   # ได้ app/build/outputs/dist/ourcalendar-public-<version>.apk
```

## ที่มาและใบอนุญาต

ดัดแปลงจาก [somboonsrs/thai-calendar](https://github.com/somboonsrs/thai-calendar) ภายใต้
[Apache License 2.0](LICENSE) — คงไฟล์ `LICENSE` และ `NOTICE` เดิมไว้ พร้อมระบุสิ่งที่เราแก้ไว้ท้าย `NOTICE`
ข้อมูลวันหยุดยังอัปเดตอัตโนมัติจากชุดข้อมูลกลางของต้นฉบับ (`somboonsrs/thai-calendar-data`)
