# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "holidays==0.110",
# ]
# ///
"""Validate ThaiCalendar holiday JSON (schemaVersion=1) and diff against free reference sources.

Compares our calendar-data JSON against:
1. Python `holidays` library (MIT, offline) — Thailand public/government/bank categories
2. Google Calendar public Thai holidays ICS (HTTPS, no API key / no Play Services)
3. ppraserts/thailand-open-data (MIT, GitHub raw JSON, where year exists)

Human review tool only: NEVER modifies the input JSON and NEVER auto-commits.

Usage:
    uv run tools/holidays/check_holidays.py holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json
    uv run tools/holidays/check_holidays.py --offline holidays/src/main/resources/com/thaicalendar/holidays/calendar-data-bundled.json
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.error
import urllib.request
from datetime import date
from pathlib import Path
from typing import Any

import holidays

GOOGLE_TH_ICS_URL = (
    "https://calendar.google.com/calendar/ical/"
    "th.th%23holiday%40group.v.calendar.google.com/public/basic.ics"
)
OPEN_DATA_BASE_URL = (
    "https://raw.githubusercontent.com/ppraserts/thailand-open-data/main/data/holidays"
)

MAX_ICS_BYTES = 2 * 1024 * 1024
MAX_OPEN_DATA_BYTES = 512 * 1024
MAX_INT64 = (1 << 63) - 1

ISO_DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
BE_YEAR_RE = re.compile(r"^\d{4}$")
VALID_YEAR_STATUSES = {"complete", "partial", "missing"}
VALID_LUNAR_TYPES = {"NORMAL", "ATHIKAWAN", "ATHIKAMAT"}
VALID_LUNAR_STATUSES = {"ANNOUNCED", "PROJECTED"}


def validate_catalog(data: Any) -> list[str]:
    """Validate schemaVersion=1 JSON using the same strict rules as HolidayJsonCodec.kt."""
    errors: list[str] = []
    if not isinstance(data, dict):
        return ["Root JSON element must be an object"]

    schema_ver = data.get("schemaVersion")
    if type(schema_ver) is not int or schema_ver != 1:
        errors.append(f"schemaVersion must be integer 1, got {schema_ver!r}")

    data_ver = data.get("dataVersion")
    if type(data_ver) is not int or data_ver <= 0 or data_ver > MAX_INT64:
        errors.append(f"dataVersion must be a positive 64-bit integer, got {data_ver!r}")

    updated_at = data.get("updatedAt")
    if not isinstance(updated_at, str) or not _is_valid_iso_date(updated_at):
        errors.append(f"updatedAt must be a valid YYYY-MM-DD date, got {updated_at!r}")

    years = data.get("years")
    declared_years: dict[int, str] = {}
    if not isinstance(years, dict):
        errors.append("years must be a JSON object")
    else:
        for year_key, info in years.items():
            if not isinstance(year_key, str) or not BE_YEAR_RE.match(year_key):
                errors.append(f"Invalid BE year key in years: {year_key!r}")
                continue
            be_year = int(year_key)
            if not (2400 <= be_year <= 3000):
                errors.append(f"BE year out of range: {be_year}")
                continue
            if not isinstance(info, dict):
                errors.append(f"years[{year_key!r}] must be an object")
                continue
            status = info.get("status")
            if status not in VALID_YEAR_STATUSES:
                errors.append(f"years[{year_key!r}].status invalid: {status!r}")
                continue
            note = info.get("note")
            if note is not None and not isinstance(note, str):
                errors.append(f"years[{year_key!r}].note must be a string")
            declared_years[be_year] = status

    raw_holidays = data.get("holidays")
    seen_dates: set[str] = set()
    holiday_count_by_be_year: dict[int, int] = {}
    if not isinstance(raw_holidays, list):
        errors.append("holidays must be a JSON array")
    else:
        for idx, item in enumerate(raw_holidays):
            ctx = f"holidays[{idx}]"
            if not isinstance(item, dict):
                errors.append(f"{ctx} must be an object")
                continue
            d_str = item.get("date")
            if not isinstance(d_str, str) or not _is_valid_iso_date(d_str):
                errors.append(f"{ctx}.date invalid: {d_str!r}")
                continue
            if d_str in seen_dates:
                errors.append(f"Duplicate holiday date: {d_str}")
            seen_dates.add(d_str)

            name = item.get("name")
            if not isinstance(name, str) or not name.strip():
                errors.append(f"{ctx}.name must be a non-blank string")

            gov = item.get("gov")
            bank = item.get("bank")
            if type(gov) is not bool or type(bank) is not bool:
                errors.append(f"{ctx}.gov and .bank must be booleans")
            elif not gov and not bank:
                errors.append(f"{ctx} must have gov=true or bank=true (date={d_str})")

            sub = item.get("substitute", False)
            if sub is not None and type(sub) is not bool:
                errors.append(f"{ctx}.substitute must be a boolean or null")

            be_year = int(d_str[:4]) + 543
            if declared_years.get(be_year) not in {"complete", "partial"}:
                errors.append(f"{ctx} date {d_str} (BE {be_year}) not declared as complete/partial in years")
            else:
                holiday_count_by_be_year[be_year] = holiday_count_by_be_year.get(be_year, 0) + 1

        for be_year, status in declared_years.items():
            if status in {"complete", "partial"} and holiday_count_by_be_year.get(be_year, 0) == 0:
                errors.append(f"years['{be_year}'] is declared as {status} but contains 0 holidays")

    lunar = data.get("thaiLunarYearTypes", [])
    if lunar is not None:
        if not isinstance(lunar, list):
            errors.append("thaiLunarYearTypes must be a JSON array")
        else:
            seen_be_years: set[int] = set()
            for idx, item in enumerate(lunar):
                ctx = f"thaiLunarYearTypes[{idx}]"
                if not isinstance(item, dict):
                    errors.append(f"{ctx} must be an object")
                    continue
                be_year = item.get("beYear")
                if type(be_year) is not int or not (2535 <= be_year <= 3000):
                    errors.append(f"{ctx}.beYear invalid: {be_year!r}")
                elif be_year in seen_be_years:
                    errors.append(f"Duplicate beYear in thaiLunarYearTypes: {be_year}")
                else:
                    seen_be_years.add(be_year)
                if item.get("type") not in VALID_LUNAR_TYPES:
                    errors.append(f"{ctx}.type invalid: {item.get('type')!r}")
                if item.get("status") not in VALID_LUNAR_STATUSES:
                    errors.append(f"{ctx}.status invalid: {item.get('status')!r}")

    return errors


def _is_valid_iso_date(value: str) -> bool:
    if not ISO_DATE_RE.match(value):
        return False
    try:
        date.fromisoformat(value)
        return True
    except ValueError:
        return False


def _read_bounded(resp: Any, max_bytes: int) -> bytes:
    content_length = resp.headers.get("Content-Length") if hasattr(resp, "headers") else None
    if content_length is not None:
        try:
            if int(content_length) > max_bytes:
                raise ValueError(f"Response exceeds {max_bytes} bytes")
        except ValueError as exc:
            if "exceeds" in str(exc):
                raise
    chunks: list[bytes] = []
    total = 0
    while True:
        chunk = resp.read(8192)
        if not chunk:
            break
        total += len(chunk)
        if total > max_bytes:
            raise ValueError(f"Response exceeds {max_bytes} bytes")
        chunks.append(chunk)
    return b"".join(chunks)


def fetch_python_holidays(gregorian_year: int) -> dict[str, str]:
    th = holidays.country_holidays(
        "TH",
        years=[gregorian_year],
        categories=("public", "government", "bank"),
        language="th",
    )
    return {d.isoformat(): name for d, name in sorted(th.items())}


def fetch_google_ics(years: set[int], timeout: float) -> tuple[dict[int, dict[str, str]] | None, str | None]:
    try:
        req = urllib.request.Request(
            GOOGLE_TH_ICS_URL,
            headers={"User-Agent": "ThaiCalendar-HolidayChecker/1"},
        )
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw_bytes = _read_bounded(resp, MAX_ICS_BYTES)
            text = raw_bytes.decode("utf-8", errors="replace")
    except (urllib.error.URLError, TimeoutError, OSError, ValueError) as exc:
        return None, f"{type(exc).__name__}: {exc}"

    # Unfold folded ICS lines (RFC 5545)
    unfolded = re.sub(r"\r?\n[ \t]", "", text)
    by_year: dict[int, dict[str, str]] = {y: {} for y in years}
    in_event = False
    cur_date: str | None = None
    cur_summary: str | None = None

    for line in unfolded.splitlines():
        if line == "BEGIN:VEVENT":
            in_event = True
            cur_date = None
            cur_summary = None
        elif line == "END:VEVENT":
            if in_event and cur_date and cur_summary:
                y = int(cur_date[:4])
                if y in by_year:
                    by_year[y][cur_date] = cur_summary
            in_event = False
        elif in_event:
            if line.startswith("DTSTART"):
                raw_val = line.split(":", 1)[-1].strip()
                if len(raw_val) >= 8 and raw_val[:8].isdigit():
                    cur_date = f"{raw_val[0:4]}-{raw_val[4:6]}-{raw_val[6:8]}"
            elif line.startswith("SUMMARY"):
                cur_summary = line.split(":", 1)[-1].strip()

    return by_year, None


def fetch_open_data(
    gregorian_year: int,
    timeout: float,
) -> tuple[dict[str, dict[str, Any]] | None, set[str], str | None]:
    combined: dict[str, dict[str, Any]] = {}
    fetched_sectors: set[str] = set()
    last_err: str | None = None
    for suffix, flag_key in (("public", "gov"), ("bank", "bank")):
        url = f"{OPEN_DATA_BASE_URL}/{gregorian_year}-{suffix}.json"
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "ThaiCalendar-HolidayChecker/1"})
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                raw_bytes = _read_bounded(resp, MAX_OPEN_DATA_BYTES)
                payload = json.loads(raw_bytes.decode("utf-8"))
        except urllib.error.HTTPError as exc:
            last_err = f"HTTP {exc.code} for {url}"
            continue
        except (urllib.error.URLError, TimeoutError, OSError, UnicodeDecodeError, json.JSONDecodeError, ValueError) as exc:
            return None, fetched_sectors, f"{type(exc).__name__}: {exc}"

        if isinstance(payload, list):
            entries = payload
        elif isinstance(payload, dict):
            raw_entries = payload.get("holidays")
            if raw_entries is None:
                entries = []
            elif isinstance(raw_entries, list):
                entries = raw_entries
            else:
                return None, fetched_sectors, f"Unexpected 'holidays' field type in {url}"
        else:
            return None, fetched_sectors, f"Unexpected JSON root type in {url}"

        fetched_sectors.add(flag_key)
        for entry in entries:
            if isinstance(entry, dict) and isinstance(entry.get("date"), str):
                d = entry["date"]
                name = entry.get("nameTh") or entry.get("name") or entry.get("nameEn") or ""
                if d not in combined:
                    combined[d] = {"name": name, "gov": False, "bank": False}
                elif not combined[d]["name"] and name:
                    combined[d]["name"] = name
                combined[d][flag_key] = True

    if not fetched_sectors:
        return None, fetched_sectors, last_err or f"No dataset for {gregorian_year}"
    return combined, fetched_sectors, None


def print_diff(source_name: str, ours: dict[str, dict[str, Any]], ref: dict[str, str]) -> None:
    only_ours = sorted(set(ours.keys()) - set(ref.keys()))
    only_ref = sorted(set(ref.keys()) - set(ours.keys()))
    both = len(set(ours.keys()) & set(ref.keys()))
    print(f"  vs {source_name}: matched={both}, only_in_ours={len(only_ours)}, only_in_ref={len(only_ref)}")
    for d in only_ours:
        item = ours[d]
        flags = _format_flags(item)
        print(f"    + OURS ONLY : {d} | {item['name']} ({flags})")
    for d in only_ref:
        print(f"    - REF  ONLY : {d} | {ref[d]}")


def print_open_data_diff(
    ours: dict[str, dict[str, Any]],
    ref: dict[str, dict[str, Any]],
    fetched_sectors: set[str],
) -> None:
    only_ours = sorted(set(ours.keys()) - set(ref.keys()))
    only_ref = sorted(set(ref.keys()) - set(ours.keys()))
    matched_dates = sorted(set(ours.keys()) & set(ref.keys()))
    flag_diffs: list[str] = []
    if fetched_sectors == {"gov", "bank"}:
        for d in matched_dates:
            o = ours[d]
            r = ref[d]
            if bool(o["gov"]) != bool(r["gov"]) or bool(o["bank"]) != bool(r["bank"]):
                flag_diffs.append(
                    f"    ~ FLAG DIFF : {d} | {o['name']} | "
                    f"ours=({_format_flags(o)}) vs ref=({_format_flags(r)})"
                )
    print(
        f"  vs ppraserts/thailand-open-data (MIT): matched={len(matched_dates)}, "
        f"only_in_ours={len(only_ours)}, only_in_ref={len(only_ref)}, flag_diffs={len(flag_diffs)}"
    )
    for d in only_ours:
        item = ours[d]
        print(f"    + OURS ONLY : {d} | {item['name']} ({_format_flags(item)})")
    for d in only_ref:
        item = ref[d]
        print(f"    - REF  ONLY : {d} | {item['name']} ({_format_flags(item)})")
    for line in flag_diffs:
        print(line)


def _format_flags(item: dict[str, Any]) -> str:
    parts = []
    if item.get("gov"):
        parts.append("gov")
    if item.get("bank"):
        parts.append("bank")
    if item.get("substitute"):
        parts.append("sub")
    return ",".join(parts)


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    parser = argparse.ArgumentParser(
        description="Validate ThaiCalendar holiday JSON and compare against free reference sources.",
    )
    parser.add_argument("json_path", type=Path, help="Path to calendar-data JSON file")
    parser.add_argument(
        "--offline",
        action="store_true",
        help="Skip network sources (Google ICS and thailand-open-data) and compare against Python holidays only",
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=10.0,
        help="HTTP timeout in seconds for optional online reference sources (default: 10)",
    )
    args = parser.parse_args()

    if not args.json_path.is_file():
        print(f"ERROR: File not found: {args.json_path}", file=sys.stderr)
        return 2

    try:
        raw_text = args.json_path.read_text(encoding="utf-8-sig")
        if "\uFFFD" in raw_text:
            print("ERROR: Input JSON contains U+FFFD replacement character (invalid UTF-8)", file=sys.stderr)
            return 1
        data = json.loads(raw_text)
    except (json.JSONDecodeError, UnicodeDecodeError, OSError) as exc:
        print(f"ERROR: Could not read/parse JSON: {exc}", file=sys.stderr)
        return 1

    errors = validate_catalog(data)
    if errors:
        print("SCHEMA VALIDATION FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(
        f"Schema OK: {args.json_path} "
        f"(schemaVersion={data['schemaVersion']}, dataVersion={data['dataVersion']}, updatedAt={data['updatedAt']})"
    )

    by_year: dict[int, dict[str, dict[str, Any]]] = {}
    for entry in data["holidays"]:
        y = int(entry["date"][:4])
        by_year.setdefault(y, {})[entry["date"]] = entry

    gregorian_years = sorted({int(be) - 543 for be in data["years"].keys()})

    google_by_year: dict[int, dict[str, str]] | None = None
    google_err: str | None = None
    if not args.offline:
        google_by_year, google_err = fetch_google_ics(set(gregorian_years), timeout=args.timeout)

    for g_year in gregorian_years:
        be_year = g_year + 543
        year_meta = data["years"][str(be_year)]
        ours = by_year.get(g_year, {})
        gov_count = sum(1 for e in ours.values() if e["gov"])
        bank_count = sum(1 for e in ours.values() if e["bank"])
        note = f" — {year_meta['note']}" if year_meta.get("note") else ""
        print(
            f"\n=== BE {be_year} ({g_year}) | status={year_meta['status']}{note} | "
            f"total={len(ours)} (gov={gov_count}, bank={bank_count}) ==="
        )

        # 1. Python holidays (always available offline)
        py_ref = fetch_python_holidays(g_year)
        print_diff(f"python-holidays {holidays.__version__} (MIT, offline)", ours, py_ref)

        # 2. Google Calendar Thai ICS (optional online)
        if args.offline:
            print("  vs Google Thai ICS: SKIPPED (--offline)")
        elif google_by_year is not None:
            print_diff("Google Thai ICS", ours, google_by_year.get(g_year, {}))
        else:
            print(f"  vs Google Thai ICS: SKIPPED (unreachable: {google_err})")

        # 3. thailand-open-data (optional online)
        if args.offline:
            print("  vs thailand-open-data (MIT): SKIPPED (--offline)")
        else:
            od_ref, od_sectors, od_err = fetch_open_data(g_year, timeout=args.timeout)
            if od_ref is not None:
                print_open_data_diff(ours, od_ref, od_sectors)
            else:
                print(f"  vs thailand-open-data (MIT): SKIPPED ({od_err})")

    lunar_entries = data.get("thaiLunarYearTypes") or []
    print(f"\nThai lunar year types in file: {len(lunar_entries)}")
    for entry in lunar_entries:
        print(f"  - BE {entry['beYear']}: {entry['type']} ({entry['status']})")

    print("\nReview complete. No files were modified.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
