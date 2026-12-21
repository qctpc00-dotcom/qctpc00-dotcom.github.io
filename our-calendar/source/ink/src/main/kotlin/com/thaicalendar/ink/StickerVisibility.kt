package com.thaicalendar.ink

import java.time.LocalDate
import java.time.YearMonth

/**
 * Pure append-only, clock-independent sticker recurrence, visibility, reminder, and undo
 * resolution logic.
 */
object StickerVisibility {

    private const val FALLBACK_CUSTOM_LABEL = "สติ๊กเกอร์"
    private const val FALLBACK_CUSTOM_ICON_KEY = "star"
    private const val FALLBACK_CUSTOM_COLOR_KEY = "slate"

    /**
     * Returns `true` if [rule] naturally lands on [date] (`date >= anchorDate` always),
     * clamping day 29–31 and Feb 29 to the end of the target month when needed.
     */
    fun matchesDate(rule: StickerRule, date: LocalDate): Boolean {
        if (rule.v > InkFormat.CURRENT_VERSION) return false
        val anchor = rule.parsedAnchorDate
        if (date.isBefore(anchor)) return false
        return when (rule.recurrenceType) {
            StickerRecurrence.NONE -> date == anchor
            StickerRecurrence.MONTHLY -> {
                val targetDay = minOf(anchor.dayOfMonth, date.lengthOfMonth())
                date.dayOfMonth == targetDay
            }
            StickerRecurrence.YEARLY -> {
                date.month == anchor.month &&
                    date.dayOfMonth == minOf(anchor.dayOfMonth, date.lengthOfMonth())
            }
            null -> false
        }
    }

    /**
     * Returns `true` if [rule] has at least one calendar date where it remains visible
     * (i.e. not future-version and not completely suppressed by `stop_from` / `skip_date`).
     */
    fun isRuleActiveAtAll(rule: StickerRule, events: Iterable<StickerEvent>): Boolean {
        if (rule.v > InkFormat.CURRENT_VERSION) return false
        if (!isValidStickerTypeForV1(rule.stickerType) || rule.recurrenceType == null) return false
        val index = EventIndex.build(events)
        return isRuleActiveWithIndex(rule, index)
    }

    /**
     * Filters [rules] to deduplicated (first occurrence per `id`), displayable (`v <= CURRENT_VERSION`)
     * rules that remain visible on at least one calendar date.
     */
    fun activeRules(rules: Iterable<StickerRule>, events: Iterable<StickerEvent>): List<StickerRule> {
        val index = EventIndex.build(events)
        val seenIds = HashSet<String>()
        val out = ArrayList<StickerRule>()
        for (rule in rules) {
            if (!seenIds.add(rule.id)) continue
            if (isRuleActiveWithIndex(rule, index)) {
                out.add(rule)
            }
        }
        return out
    }

    /**
     * Computes the most frequently used built-in [StickerType]s based on active rules,
     * ordered by count descending (tie-break by [StickerType.ordinal]), and padded with
     * the first [limit] entries of [StickerType.entries] when fewer are used.
     */
    fun frequentStickerTypes(
        rules: Iterable<StickerRule>,
        events: Iterable<StickerEvent>,
        limit: Int = 6,
    ): List<StickerType> {
        if (limit <= 0) return emptyList()
        val counts = IntArray(StickerType.entries.size)
        for (rule in activeRules(rules, events)) {
            val type = rule.type ?: continue
            counts[type.ordinal]++
        }
        val usedSorted = StickerType.entries
            .filter { counts[it.ordinal] > 0 }
            .sortedWith(compareByDescending<StickerType> { counts[it.ordinal] }.thenBy { it.ordinal })

        if (usedSorted.size >= limit) return usedSorted.take(limit)

        val result = ArrayList<StickerType>(limit)
        val seen = HashSet<StickerType>(limit * 2)
        for (t in usedSorted) {
            if (seen.add(t)) result.add(t)
        }
        for (t in StickerType.entries) {
            if (result.size >= limit) break
            if (seen.add(t)) result.add(t)
        }
        return result
    }

    /**
     * Resolves effective per-rule reminder flag without using `createdAt`:
     * - `rule.remind == 1`: enabled unless at least one active `remind_off` targets `rule.id`.
     * - `rule.remind == 0`: disabled unless at least one active `remind_on` targets `rule.id`.
     */
    fun isRemindEnabled(rule: StickerRule, events: Iterable<StickerEvent>): Boolean {
        if (rule.v > InkFormat.CURRENT_VERSION) return false
        val index = EventIndex.build(events)
        return isRemindEnabledWithIndex(rule, index)
    }

    /**
     * Resolves all stickers visible on [date], collapsed to at most 1 per `stickerTypeId`.
     * Standard types are ordered by [StickerType.ordinal] first, followed by custom stickers
     * ordered by `stickerTypeId` ascending.
     */
    fun resolveForDate(
        rules: Iterable<StickerRule>,
        events: Iterable<StickerEvent>,
        date: LocalDate,
        customStickers: Map<String, CustomSticker> = emptyMap(),
    ): List<ResolvedSticker> {
        val index = EventIndex.build(events)
        val candidates = deduplicateDisplayableRules(rules, maxAnchorDate = date, index = index)
        if (candidates.isEmpty()) return emptyList()
        return resolveForSingleDateWithIndex(candidates, index, date, customStickers)
    }

    /**
     * Resolves stickers across `[startDate, endDate]` inclusive, returning a map containing
     * only dates that have at least one visible sticker.
     */
    fun resolveForDateRange(
        rules: Iterable<StickerRule>,
        events: Iterable<StickerEvent>,
        startDate: LocalDate,
        endDate: LocalDate,
        customStickers: Map<String, CustomSticker> = emptyMap(),
    ): Map<LocalDate, List<ResolvedSticker>> {
        if (endDate.isBefore(startDate)) return emptyMap()
        val index = EventIndex.build(events)
        val candidates = deduplicateDisplayableRules(rules, maxAnchorDate = endDate, index = index)
        if (candidates.isEmpty()) return emptyMap()

        val result = LinkedHashMap<LocalDate, List<ResolvedSticker>>()
        var current = startDate
        while (!current.isAfter(endDate)) {
            val resolved = resolveForSingleDateWithIndex(candidates, index, current, customStickers)
            if (resolved.isNotEmpty()) {
                result[current] = resolved
            }
            current = current.plusDays(1)
        }
        return result
    }

    /**
     * Returns distinct unrestored non-restore [StickerEvent]s belonging to [actionId].
     * Undoing that action appends one `KIND_RESTORE` event per returned event; repeating
     * returns an empty list (idempotent).
     */
    fun activeEventsToRestoreForAction(
        actionId: String,
        events: Iterable<StickerEvent>,
    ): List<StickerEvent> {
        val restoredIds = HashSet<String>()
        val candidates = LinkedHashMap<String, StickerEvent>()
        for (e in events) {
            if (e.v > InkFormat.CURRENT_VERSION) continue
            when (e.kind) {
                StickerEvent.KIND_RESTORE -> restoredIds.add(e.targetId)
                StickerEvent.KIND_SKIP_DATE,
                StickerEvent.KIND_STOP_FROM,
                StickerEvent.KIND_REMIND_OFF,
                StickerEvent.KIND_REMIND_ON,
                -> if (e.actionId == actionId) {
                    candidates.putIfAbsent(e.id, e)
                }
            }
        }
        return candidates.values.filter { it.id !in restoredIds }
    }

    private fun isRuleActiveWithIndex(rule: StickerRule, index: EventIndex): Boolean {
        if (rule.v > InkFormat.CURRENT_VERSION) return false
        if (!isValidStickerTypeForV1(rule.stickerType)) return false
        val rec = rule.recurrenceType ?: return false
        val anchor = rule.parsedAnchorDate
        val minStop = index.minStopDateByRule[rule.id]
        if (minStop != null && !anchor.isBefore(minStop)) {
            return false
        }
        val skips = index.skipDatesByRule[rule.id].orEmpty()
        return when (rec) {
            StickerRecurrence.NONE -> anchor !in skips
            StickerRecurrence.MONTHLY -> {
                if (minStop == null) return true
                // At most skips.size + 1 occurrences need checking (Pigeonhole Principle).
                var ym = YearMonth.from(anchor)
                var checked = 0
                val maxChecks = skips.size + 1
                while (checked < maxChecks) {
                    val occ = ym.atDay(minOf(anchor.dayOfMonth, ym.lengthOfMonth()))
                    if (!occ.isBefore(minStop)) return false
                    if (occ !in skips) return true
                    checked++
                    if (ym.year == LocalDate.MAX.year && ym.monthValue == 12) break
                    ym = ym.plusMonths(1)
                }
                false
            }
            StickerRecurrence.YEARLY -> {
                if (minStop == null) return true
                var year = anchor.year
                var checked = 0
                val maxChecks = skips.size + 1
                while (checked < maxChecks) {
                    val ym = YearMonth.of(year, anchor.month)
                    val occ = ym.atDay(minOf(anchor.dayOfMonth, ym.lengthOfMonth()))
                    if (!occ.isBefore(minStop)) return false
                    if (occ !in skips) return true
                    checked++
                    if (year == LocalDate.MAX.year) break
                    year++
                }
                false
            }
        }
    }

    private fun isRemindEnabledWithIndex(rule: StickerRule, index: EventIndex): Boolean {
        return if (rule.remind == 1) {
            rule.id !in index.remindOffRules
        } else {
            rule.id in index.remindOnRules
        }
    }

    private fun deduplicateDisplayableRules(
        rules: Iterable<StickerRule>,
        maxAnchorDate: LocalDate,
        index: EventIndex,
    ): List<StickerRule> {
        val seenIds = HashSet<String>()
        val out = ArrayList<StickerRule>()
        for (rule in rules) {
            if (!seenIds.add(rule.id)) continue
            if (rule.v > InkFormat.CURRENT_VERSION) continue
            if (!isValidStickerTypeForV1(rule.stickerType) || rule.recurrenceType == null) continue
            val anchor = rule.parsedAnchorDate
            if (anchor.isAfter(maxAnchorDate)) continue
            val minStop = index.minStopDateByRule[rule.id]
            if (minStop != null && !anchor.isBefore(minStop)) continue
            out.add(rule)
        }
        return out
    }

    private fun resolveForSingleDateWithIndex(
        candidates: List<StickerRule>,
        index: EventIndex,
        date: LocalDate,
        customStickers: Map<String, CustomSticker>,
    ): List<ResolvedSticker> {
        var byTypeId: LinkedHashMap<String, MutableList<StickerRule>>? = null
        for (rule in candidates) {
            if (!matchesDate(rule, date)) continue
            val minStop = index.minStopDateByRule[rule.id]
            if (minStop != null && !date.isBefore(minStop)) continue
            val skips = index.skipDatesByRule[rule.id]
            if (skips != null && date in skips) continue

            val buckets = byTypeId ?: LinkedHashMap<String, MutableList<StickerRule>>().also {
                byTypeId = it
            }
            val bucket = buckets.getOrPut(rule.stickerType) { ArrayList(1) }
            bucket.add(rule)
        }

        val buckets = byTypeId ?: return emptyList()
        val resolved = ArrayList<ResolvedSticker>(buckets.size)
        for ((stickerTypeId, group) in buckets) {
            if (group.size > 1) {
                group.sortBy { it.id }
            }
            val primary = group[0]
            val remindEnabled = group.any { isRemindEnabledWithIndex(it, index) }
            val builtIn = StickerType.fromId(stickerTypeId)
            if (builtIn != null) {
                resolved.add(
                    ResolvedSticker(
                        type = builtIn,
                        recurrence = primary.recurrenceType!!,
                        isRemindEnabled = remindEnabled,
                        anchorDate = primary.parsedAnchorDate,
                        backingRuleIds = group.map { it.id },
                    ),
                )
            } else {
                val customId = extractCustomStickerId(stickerTypeId)
                val def = if (customId != null) customStickers[customId] else null
                val label = def?.label?.trim()?.takeIf { it.isNotEmpty() } ?: FALLBACK_CUSTOM_LABEL
                resolved.add(
                    ResolvedSticker(
                        stickerTypeId = stickerTypeId,
                        type = null,
                        labelThai = label,
                        shortLabelThai = label,
                        iconKey = def?.iconKey ?: FALLBACK_CUSTOM_ICON_KEY,
                        colorKey = def?.colorKey ?: FALLBACK_CUSTOM_COLOR_KEY,
                        recurrence = primary.recurrenceType!!,
                        isRemindEnabled = remindEnabled,
                        anchorDate = primary.parsedAnchorDate,
                        backingRuleIds = group.map { it.id },
                    ),
                )
            }
        }
        if (resolved.size > 1) {
            resolved.sortWith(resolvedStickerOrderComparator)
        }
        return resolved
    }

    private val resolvedStickerOrderComparator = Comparator<ResolvedSticker> { a, b ->
        val ta = a.type
        val tb = b.type
        when {
            ta != null && tb != null -> ta.ordinal.compareTo(tb.ordinal)
            ta != null && tb == null -> -1
            ta == null && tb != null -> 1
            else -> a.stickerTypeId.compareTo(b.stickerTypeId)
        }
    }

    private class EventIndex(
        val skipDatesByRule: Map<String, Set<LocalDate>>,
        val minStopDateByRule: Map<String, LocalDate>,
        val remindOffRules: Set<String>,
        val remindOnRules: Set<String>,
    ) {
        companion object {
            fun build(events: Iterable<StickerEvent>): EventIndex {
                val restoredIds = HashSet<String>()
                val nonRestoreEvents = LinkedHashMap<String, StickerEvent>()
                for (e in events) {
                    if (e.v > InkFormat.CURRENT_VERSION) continue
                    when (e.kind) {
                        StickerEvent.KIND_RESTORE -> restoredIds.add(e.targetId)
                        StickerEvent.KIND_SKIP_DATE,
                        StickerEvent.KIND_STOP_FROM,
                        StickerEvent.KIND_REMIND_OFF,
                        StickerEvent.KIND_REMIND_ON,
                        -> nonRestoreEvents.putIfAbsent(e.id, e)
                    }
                }

                val skipDates = HashMap<String, MutableSet<LocalDate>>()
                val minStops = HashMap<String, LocalDate>()
                val remindOff = HashSet<String>()
                val remindOn = HashSet<String>()

                for (e in nonRestoreEvents.values) {
                    if (e.id in restoredIds) continue
                    when (e.kind) {
                        StickerEvent.KIND_SKIP_DATE -> {
                            val d = e.parsedEffectiveDate ?: continue
                            skipDates.getOrPut(e.ruleId) { HashSet() }.add(d)
                        }
                        StickerEvent.KIND_STOP_FROM -> {
                            val d = e.parsedEffectiveDate ?: continue
                            val prev = minStops[e.ruleId]
                            if (prev == null || d.isBefore(prev)) {
                                minStops[e.ruleId] = d
                            }
                        }
                        StickerEvent.KIND_REMIND_OFF -> remindOff.add(e.ruleId)
                        StickerEvent.KIND_REMIND_ON -> remindOn.add(e.ruleId)
                    }
                }

                return EventIndex(
                    skipDatesByRule = skipDates,
                    minStopDateByRule = minStops,
                    remindOffRules = remindOff,
                    remindOnRules = remindOn,
                )
            }
        }
    }
}
