# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "ephem==4.2.1",
# ]
# ///
"""Generate precomputed Chinese lunar calendar & 24 solar terms table (1992-2100, UTC+8).

Uses ephem 4.2.1 (MIT) at Beijing time (UTC+8) per GB/T 33661-2017 rules:
- New moon date in UTC+8 is day 1 (初一).
- Winter solstice (冬至, solar longitude 270 deg) always falls in month 11.
- Between two consecutive winter solstice months (sui), if there are 13 lunar months,
  the first month without a major solar term (中氣, solar longitude multiple of 30 deg)
  is the leap month (閏月) and repeats the preceding month's number.

Run:
    uv run tools/chinese-table/generate.py
Optional verification against local HKO text tables (T1992e.txt..T2100e.txt):
    uv run tools/chinese-table/generate.py --verify-hko-dir <path-to-hko-text-dir>
"""

from __future__ import annotations

import argparse
import bisect
import math
import re
from datetime import date
from pathlib import Path

import ephem

assert ephem.__version__ == "4.2.1", f"Expected ephem 4.2.1, got {ephem.__version__}"

EPOCH = date(1970, 1, 1)
FIRST_DATE = date(1992, 1, 1)
LAST_DATE = date(2100, 12, 31)

# 24 solar terms starting from Xiaohan (solar longitude 285 deg, k = 0)
SOLAR_TERM_NAMES = [
    "XIAOHAN",      # 0  285 小寒
    "DAHAN",        # 1  300 大寒 (中氣)
    "LICHUN",       # 2  315 立春
    "YUSHUI",       # 3  330 雨水 (中氣)
    "JINGZHE",      # 4  345 驚蟄
    "CHUNFEN",      # 5    0 春分 (中氣)
    "QINGMING",     # 6   15 清明
    "GUYU",         # 7   30 穀雨 (中氣)
    "LIXIA",        # 8   45 立夏
    "XIAOMAN",      # 9   60 小滿 (中氣)
    "MANGZHONG",    # 10  75 芒種
    "XIAZHI",       # 11  90 夏至 (中氣)
    "XIAOSHU",      # 12 105 小暑
    "DASHU",        # 13 120 大暑 (中氣)
    "LIQIU",        # 14 135 立秋
    "CHUSHU",       # 15 150 處暑 (中氣)
    "BAILU",        # 16 165 白露
    "QIUFEN",       # 17 180 秋分 (中氣)
    "HANLU",        # 18 195 寒露
    "SHUANGJIANG",  # 19 210 霜降 (中氣)
    "LIDONG",       # 20 225 立冬
    "XIAOXUE",      # 21 240 小雪 (中氣)
    "DAXUE",        # 22 255 大雪
    "DONGZHI",      # 23 270 冬至 (中氣)
]

HKO_TERM_MAP = {
    "Moderate Cold": 0,
    "Severe Cold": 1,
    "Spring Commences": 2,
    "Spring Showers": 3,
    "Insects Waken": 4,
    "Vernal Equinox": 5,
    "Bright & Clear": 6,
    "Corn Rain": 7,
    "Summer Commences": 8,
    "Corn Forms": 9,
    "Corn on Ear": 10,
    "Summer Solstice": 11,
    "Moderate Heat": 12,
    "Great Heat": 13,
    "Autumn Commences": 14,
    "End of Heat": 15,
    "White Dew": 16,
    "Autumnal Equinox": 17,
    "Cold Dew": 18,
    "Frost": 19,
    "Winter Commences": 20,
    "Light Snow": 21,
    "Heavy Snow": 22,
    "Winter Solstice": 23,
}


def to_epoch_day(d: date) -> int:
    return (d - EPOCH).days


def beijing_date(dt: ephem.Date) -> date:
    return ephem.Date(dt + 8.0 / 24.0).datetime().date()


def sun_ecliptic_lon_deg(t: ephem.Date) -> float:
    sun = ephem.Sun(t)
    ecl = ephem.Ecliptic(ephem.Equatorial(sun.g_ra, sun.g_dec, epoch=t))
    return math.degrees(ecl.lon) % 360.0


def solar_term_ut(year: int, k: int) -> ephem.Date:
    target_lon = (285.0 + 15.0 * k) % 360.0
    t = ephem.Date((year, 1, 5)) + k * 15.2184
    diff = 0.0
    for _ in range(8):
        diff = (target_lon - sun_ecliptic_lon_deg(t) + 180.0) % 360.0 - 180.0
        t = ephem.Date(t + diff * 365.2422 / 360.0)
    assert abs(diff) < 1e-6, f"Solar term did not converge for {year} k={k}: diff={diff}"
    return t


def compute_tables():
    # Compute new moons from Nov 1990 through Mar 2102 so both ends have full sui brackets
    new_moons: list[date] = []
    t = ephem.Date("1990/11/1")
    end_t = ephem.Date("2102/3/1")
    while t < end_t:
        t = ephem.next_new_moon(t)
        new_moons.append(beijing_date(t))
        t = ephem.Date(t + 1)

    # Major solar terms (中氣, odd k: 1, 3, ..., 23) and all 24 solar terms
    zhongqi_dates: set[date] = set()
    winter_solstices: dict[int, date] = {}
    solar_terms_1992_2100: list[tuple[date, int]] = []

    for y in range(1990, 2103):
        for k in range(24):
            d = beijing_date(solar_term_ut(y, k))
            if k % 2 == 1:
                zhongqi_dates.add(d)
            if k == 23:
                winter_solstices[y] = d
            if 1992 <= y <= 2100:
                solar_terms_1992_2100.append((d, k))

    # Label every lunar month from sui 1990-1991 through sui 2100-2101
    month_labels: dict[date, tuple[int, bool]] = {}
    for y in range(1991, 2102):
        i0 = bisect.bisect_right(new_moons, winter_solstices[y - 1]) - 1
        i1 = bisect.bisect_right(new_moons, winter_solstices[y]) - 1
        sui_len = i1 - i0
        assert sui_len in (12, 13), f"Unexpected sui length {sui_len} in {y}"
        has_leap = sui_len == 13
        month_num = 11
        for i in range(i0, i1):
            start_d = new_moons[i]
            next_d = new_moons[i + 1]
            has_zq = any(start_d <= zq < next_d for zq in zhongqi_dates if abs((zq - start_d).days) < 32)
            if i > i0:
                if has_leap and not has_zq:
                    has_leap = False
                    month_labels[start_d] = (month_num, True)
                    continue
                month_num = (month_num % 12) + 1
            month_labels[start_d] = (month_num, False)
        assert not has_leap, f"Unassigned leap month in 13-month sui {y}"

    # Select all months overlapping [FIRST_DATE, LAST_DATE], plus one sentinel end date
    first_idx = bisect.bisect_right(new_moons, FIRST_DATE) - 1
    last_idx = bisect.bisect_right(new_moons, LAST_DATE) - 1

    months: list[tuple[date, int, bool]] = []
    for i in range(first_idx, last_idx + 1):
        start_d = new_moons[i]
        m_num, is_leap = month_labels[start_d]
        length = (new_moons[i + 1] - start_d).days
        assert length in (29, 30), f"Unexpected lunar month length {length} at {start_d}"
        months.append((start_d, m_num, is_leap))
    sentinel_end = new_moons[last_idx + 1]

    solar_terms_1992_2100.sort()
    assert len(solar_terms_1992_2100) == 109 * 24, len(solar_terms_1992_2100)
    return months, sentinel_end, solar_terms_1992_2100


def verify_against_hko(hko_dir: Path, months, sentinel_end, solar_terms) -> None:
    starts = [m[0] for m in months] + [sentinel_end]
    metas = [(m[1], m[2]) for m in months]
    term_by_date = {d: k for d, k in solar_terms}

    day_mismatches = []
    month_mismatches = []
    leap_mismatches = []
    term_mismatches = []
    total_days = 0
    total_terms = 0
    prev_hko_month: int | None = None

    for y in range(1992, 2101):
        p = hko_dir / f"T{y}e.txt"
        assert p.exists(), f"Missing HKO text file: {p}"
        for line in p.read_text(encoding="utf-8", errors="replace").splitlines():
            norm = re.sub(r"lunar month", "Lunar Month", line, flags=re.I)
            m = re.match(r"(\d+)/(\d+)/(\d+)\s+(\S+(?: Lunar Month)?)\s+(\w+day)\s*(.*)", norm)
            if not m:
                continue
            d = date(int(m[1]), int(m[2]), int(m[3]))
            hko_lunar = m[4].strip()
            hko_term = m[6].strip()

            idx = bisect.bisect_right(starts, d) - 1
            assert 0 <= idx < len(metas), f"Out of range: {d}"
            month_num, is_leap = metas[idx]
            lunar_day = (d - starts[idx]).days + 1
            total_days += 1

            if "Lunar Month" in hko_lunar:
                m_num = re.search(r"(\d+)", hko_lunar)
                assert m_num is not None, f"Could not parse month number from {hko_lunar!r} at {d}"
                expected_month = int(m_num.group(1))
                expected_leap = prev_hko_month == expected_month
                if lunar_day != 1 or month_num != expected_month:
                    month_mismatches.append((str(d), hko_lunar, (month_num, is_leap, lunar_day)))
                if is_leap != expected_leap:
                    leap_mismatches.append((str(d), expected_month, expected_leap, is_leap))
                prev_hko_month = expected_month
            else:
                expected_day = int(hko_lunar)
                if lunar_day != expected_day:
                    day_mismatches.append((str(d), hko_lunar, (month_num, is_leap, lunar_day)))

            if hko_term:
                total_terms += 1
                expected_k = HKO_TERM_MAP.get(hko_term)
                actual_k = term_by_date.get(d)
                if expected_k is None or expected_k != actual_k:
                    term_mismatches.append((str(d), hko_term, expected_k, actual_k))
            elif d in term_by_date:
                term_mismatches.append((str(d), "(none in HKO)", None, term_by_date[d]))

    print(f"HKO 1992-2100 verification: days={total_days}, solar_terms={total_terms}")
    print(f"  day mismatches:   {len(day_mismatches)}")
    print(f"  month mismatches: {len(month_mismatches)}")
    print(f"  leap mismatches:  {len(leap_mismatches)}")
    print(f"  term mismatches:  {len(term_mismatches)}")
    assert total_days == (LAST_DATE - FIRST_DATE).days + 1, f"Expected 39812 days, got {total_days}"
    assert total_terms == 2616, f"Expected 2616 solar terms, got {total_terms}"
    assert not day_mismatches, day_mismatches[:5]
    assert not month_mismatches, month_mismatches[:5]
    assert not leap_mismatches, leap_mismatches[:5]
    assert not term_mismatches, term_mismatches[:5]
    print("HKO 1992-2100 verification PASSED (0 mismatches across 39,812 days, leap months, and 2,616 solar terms).")


def format_array(values: list[int], per_line: int = 12) -> str:
    lines = []
    for i in range(0, len(values), per_line):
        chunk = ", ".join(str(v) for v in values[i : i + per_line])
        lines.append(f"        {chunk},")
    return "\n".join(lines)


def write_kotlin(output_path: Path, months, sentinel_end, solar_terms, hko_verified: bool) -> None:
    start_days = [to_epoch_day(m[0]) for m in months] + [to_epoch_day(sentinel_end)]
    # Positive 1..12 = regular month; negative -1..-12 = leap month (閏月)
    packed_meta = [(-m[1] if m[2] else m[1]) for m in months]
    term_days = [to_epoch_day(d) for d, _ in solar_terms]
    term_indices = [k for _, k in solar_terms]
    verification_line = (
        "// Verified against Hong Kong Observatory (HKO) conversion tables 1992-2100 (0 mismatches)."
        if hko_verified
        else "// Generated without --verify-hko-dir; run with --verify-hko-dir to verify against HKO."
    )

    content = f"""// GENERATED FILE — DO NOT EDIT BY HAND.
// Regenerate with: uv run tools/chinese-table/generate.py
// Source: astronomical computation with ephem 4.2.1 (MIT) at Beijing time (UTC+8).
{verification_line}

package com.thaicalendar.calendar

internal object ChineseCalendarData {{
    /** 1992-01-01 (พ.ศ. 2535) */
    const val FIRST_EPOCH_DAY: Long = {to_epoch_day(FIRST_DATE)}L

    /** 2100-12-31 (พ.ศ. 2643) */
    const val LAST_EPOCH_DAY: Long = {to_epoch_day(LAST_DATE)}L

    /**
     * Start epoch day (UTC+8 new moon = 初一) of each Chinese lunar month covering
     * 1992-01-01..2100-12-31, plus one trailing sentinel for the end of the final month.
     * Count = {len(start_days)} ({len(months)} months + 1 sentinel).
     */
    val MONTH_START_EPOCH_DAYS: IntArray = intArrayOf(
{format_array(start_days)}
    )

    /**
     * Signed month number for each entry in [MONTH_START_EPOCH_DAYS] (excluding sentinel):
     * positive 1..12 = regular month, negative -1..-12 = leap month (閏月).
     */
    val MONTH_SIGNED_NUMBERS: IntArray = intArrayOf(
{format_array(packed_meta, per_line=16)}
    )

    /**
     * Epoch day (UTC+8) of all 2,616 solar terms (24 ฤดูลักษณ์ × 109 years, 1992..2100), sorted ascending.
     */
    val SOLAR_TERM_EPOCH_DAYS: IntArray = intArrayOf(
{format_array(term_days)}
    )

    /**
     * Ordinal (0..23, matching [SolarTerm.entries] starting from 小寒) for each entry in [SOLAR_TERM_EPOCH_DAYS].
     */
    val SOLAR_TERM_ORDINALS: ByteArray = byteArrayOf(
{format_array(term_indices, per_line=24)}
    )
}}
"""
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(content, encoding="utf-8", newline="\n")
    print(f"Wrote {output_path} ({len(months)} months, {len(solar_terms)} solar terms).")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--output",
        type=Path,
        default=Path(__file__).resolve().parents[2]
        / "calendar/src/main/kotlin/com/thaicalendar/calendar/ChineseCalendarData.kt",
    )
    parser.add_argument("--verify-hko-dir", type=Path, default=None)
    args = parser.parse_args()

    months, sentinel_end, solar_terms = compute_tables()
    hko_verified = args.verify_hko_dir is not None
    if hko_verified:
        verify_against_hko(args.verify_hko_dir, months, sentinel_end, solar_terms)
    write_kotlin(args.output, months, sentinel_end, solar_terms, hko_verified)


if __name__ == "__main__":
    main()
