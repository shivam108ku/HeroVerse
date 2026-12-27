package com.roamies.screenpets.service

import android.app.PendingIntent
import android.graphics.drawable.Drawable
import java.util.ArrayDeque

data class NotifDeliveryItem(
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val appIcon: Drawable?,
    val contentIntent: PendingIntent?,
    val quietCornerOnly: Boolean = false
)

/**
 * Thread-safe notification queue (max 3 queued; extra arrivals stack as a count badge!).
 */
object NotifQueueRepository {
    const val MAX_QUEUE = 3

    private val lock = Any()
    private val queue = ArrayDeque<NotifDeliveryItem>()

    @Volatile
    var isListenerConnected: Boolean = false

    @Volatile
    var extraOverflowCount: Int = 0
        private set

    fun enqueue(item: NotifDeliveryItem) {
        synchronized(lock) {
            if (queue.size >= MAX_QUEUE) {
                extraOverflowCount++
            } else {
                queue.addLast(item)
            }
        }
    }

    fun pollNext(): NotifDeliveryItem? = synchronized(lock) {
        queue.pollFirst()
    }

    fun pendingCount(): Int = synchronized(lock) {
        queue.size + extraOverflowCount
    }

    fun clearOverflowAfterDrain() = synchronized(lock) {
        if (queue.isEmpty()) extraOverflowCount = 0
    }

    fun clearAll() = synchronized(lock) {
        queue.clear()
        extraOverflowCount = 0
    }
}
