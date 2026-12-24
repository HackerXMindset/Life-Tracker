package com.lifetracker.app.privacy

import com.lifetracker.app.data.ActivityDao

/**
 * Takes a stretch of time out of the record. Only that stretch goes: a period that began before it or ended after it keeps the
 * part outside. The trackers must have saved and let go of what they hold first, or they would write it back.
 */
class Eraser(private val dao: ActivityDao) {
    /** Removes everything recorded from [fromMs] up to [toMs]. Returns how many records it touched. */
    suspend fun erase(fromMs: Long, toMs: Long): Int {
        if (toMs <= fromMs) return 0
        val blocks = dao.everyProgramBlockTouching(fromMs, toMs)
        for (b in blocks) {
            // The parts to keep are written before the old row goes, so being interrupted never loses time outside the range.
            if (b.startMs < fromMs) dao.insertBlock(b.copy(id = 0, endMs = fromMs))
            if (b.endMs > toMs) dao.insertBlock(b.copy(id = 0, startMs = toMs))
            dao.deleteBlock(b.id)
        }
        val visits = dao.everySiteVisitTouching(fromMs, toMs)
        for (v in visits) {
            if (v.startMs < fromMs) dao.insertVisit(v.copy(id = 0, endMs = fromMs, audibleMs = minOf(v.audibleMs, fromMs - v.startMs)))
            if (v.endMs > toMs) dao.insertVisit(v.copy(id = 0, startMs = toMs, audibleMs = minOf(v.audibleMs, v.endMs - toMs)))
            dao.deleteVisit(v.id)
        }
        return blocks.size + visits.size
    }
}
