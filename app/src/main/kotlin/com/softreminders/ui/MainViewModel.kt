package com.softreminders.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.softreminders.data.Reminder
import com.softreminders.data.ReminderStore
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin bridge to [ReminderStore]. It exposes the store's StateFlow and delegates
 * the mutators verbatim — it deliberately does NOT wrap them with widget
 * refreshes or other side effects, because the store already owns propagation
 * (§4). UI-only state (which sheet is open, the edit target) lives in the
 * composable, not here.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ReminderStore.get(app)

    val reminders: StateFlow<List<Reminder>> = store.reminders

    fun add(text: String, durationMinutes: Int, orangeThreshold: Float, elapsedMs: Long, steadyCycle: Boolean) =
        store.add(text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle)

    fun update(
        reminder: Reminder,
        text: String,
        durationMinutes: Int,
        orangeThreshold: Float,
        elapsedMs: Long,
        steadyCycle: Boolean,
    ) = store.update(reminder.id, text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle)

    fun reset(id: Long) = store.reset(id)

    fun pause(id: Long) = store.pause(id)

    fun resume(id: Long) = store.resume(id)

    fun delete(id: Long) = store.delete(id)
}
