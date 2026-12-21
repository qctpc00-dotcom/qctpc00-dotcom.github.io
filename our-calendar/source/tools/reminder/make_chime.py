# /// script
# requires-python = ">=3.10"
# ///
"""สร้างเสียงสัญญาณเตือนของ CAP-13 (Story 12) — สร้างเองทั้งหมด ไม่ใช้ไฟล์เสียงภายนอก

ผลลัพธ์: app/src/main/res/raw/reminder_chime.wav (PCM 16-bit mono 22,050 Hz) ใช้เหมือนกันทั้งรุ่น public/home
เสียงระฆัง 3 โน้ตไล่ขึ้น C5 → E5 → G5 (523–784 Hz อยู่ในช่วง ~500–1000 Hz ที่ผู้สูงอายุยังได้ยินดี)
ยาวรวม ~2.5 วิ ทุกโน้ตมี attack 15 ms และหางเสียงค่อยๆ จาง + fade-out ท้ายไฟล์ กันเสียงคลิก
คำนวณแบบกำหนดแน่นอน (ไม่มีสุ่ม) → รันซ้ำได้ไฟล์เดิมทุกไบต์

รัน (ที่ราก repo): uv run tools/reminder/make_chime.py
"""

import math
import struct
import sys
import wave
from pathlib import Path

RATE = 22_050
TOTAL_S = 2.5
NOTES_HZ = (523.25, 659.25, 783.99)  # C5, E5, G5
NOTE_START_S = (0.0, 0.42, 0.84)
NOTE_RING_S = 1.6  # ความยาวที่แต่ละโน้ตก้องอยู่
ATTACK_S = 0.015
DECAY_PER_S = 2.2  # อัตราจางแบบ exponential ของหางเสียง
END_FADE_S = 0.2
PEAK = 0.89  # ~ -1 dBFS ให้ดังพอบนลำโพงแท็บเล็ต


def note_env(t: float) -> float:
    """ซองเสียงของโน้ตหนึ่งตัว: ขึ้นเร็วแบบเส้นตรง แล้วจางแบบ exponential และลงถึงศูนย์พอดีตอนจบ"""
    if t < 0.0 or t >= NOTE_RING_S:
        return 0.0
    attack = min(1.0, t / ATTACK_S)
    decay = math.exp(-DECAY_PER_S * t)
    tail = min(1.0, (NOTE_RING_S - t) / 0.05)  # 50 ms ท้ายโน้ตลงเป็นศูนย์
    return attack * decay * tail


def raw_samples() -> list[float]:
    n = int(RATE * TOTAL_S)
    end_fade_n = int(RATE * END_FADE_S)
    out = []
    for i in range(n):
        t = i / RATE
        s = 0.0
        for freq, start in zip(NOTES_HZ, NOTE_START_S):
            local = t - start
            env = note_env(local)
            if env > 0.0:
                s += env * math.sin(2 * math.pi * freq * local)
        s *= min(1.0, (n - 1 - i) / end_fade_n)
        out.append(s)
    return out


def main() -> int:
    root = Path(__file__).resolve().parents[2]
    out = root / "app" / "src" / "main" / "res" / "raw" / "reminder_chime.wav"
    out.parent.mkdir(parents=True, exist_ok=True)
    samples = raw_samples()
    peak = max(abs(s) for s in samples)
    scale = PEAK / peak
    frames = b"".join(struct.pack("<h", int(round(s * scale * 32767))) for s in samples)
    with wave.open(str(out), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(frames)
    print(f"wrote {out.relative_to(root).as_posix()} ({len(frames)} bytes, {len(samples) / RATE:.2f} s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
