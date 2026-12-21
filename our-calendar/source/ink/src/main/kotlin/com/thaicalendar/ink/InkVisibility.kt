package com.thaicalendar.ink

/**
 * Pure append-only visibility & undo resolution rules per `ink-data-format.md`.
 *
 * Rules:
 * - An `erase` event (`kind == 1`) targets a stroke `id`.
 * - A `restore` event (`kind == 2`) targets an `erase` event `id`.
 * - A stroke is hidden iff at least one `erase` targeting that stroke has no `restore` targeting that `erase`.
 * - Rows with `v > CURRENT_VERSION` are preserved in storage but not displayed.
 * - Outcome is independent of arrival order, duplicate rows, and device clocks.
 */
object InkVisibility {

    /**
     * Returns the IDs of all `erase` events that have not been cancelled by a `restore` event.
     */
    fun activeEraseIds(events: Iterable<InkEvent>): Set<String> {
        val restoredEraseIds = HashSet<String>()
        val erases = ArrayList<InkEvent>()
        for (e in events) {
            if (e.v > InkFormat.CURRENT_VERSION) continue
            when (e.kind) {
                InkEvent.KIND_RESTORE -> restoredEraseIds.add(e.targetId)
                InkEvent.KIND_ERASE -> erases.add(e)
            }
        }
        val active = HashSet<String>()
        for (e in erases) {
            if (e.id !in restoredEraseIds) {
                active.add(e.id)
            }
        }
        return active
    }

    /**
     * Returns the set of stroke IDs currently hidden by at least one unrestored `erase` event.
     */
    fun hiddenStrokeIds(events: Iterable<InkEvent>): Set<String> {
        val restoredEraseIds = HashSet<String>()
        val erases = ArrayList<InkEvent>()
        for (e in events) {
            if (e.v > InkFormat.CURRENT_VERSION) continue
            when (e.kind) {
                InkEvent.KIND_RESTORE -> restoredEraseIds.add(e.targetId)
                InkEvent.KIND_ERASE -> erases.add(e)
            }
        }
        val hidden = HashSet<String>()
        for (e in erases) {
            if (e.id !in restoredEraseIds) {
                hidden.add(e.targetId)
            }
        }
        return hidden
    }

    /** Returns `true` if [stroke] should be displayed given [events]. */
    fun isVisible(stroke: InkStroke, events: Iterable<InkEvent>): Boolean {
        if (stroke.v > InkFormat.CURRENT_VERSION) return false
        return stroke.id !in hiddenStrokeIds(events)
    }

    /**
     * Filters [strokes] to deduplicated, displayable (v <= current, not hidden) strokes,
     * preserving input order (first occurrence wins on duplicate `id`).
     */
    fun visibleStrokes(strokes: Iterable<InkStroke>, events: Iterable<InkEvent>): List<InkStroke> {
        val hidden = hiddenStrokeIds(events)
        val seenIds = HashSet<String>()
        val out = ArrayList<InkStroke>()
        for (s in strokes) {
            if (!seenIds.add(s.id)) continue
            if (s.v > InkFormat.CURRENT_VERSION) continue
            if (s.id !in hidden) {
                out.add(s)
            }
        }
        return out
    }

    /**
     * Returns the distinct unrestored `erase` events belonging to [actionId].
     * Undoing an erase gesture adds one `restore` event per returned erase event;
     * calling again after those restores exist returns an empty list (idempotent).
     */
    fun activeErasesForAction(actionId: String, events: Iterable<InkEvent>): List<InkEvent> {
        val restoredEraseIds = HashSet<String>()
        val candidates = LinkedHashMap<String, InkEvent>()
        for (e in events) {
            if (e.v > InkFormat.CURRENT_VERSION) continue
            when (e.kind) {
                InkEvent.KIND_RESTORE -> restoredEraseIds.add(e.targetId)
                InkEvent.KIND_ERASE -> if (e.actionId == actionId) {
                    candidates.putIfAbsent(e.id, e)
                }
            }
        }
        return candidates.values.filter { it.id !in restoredEraseIds }
    }
}
