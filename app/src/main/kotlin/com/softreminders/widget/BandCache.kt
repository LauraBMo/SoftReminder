package com.softreminders.widget

import com.softreminders.domain.Band
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Per-widget last-rendered band for each tile slot. The tick path diffs against
 * this so an unchanged tile costs zero IPC, and a tick where nothing moved is a
 * full no-op. Seeded by every full push; a slot is null when its tile is unused.
 *
 * Uses an LRU eviction policy with a max size to prevent memory leaks from
 * orphaned widget IDs (e.g., widgets removed without onDeleted being called).
 */
object BandCache {
    private const val MAX_CACHED_WIDGETS = 50 // Reasonable upper bound for active widgets
    
    private val byWidget = ConcurrentHashMap<Int, Array<Band?>>()
    private val accessOrder = LinkedBlockingQueue<Int>(MAX_CACHED_WIDGETS)
    private val lock = ReentrantLock()
    
    fun of(widgetId: Int): Array<Band?> {
        // Record access for LRU tracking
        touch(widgetId)
        return byWidget.getOrPut(widgetId) { 
            arrayOfNulls(SoftReminderProvider.MAX_REMINDERS) 
        }
    }
    
    fun clear(widgetId: Int) {
        lock.withLock {
            byWidget.remove(widgetId)
            accessOrder.remove(widgetId)
        }
    }
    
    /** Track access for LRU ordering. Evicts oldest if at capacity. */
    private fun touch(widgetId: Int) {
        lock.withLock {
            // Check if already tracked - if so, just update position
            val wasTracked = accessOrder.remove(widgetId)
            
            if (wasTracked) {
                // Re-add at tail (most recently used)
                accessOrder.offer(widgetId)
            } else {
                // New widget ID - check if we need to evict before adding
                // Evict first if at capacity, then add the new widget
                while (accessOrder.size >= MAX_CACHED_WIDGETS) {
                    val oldest = accessOrder.poll()
                    if (oldest != null) {
                        byWidget.remove(oldest)
                    } else {
                        break // Queue is empty, shouldn't happen but be safe
                    }
                }
                // Add new widget at tail
                accessOrder.offer(widgetId)
            }
        }
    }
    
    // Test helpers
    internal fun sizeForTest(): Int = byWidget.size
    internal fun clearAllForTest() {
        byWidget.clear()
        accessOrder.clear()
    }
}
