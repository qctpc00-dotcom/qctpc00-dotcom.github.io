package com.thaicalendar.desk.spike

/** นับอัตรา input (Hz) จาก timestamp ในหน้าต่าง 1 วินาทีล่าสุด */
class InputRateMeter(private val windowMs: Long = 1_000L) {
    private val times = ArrayDeque<Long>()

    fun record(timeMs: Long) {
        times.addLast(timeMs)
        // กันโตไม่จำกัด
        while (times.size > MAX_SAMPLES) times.removeFirst()
    }

    /** จำนวน event ในช่วง (now - window, now] */
    fun rateHz(nowMs: Long): Int {
        while (times.isNotEmpty() && nowMs - times.first() >= windowMs) times.removeFirst()
        return times.size
    }

    fun reset() = times.clear()

    private companion object {
        const val MAX_SAMPLES = 2_000
    }
}
