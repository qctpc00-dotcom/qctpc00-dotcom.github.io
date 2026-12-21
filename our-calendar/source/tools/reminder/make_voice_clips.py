# /// script
# requires-python = ">=3.10"
# ///
"""สร้างคลิปเสียงพูดเตือน CAP-13 / CAP-12 (Story 23) + ไฟล์ Kotlin ที่ผูกคีย์กับ `R.raw`

แหล่งความจริงเดียวคือ `tools/reminder/clips.json` (คีย์ + ข้อความไทย + ชื่อไฟล์)
สคริปต์เรียก **Gemini TTS** (`gemini-3.8-flash-tts`) **ครั้งเดียวตอนพัฒนา**
แปลง raw PCM 24 kHz mono 16-bit เป็น WAV header มาตรฐาน พร้อม trim ความเงียบหัว-ท้ายและเติม padding สั้นๆ
(หัว 30 ms / ท้าย 70 ms) ลง `app/src/main/res/raw/` แล้วสร้าง `VoiceClipKeys.kt` และ `VoiceClipCatalog.kt`

รัน (ที่ราก repo, ต้องมีคีย์):
    uv run tools/reminder/make_voice_clips.py --preview --credentials "%TEMP%\\tc-gemini\\gemini.key"
    uv run tools/reminder/make_voice_clips.py --preview --voices Kore,Aoede,Puck --credentials "%TEMP%\\tc-gemini\\gemini.key"
    uv run tools/reminder/make_voice_clips.py --credentials "%TEMP%\\tc-gemini\\gemini.key" --force
    uv run tools/reminder/make_voice_clips.py --sync-kotlin   # อัปเดต Kotlin ตาม WAV ที่มีอยู่จริง ไม่เรียกเครือข่าย
    uv run tools/reminder/make_voice_clips.py --check         # ตรวจไฟล์กับ manifest — ไม่เรียกเครือข่าย ไม่ต้องมีคีย์

กฎความลับ: คีย์อ่านจากไฟล์ที่ผู้ใช้ชี้ผ่าน `--credentials` (ข้อความล้วน) หรือ env `GEMINI_API_KEY`
**ห้ามอ่าน `key.md` เด็ดขาด และห้ามพิมพ์คีย์ลง stdout/log**
"""

from __future__ import annotations

import argparse
import base64
import io
import json
import math
import os
import re
import struct
import sys
import tempfile
import time
import urllib.error
import urllib.request
import wave
from pathlib import Path

GEMINI_TTS_URL_TEMPLATE = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
KEY_HEADER = "x-goog-api-key"
EXPECTED_CLIPS = 159
EXPECTED_GROUPS = {"lead": 8, "observance": 10, "conjunction": 4, "holiday": 20, "sticker": 117}
MAX_ATTEMPTS = 4
RETRY_STATUS = {429, 500, 502, 503, 504}

SAMPLE_RATE_HZ = 24_000
CHANNELS = 1
SAMPLE_WIDTH_BYTES = 2

# ช่วงความยาวที่สมเหตุสมผลของประโยคเตือน (คำสั้นมากอย่าง "สอบ", "วิ่ง" หลัง trim อาจสั้นกว่า 0.5 วินาที)
MIN_CLIP_S = 0.35
MAX_CLIP_S = 8.0

# Silence trim & padding parameters
TRIM_THRESHOLD_DBFS = -42.0
TRIM_WINDOW_MS = 10
PAD_LEAD_MS = 30
PAD_TRAIL_MS = 70

PREVIEW_KEYS = ("lead_morning_sticker", "sticker_general_bill", "sticker_doctor")
DEFAULT_PREVIEW_VOICES = "Kore,Aoede,Puck"

KEY_RE = re.compile(r"^[a-z][a-z0-9_]*$")
MODEL_RE = re.compile(r"^[a-zA-Z0-9._-]+$")


class ManifestError(Exception):
    """manifest ไม่ตรงกับกฎของ Story 23"""


def load_manifest(root: Path) -> dict:
    path = root / "tools" / "reminder" / "clips.json"
    with path.open("r", encoding="utf-8") as f:
        manifest = json.load(f)
    voice = manifest.get("voice") or {}
    model = voice.get("model", "")
    if not MODEL_RE.match(model):
        raise ManifestError(f"voice.model ไม่ถูกรูปแบบ: {model!r}")
    if not (voice.get("voiceName") or "").strip():
        raise ManifestError("voice.voiceName ว่าง")
    clips = manifest.get("clips") or []
    if len(clips) != EXPECTED_CLIPS:
        raise ManifestError(f"clips.json ต้องมี {EXPECTED_CLIPS} คลิป แต่พบ {len(clips)}")
    prefix = manifest["output"]["filePrefix"]
    seen_keys: set[str] = set()
    seen_names: set[str] = set()
    for clip in clips:
        key = clip.get("key", "")
        if not KEY_RE.match(key):
            raise ManifestError(f"key ไม่ถูกรูปแบบ (a-z0-9_): {key!r}")
        if key in seen_keys:
            raise ManifestError(f"key ซ้ำ: {key}")
        seen_keys.add(key)
        if not (clip.get("text") or "").strip():
            raise ManifestError(f"ข้อความว่าง: {key}")
        name = f"{prefix}{key}.wav"
        if name in seen_names:
            raise ManifestError(f"ชื่อไฟล์ซ้ำ: {name}")
        seen_names.add(name)
    groups: dict[str, int] = {}
    for clip in clips:
        groups[clip.get("group", "")] = groups.get(clip.get("group", ""), 0) + 1
    if groups != EXPECTED_GROUPS:
        raise ManifestError(f"จำนวนคลิปแต่ละกลุ่มไม่ตรง {EXPECTED_GROUPS}: {groups}")
    return manifest


def prepare(manifest: dict) -> list[dict]:
    """เติมชื่อไฟล์ + คีย์ resource ให้ทุกคลิป"""
    prefix = manifest["output"]["filePrefix"]
    out = []
    for clip in manifest["clips"]:
        item = dict(clip)
        item["file_name"] = f"{prefix}{clip['key']}.wav"
        item["res_name"] = f"{prefix}{clip['key']}"
        out.append(item)
    return out


def total_chars(clips: list[dict]) -> int:
    return sum(len(c["text"]) for c in clips)


# ---------------------------------------------------------------- Kotlin files


def kotlin_const_name(key: str) -> str:
    return key.upper()


def kotlin_str(value: str) -> str:
    return '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'


def render_keys(manifest: dict, clips: list[dict]) -> str:
    voice = manifest["voice"]
    sample = manifest["audio"]["sampleRateHertz"]
    voice_label = f"{voice.get('model', 'gemini-3.8-flash-tts')} / {voice.get('voiceName', '')}"
    lines: list[str] = []
    lines.append("package com.thaicalendar.desk.reminder")
    lines.append("")
    lines.append("/**")
    lines.append(" * สร้างโดย `tools/reminder/make_voice_clips.py` จาก `tools/reminder/clips.json` — **ห้ามแก้ด้วยมือ**")
    lines.append(f" * เสียง {voice_label} ({voice['languageCode']}) ผ่าน Gemini TTS,")
    lines.append(f" * LINEAR16 mono {sample} Hz · ไฟล์จริงอยู่ใน `res/raw/voice_*.wav`")
    lines.append(" *")
    lines.append(" * Kotlin ล้วน ไม่มี `R` → JVM test ใช้ได้ (ส่วนที่ต้องใช้ `R` อยู่ที่ [VoiceClipCatalog])")
    lines.append(" */")
    lines.append("object VoiceClipKeys {")
    for clip in clips:
        lines.append("")
        lines.append(f"    /** \"{clip['text']}\" */")
        lines.append(f"    const val {kotlin_const_name(clip['key'])} = {kotlin_str(clip['key'])}")
    lines.append("")
    lines.append(f"    /** คีย์ทั้งหมด {len(clips)} รายการ เรียงตาม manifest */")
    lines.append("    val ALL: List<String> = listOf(")
    for clip in clips:
        lines.append(f"        {kotlin_const_name(clip['key'])},")
    lines.append("    )")
    lines.append("")
    lines.append("    /** วลีนำเต็มตามตาราง \"ข้อความเตือน\" (ไม่ต่อคำเพื่อลดรอยต่อ) */")
    lines.append("    val LEADS: List<String> = listOf(")
    for clip in clips:
        if clip["group"] == "lead":
            lines.append(f"        {kotlin_const_name(clip['key'])},")
    lines.append("    )")
    lines.append("")
    lines.append("    /** ชื่อวันสำคัญทางพุทธ → คีย์ \"พรุ่งนี้ + ชื่อ\" */")
    lines.append("    val OBSERVANCE_EVE_BY_NAME: Map<String, String> = mapOf(")
    for clip in clips:
        if clip["group"] == "observance" and clip["timing"] == "EVE":
            lines.append(f"        {kotlin_str(clip['observance'])} to {kotlin_const_name(clip['key'])},")
    lines.append("    )")
    lines.append("")
    lines.append("    /** ชื่อวันสำคัญทางพุทธ → คีย์ \"วันนี้ + ชื่อ\" */")
    lines.append("    val OBSERVANCE_MORNING_BY_NAME: Map<String, String> = mapOf(")
    for clip in clips:
        if clip["group"] == "observance" and clip["timing"] == "MORNING":
            lines.append(f"        {kotlin_str(clip['observance'])} to {kotlin_const_name(clip['key'])},")
    lines.append("    )")
    lines.append("")
    lines.append("    /** ชื่อวันหยุด (ตัดคำนำ \"ชดเชย\" แล้ว) → คีย์คลิปชื่อวันหยุด */")
    lines.append("    val HOLIDAY_BY_NAME: Map<String, String> = mapOf(")
    for clip in clips:
        if clip["group"] == "holiday":
            lines.append(f"        {kotlin_str(clip['holiday'])} to {kotlin_const_name(clip['key'])}, ")
    lines.append("    )")
    lines.append("")
    lines.append(f"    /** id สติ๊กเกอร์มาตรฐาน ({EXPECTED_GROUPS['sticker']} ชนิด) → คีย์คลิปชื่อสติ๊กเกอร์ */")
    lines.append("    val STICKER_BY_ID: Map<String, String> = mapOf(")
    for clip in clips:
        if clip["group"] == "sticker":
            lines.append(f"        {kotlin_str(clip['sticker'])} to {kotlin_const_name(clip['key'])},")
    lines.append("    )")
    lines.append("")
    lines.append("    /** ข้อความไทยของทุกคีย์ (ใช้ตรวจจำนวนตัวอักษรและกันข้อความหลุดจาก manifest) */")
    lines.append("    val TEXT_BY_KEY: Map<String, String> = mapOf(")
    for clip in clips:
        lines.append(f"        {kotlin_const_name(clip['key'])} to {kotlin_str(clip['text'])},")
    lines.append("    )")
    lines.append("")
    lines.append(f"    /** จำนวนตัวอักษรทั้งหมดของชุดคลิป ({total_chars(clips)}) */")
    lines.append(f"    const val TOTAL_CHARS: Int = {total_chars(clips)}")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def render_catalog(manifest: dict, clips: list[dict], res_dir: Path) -> str:
    lines: list[str] = []
    lines.append("package com.thaicalendar.desk.reminder")
    lines.append("")
    lines.append("import com.thaicalendar.desk.R")
    lines.append("")
    lines.append("/**")
    lines.append(" * สร้างโดย `tools/reminder/make_voice_clips.py` จาก `tools/reminder/clips.json` — **ห้ามแก้ด้วยมือ**")
    lines.append(" *")
    lines.append(" * แมปคีย์ของ [VoiceClipKeys] → `R.raw.voice_*` เฉพาะไฟล์ WAV ที่มีอยู่จริงบนดิสก์ ·")
    lines.append(" * คีย์ที่ยังไม่มีไฟล์ WAV หรือไม่รู้จัก = `null` (ผู้เรียกใช้เสียงสัญญาณแทน)")
    lines.append(" */")
    lines.append("object VoiceClipCatalog {")
    lines.append("")
    lines.append("    /** resource ของคลิปเสียงพูดตาม [key] หรือ `null` ถ้าไม่มีไฟล์ WAV ของคลิปนี้ */")
    lines.append("    fun resId(key: String): Int? = when (key) {")
    for clip in clips:
        wav_path = res_dir / clip["file_name"]
        if wav_path.is_file() and wav_path.stat().st_size > 44:
            lines.append(f"        VoiceClipKeys.{kotlin_const_name(clip['key'])} -> R.raw.{clip['res_name']}")
    lines.append("        else -> null")
    lines.append("    }")
    lines.append("")
    lines.append("    /** แปลงคีย์หลายตัวเป็น resource ตามลำดับ; คีย์ใดแปลงไม่ได้ → `null` (ต้องเล่นเสียงสัญญาณแทนทั้งการเตือน) */")
    lines.append("    fun resIds(keys: List<String>): List<Int>? {")
    lines.append("        val out = ArrayList<Int>(keys.size)")
    lines.append("        for (key in keys) out += resId(key) ?: return null")
    lines.append("        return out")
    lines.append("    }")
    lines.append("}")
    lines.append("")
    return "\n".join(lines)


# ---------------------------------------------------------------- PCM / WAV


def trim_silence_pcm16(
    pcm: bytes,
    sample_rate: int = SAMPLE_RATE_HZ,
    threshold_dbfs: float = TRIM_THRESHOLD_DBFS,
    window_ms: int = TRIM_WINDOW_MS,
    pad_lead_ms: int = PAD_LEAD_MS,
    pad_trail_ms: int = PAD_TRAIL_MS,
) -> bytes:
    """ตัดความเงียบหัว-ท้ายจาก raw PCM 16-bit LE mono แล้วเติมความเงียบสั้นๆ หัว/ท้าย"""
    if len(pcm) % 2 != 0:
        pcm = pcm[:-1]
    total_samples = len(pcm) // 2
    if total_samples == 0:
        return pcm

    samples = struct.unpack(f"<{total_samples}h", pcm)
    threshold_rms = (10.0 ** (threshold_dbfs / 20.0)) * 32767.0
    window = max(1, int(sample_rate * window_ms / 1000))

    def window_rms(start: int, end: int) -> float:
        count = end - start
        if count <= 0:
            return 0.0
        sq_sum = 0
        for s in samples[start:end]:
            sq_sum += s * s
        return math.sqrt(sq_sum / count)

    first_active: int | None = None
    for start in range(0, total_samples, window):
        end = min(total_samples, start + window)
        if window_rms(start, end) >= threshold_rms:
            first_active = start
            break

    if first_active is None:
        raise ValueError("ข้อมูลเสียงเงียบทั้งคลิป (ไม่พบสัญญาณเสียงเหนือ threshold)")

    last_active = total_samples
    for end in range(total_samples, first_active, -window):
        start = max(first_active, end - window)
        if window_rms(start, end) >= threshold_rms:
            last_active = end
            break

    trimmed = pcm[first_active * 2 : last_active * 2]
    lead_pad = b"\x00\x00" * max(0, int(sample_rate * pad_lead_ms / 1000))
    trail_pad = b"\x00\x00" * max(0, int(sample_rate * pad_trail_ms / 1000))
    return lead_pad + trimmed + trail_pad


def pcm16_to_wav(pcm: bytes, sample_rate: int = SAMPLE_RATE_HZ) -> bytes:
    """ห่อ raw PCM 16-bit LE mono ด้วย WAV header มาตรฐาน 44 bytes"""
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(CHANNELS)
        w.setsampwidth(SAMPLE_WIDTH_BYTES)
        w.setframerate(sample_rate)
        w.writeframes(pcm)
    return buf.getvalue()


def verify_wav(data: bytes, clip: dict) -> float:
    with wave.open(io.BytesIO(data), "rb") as w:
        channels = w.getnchannels()
        width = w.getsampwidth()
        rate = w.getframerate()
        frames = w.getnframes()
    if channels != CHANNELS or width != SAMPLE_WIDTH_BYTES:
        raise SystemExit(f"{clip['key']}: คลิปต้องเป็น PCM mono 16-bit (ได้ {channels}ch {width * 8}bit)")
    if rate != SAMPLE_RATE_HZ:
        raise SystemExit(f"{clip['key']}: sample rate ต้อง {SAMPLE_RATE_HZ} Hz (ได้ {rate})")
    if frames < 1000:
        raise SystemExit(f"{clip['key']}: คลิปสั้นเกินไป ({frames} เฟรม)")
    seconds = frames / rate
    if not (MIN_CLIP_S <= seconds <= MAX_CLIP_S):
        raise SystemExit(f"{clip['key']}: ความยาวคลิปผิดปกติ ({seconds:.2f} วิ) — ควรอยู่ระหว่าง {MIN_CLIP_S}–{MAX_CLIP_S} วิ")
    return seconds


# ---------------------------------------------------------------- Gemini TTS


def read_api_key(path: str | None) -> str:
    if path:
        file_path = Path(os.path.expandvars(os.path.expanduser(path)))
        if not file_path.is_file():
            raise SystemExit(f"ไม่พบไฟล์คีย์: {file_path}")
        if file_path.name.lower() == "key.md":
            raise SystemExit("ห้ามอ่านไฟล์ key.md ตามนโยบายความลับ — ให้ใช้ไฟล์คีย์ชั่วคราวแยกแทน")
        text = file_path.read_text(encoding="utf-8-sig").strip()
    else:
        text = (os.environ.get("GEMINI_API_KEY") or "").strip()
        if not text:
            raise SystemExit("ต้องระบุ --credentials <ไฟล์คีย์ชั่วคราว> หรือตั้ง env GEMINI_API_KEY")
    if not text:
        raise SystemExit("ไฟล์คีย์ว่าง")
    if text.startswith("{"):
        raise SystemExit("ไฟล์นี้เป็น JSON — Gemini TTS ใช้ API key แบบข้อความล้วน (ส่ง header x-goog-api-key)")
    # กันคีย์หลุดผ่าน stdout/log: บอกเฉพาะความยาว
    if len(text) < 20:
        raise SystemExit(f"คีย์สั้นเกินไป ({len(text)} ตัวอักษร) — คาดว่าเป็น Gemini API key")
    return text


def synthesize_gemini_tts(api_key: str, manifest: dict, text: str, voice_name_override: str | None = None) -> bytes:
    voice = manifest["voice"]
    model = voice["model"]
    voice_name = voice_name_override or voice["voiceName"]
    style_prompt = (voice.get("stylePrompt") or "").strip()
    prompt_text = f"{style_prompt}\n{text}" if style_prompt else text
    url = GEMINI_TTS_URL_TEMPLATE.format(model=model)

    body = json.dumps(
        {
            "contents": [
                {
                    "parts": [{"text": prompt_text}],
                }
            ],
            "generationConfig": {
                "responseModalities": ["AUDIO"],
                "speechConfig": {
                    "voiceConfig": {
                        "prebuiltVoiceConfig": {
                            "voiceName": voice_name,
                        }
                    }
                },
            },
        }
    ).encode("utf-8")

    request = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={"Content-Type": "application/json; charset=utf-8", KEY_HEADER: api_key},
    )
    last_error = ""
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            with urllib.request.urlopen(request, timeout=90) as response:
                payload = json.loads(response.read().decode("utf-8"))
            candidates = payload.get("candidates") or []
            if not candidates:
                raise ValueError("ไม่มี candidates ในผลตอบกลับจาก Gemini TTS")
            parts = ((candidates[0].get("content") or {}).get("parts")) or []
            inline_data = None
            for part in parts:
                if "inlineData" in part and part["inlineData"].get("data"):
                    inline_data = part["inlineData"]
                    break
            if not inline_data:
                raise ValueError("ไม่พบ inlineData.data ในผลตอบกลับจาก Gemini TTS")
            mime_type = str(inline_data.get("mimeType") or "")
            raw_bytes = base64.b64decode(inline_data["data"], validate=True)
            if not raw_bytes:
                raise ValueError("ข้อมูลเสียงว่าง")
            # ถ้า API ส่ง WAV มาแล้ว ให้แกะเฉพาะ PCM frames ก่อน trim; ถ้าเป็น raw PCM (audio/L16;codec=pcm;rate=24000) ใช้ได้เลย
            if raw_bytes[:4] == b"RIFF":
                with wave.open(io.BytesIO(raw_bytes), "rb") as w:
                    rate = w.getframerate()
                    if w.getnchannels() != CHANNELS or w.getsampwidth() != SAMPLE_WIDTH_BYTES or rate != SAMPLE_RATE_HZ:
                        raise ValueError(f"รูปแบบ WAV ไม่ตรง: {w.getnchannels()}ch {w.getsampwidth() * 8}bit {rate}Hz")
                    pcm = w.readframes(w.getnframes())
            else:
                if mime_type and "rate=" in mime_type.lower():
                    m = re.search(r"rate=(\d+)", mime_type, re.IGNORECASE)
                    if m and int(m.group(1)) != SAMPLE_RATE_HZ:
                        raise ValueError(f"sample rate จาก Gemini TTS ไม่ตรง {SAMPLE_RATE_HZ} Hz: {mime_type}")
                pcm = raw_bytes
            trimmed_pcm = trim_silence_pcm16(pcm, sample_rate=SAMPLE_RATE_HZ)
            return pcm16_to_wav(trimmed_pcm, sample_rate=SAMPLE_RATE_HZ)
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")[:300]
            last_error = f"HTTP {e.code}: {detail}"
            if e.code in RETRY_STATUS and attempt < MAX_ATTEMPTS:
                wait_s = min(65, 18 * attempt) if e.code == 429 else 2 ** attempt
                print(f"  retry {attempt}/{MAX_ATTEMPTS - 1} in {wait_s}s ({e.code})", flush=True)
                time.sleep(wait_s)
                continue
            raise SystemExit(f"เรียก Gemini TTS ไม่สำเร็จ ({last_error})")
        except (urllib.error.URLError, TimeoutError, ValueError, KeyError) as e:
            last_error = f"{type(e).__name__}: {e}"
            if attempt < MAX_ATTEMPTS:
                time.sleep(2 ** attempt)
                continue
            raise SystemExit(f"เรียก Gemini TTS ไม่สำเร็จ ({last_error})")
    raise SystemExit(f"เรียก Gemini TTS ไม่สำเร็จ ({last_error})")


def run_preview(manifest: dict, clips: list[dict], api_key: str, voices_arg: str) -> int:
    voices = [v.strip() for v in voices_arg.split(",") if v.strip()]
    if not voices:
        raise SystemExit("ต้องระบุรายชื่อเสียงใน --voices อย่างน้อย 1 เสียง")
    clips_by_key = {c["key"]: c for c in clips}
    preview_clips = []
    for k in PREVIEW_KEYS:
        if k not in clips_by_key:
            raise SystemExit(f"ไม่พบคลิป preview ใน manifest: {k}")
        preview_clips.append(clips_by_key[k])

    out_root = Path(os.environ.get("TEMP") or tempfile.gettempdir()) / "tc-tts-preview"
    print(f"preview output: {out_root}")
    for voice_name in voices:
        voice_dir = out_root / voice_name
        voice_dir.mkdir(parents=True, exist_ok=True)
        for clip in preview_clips:
            wav_data = synthesize_gemini_tts(api_key, manifest, clip["text"], voice_name_override=voice_name)
            seconds = verify_wav(wav_data, clip)
            target = voice_dir / clip["file_name"]
            target.write_bytes(wav_data)
            print(f"  [{voice_name}] wrote {target} ({seconds:.2f}s, {len(wav_data)} bytes)")
            time.sleep(0.25)
    print(f"preview done: {len(voices)} voices x {len(preview_clips)} clips -> {out_root}")
    return 0


# ---------------------------------------------------------------- check / main


def check(root: Path, manifest: dict, clips: list[dict]) -> list[str]:
    problems: list[str] = []
    res_dir = root / manifest["output"]["resDir"]
    for clip in clips:
        path = res_dir / clip["file_name"]
        if not path.is_file():
            problems.append(f"ไม่มีไฟล์ {path.relative_to(root).as_posix()}")
            continue
        if path.stat().st_size <= 44:
            problems.append(f"ไฟล์ว่าง {path.relative_to(root).as_posix()}")
            continue
        try:
            with wave.open(str(path), "rb") as w:
                if (w.getnchannels(), w.getsampwidth(), w.getframerate()) != (CHANNELS, SAMPLE_WIDTH_BYTES, SAMPLE_RATE_HZ):
                    problems.append(
                        f"รูปแบบไฟล์ไม่ตรง {clip['key']}: "
                        f"{w.getnchannels()}ch {w.getsampwidth() * 8}bit {w.getframerate()}Hz"
                    )
                    continue
                seconds = w.getnframes() / w.getframerate()
                if not (MIN_CLIP_S <= seconds <= MAX_CLIP_S):
                    problems.append(f"ความยาวผิดปกติ {clip['key']}: {seconds:.2f} วิ")
        except wave.Error as e:
            problems.append(f"อ่าน WAV ไม่ได้ {clip['key']}: {e}")
    keys_file = root / manifest["output"]["keysFile"]
    catalog_file = root / manifest["output"]["catalogFile"]
    if not keys_file.is_file() or keys_file.read_text(encoding="utf-8") != render_keys(manifest, clips):
        problems.append(f"{keys_file.relative_to(root).as_posix()} ไม่ตรง manifest — รันสคริปต์ใหม่โดยไม่ใส่ --check")
    if not catalog_file.is_file() or catalog_file.read_text(encoding="utf-8") != render_catalog(manifest, clips, res_dir):
        problems.append(f"{catalog_file.relative_to(root).as_posix()} ไม่ตรง manifest — รันสคริปต์ใหม่โดยไม่ใส่ --check")
    expected_files = {clip["file_name"] for clip in clips}
    prefix = manifest["output"]["filePrefix"]
    for path in sorted(res_dir.glob(f"{prefix}*.wav")):
        if path.name not in expected_files:
            problems.append(f"คลิปเกิน manifest (ลบหรือเพิ่มใน clips.json): {path.relative_to(root).as_posix()}")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser(description="สร้างคลิปเสียงพูดเตือนด้วย Gemini TTS + ไฟล์ Kotlin (Story 23)")
    parser.add_argument("--credentials", help="ไฟล์ Gemini API key แบบข้อความล้วน (หรือใช้ env GEMINI_API_KEY)")
    parser.add_argument("--check", action="store_true", help="ตรวจไฟล์กับ manifest เท่านั้น (ไม่เรียกเครือข่าย)")
    parser.add_argument("--force", action="store_true", help="สร้างใหม่ทุกไฟล์ แม้มีอยู่แล้ว")
    parser.add_argument("--only", help="สร้างเฉพาะคีย์ที่ระบุ (คั่นด้วยจุลภาค)")
    parser.add_argument("--sync-kotlin", action="store_true", help="สร้างเฉพาะ VoiceClipKeys.kt และ VoiceClipCatalog.kt ตาม WAV ที่มีอยู่จริง (ไม่เรียก TTS)")
    parser.add_argument("--preview", action="store_true", help="สร้าง 3 คลิปทดสอบเทียบเสียงลง %TEMP%\\tc-tts-preview\\<voice>\\")
    parser.add_argument("--voices", default=DEFAULT_PREVIEW_VOICES, help=f"รายชื่อเสียงสำหรับ --preview คั่นด้วยจุลภาค (ค่าเริ่ม: {DEFAULT_PREVIEW_VOICES})")
    parser.add_argument("--delay", type=float, default=0.25, help="หน่วงเวลาระหว่างคำขอ (วินาที, ค่าเริ่ม: 0.25)")
    args = parser.parse_args()

    root = Path(__file__).resolve().parents[2]
    try:
        manifest = load_manifest(root)
    except ManifestError as e:
        print(f"manifest ผิด: {e}", file=sys.stderr)
        return 2
    clips = prepare(manifest)

    if args.check:
        problems = check(root, manifest, clips)
        if problems:
            for problem in problems:
                print(f"FAIL {problem}", file=sys.stderr)
            return 1
        print(f"OK {len(clips)} คลิป ตรง manifest · ตัวอักษรรวม {total_chars(clips)}")
        return 0

    if args.preview:
        api_key = read_api_key(args.credentials)
        return run_preview(manifest, clips, api_key, args.voices)

    res_dir = root / manifest["output"]["resDir"]
    res_dir.mkdir(parents=True, exist_ok=True)
    written = skipped = 0
    if not args.sync_kotlin:
        only = {k.strip() for k in args.only.split(",")} if args.only else None
        api_key = None
        for clip in clips:
            if only is not None and clip["key"] not in only:
                continue
            path = res_dir / clip["file_name"]
            if path.is_file() and path.stat().st_size > 44 and not args.force:
                skipped += 1
                continue
            if api_key is None:
                api_key = read_api_key(args.credentials)
            wav_data = synthesize_gemini_tts(api_key, manifest, clip["text"])
            seconds = verify_wav(wav_data, clip)
            path.write_bytes(wav_data)
            written += 1
            print(f"wrote {path.relative_to(root).as_posix()} ({seconds:.2f}s, {len(wav_data)} bytes)", flush=True)
            time.sleep(max(0.0, args.delay))

    keys_file = root / manifest["output"]["keysFile"]
    catalog_file = root / manifest["output"]["catalogFile"]
    keys_file.write_text(render_keys(manifest, clips), encoding="utf-8")
    catalog_file.write_text(render_catalog(manifest, clips, res_dir), encoding="utf-8")
    print(
        f"done: {written} สร้างใหม่, {skipped} ข้ามของเดิม · "
        f"{len(clips)} คลิป · ตัวอักษรรวม {total_chars(clips)} · "
        f"{keys_file.name}, {catalog_file.name}"
    )
    if args.sync_kotlin:
        return 0
    problems = check(root, manifest, clips)
    if problems:
        for problem in problems:
            print(f"FAIL {problem}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
