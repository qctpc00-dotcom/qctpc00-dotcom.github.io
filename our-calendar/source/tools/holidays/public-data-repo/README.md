# thai-calendar-data

Public, read-only JSON dataset for the ThaiCalendar app containing:
- Official Thai government and Bank of Thailand (BOT) public holidays (`gov` and `bank` flags per day)
- Year coverage status (`complete` / `partial`)
- Additional Thai lunar year types (`NORMAL`, `ATHIKAWAN`, `ATHIKAMAT`) for updating the offline calendar engine without requiring an app update

**Raw URL consumed by the app:**
`https://raw.githubusercontent.com/somboonsrs/thai-calendar-data/main/v1/calendar-data.json`

This repository contains **only public calendar data** — no application code, no personal or family data, and no secrets/keys.

## Schema (`schemaVersion = 1`)

- `schemaVersion`: integer `1`
- `dataVersion`: monotonically increasing integer (`YYYYMMDDNN`, e.g. `2026120401`)
- `updatedAt`: ISO date (`YYYY-MM-DD`)
- `years`: map of Buddhist Era (BE) year string → `{ "status": "complete" | "partial", "note"?: string }`
- `holidays`: sorted list of `{ "date": "YYYY-MM-DD", "name": string, "gov": boolean, "bank": boolean, "substitute": boolean }`
- `thaiLunarYearTypes`: sorted list of `{ "beYear": int, "type": "NORMAL" | "ATHIKAWAN" | "ATHIKAMAT", "status": "ANNOUNCED" | "PROJECTED" }`

See [NOTICE](NOTICE) for data sources and open-data attributions.
