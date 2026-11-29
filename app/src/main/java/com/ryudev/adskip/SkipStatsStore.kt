package com.ryudev.adskip

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val SKIP_STATS_PREFS = "skip_stats_prefs"
private const val KEY_SKIP_EVENTS = "skip_events_json"
private const val RETENTION_DAYS = 56
private const val MAX_NOTES_PER_DAY = 3

internal data class SkipEventRecord(
    val timestampMillis: Long,
    val matchedText: String,
    val note: String?
)

data class SkipDaySummary(
    val dayStartMillis: Long,
    val dayLabel: String,
    val skipCount: Int,
    val notes: List<String>
)

data class SkipWeekSummary(
    val weekStartMillis: Long,
    val weekEndMillis: Long,
    val weekLabel: String,
    val totalSkips: Int,
    val days: List<SkipDaySummary>
)

data class SkipStatsSnapshot(
    val todaySummary: SkipDaySummary,
    val weeklySummaries: List<SkipWeekSummary>,
    val totalAllTimeInRetention: Int
)

object SkipStatsStore {
    private val lock = Any()
    private var cachedEvents: List<SkipEventRecord>? = null

    /**
     * Incremented on every mutation so Compose UI can reactively refresh without polling.
     */
    val statsVersion = mutableIntStateOf(0)

    const val ESTIMATED_SECONDS_PER_SKIP = 10

    fun estimateSavedSeconds(skipCount: Int): Int {
        return (skipCount.coerceAtLeast(0)) * ESTIMATED_SECONDS_PER_SKIP
    }

    fun clearHistory(context: Context) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(SKIP_STATS_PREFS, Context.MODE_PRIVATE)
            prefs.edit { remove(KEY_SKIP_EVENTS) }
            cachedEvents = emptyList()
        }
        statsVersion.intValue++
    }

    fun recordSkip(context: Context, matchedText: String, note: String? = null) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val prefs = context.getSharedPreferences(SKIP_STATS_PREFS, Context.MODE_PRIVATE)
            val currentEvents = getOrLoadEventsLocked(prefs, now)
            val updated = pruneOldEvents(
                currentEvents + SkipEventRecord(
                    timestampMillis = now,
                    matchedText = matchedText.trim(),
                    note = note?.trim()?.takeIf { it.isNotEmpty() }
                ),
                now = now
            )
            saveEvents(prefs, updated)
            cachedEvents = updated
        }
        statsVersion.intValue++
    }

    fun getSnapshot(context: Context, weeksToShow: Int = 4): SkipStatsSnapshot {
        val now = System.currentTimeMillis()
        val events = loadEvents(context, now)
        return buildSnapshot(
            events = events,
            now = now,
            weeksToShow = weeksToShow,
            thisWeekLabel = context.getString(R.string.skip_stats_this_week)
        )
    }

    fun getTodaySummary(context: Context): SkipDaySummary {
        val now = System.currentTimeMillis()
        val todayStart = startOfDayMillis(now)
        val tomorrowStart = addDays(todayStart, 1)
        val eventsByDay = groupEventsByDay(loadEvents(context, now))
        val dayFormatter = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        return buildDaySummaries(eventsByDay, todayStart, tomorrowStart, dayFormatter)
            .firstOrNull()
            ?: emptyDaySummary(todayStart, dayFormatter)
    }

    fun getWeeklySummaries(context: Context, weeksToShow: Int = 4): List<SkipWeekSummary> {
        return getSnapshot(context, weeksToShow).weeklySummaries
    }

    internal fun buildSnapshot(
        events: List<SkipEventRecord>,
        now: Long,
        weeksToShow: Int,
        thisWeekLabel: String
    ): SkipStatsSnapshot {
        val todayStart = startOfDayMillis(now)
        val tomorrowStart = addDays(todayStart, 1)
        val currentWeekStart = startOfWeekMillis(now)
        val eventsByDay = groupEventsByDay(events)

        val dayFormatter = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        val weekFormatter = SimpleDateFormat("MMM d", Locale.getDefault())

        val todaySummary = buildDaySummaries(eventsByDay, todayStart, tomorrowStart, dayFormatter)
            .firstOrNull()
            ?: emptyDaySummary(todayStart, dayFormatter)

        val weeklySummaries = (0 until weeksToShow).map { weekOffset ->
            val weekStart = addDays(currentWeekStart, -(weekOffset * 7))
            val weekEnd = addDays(weekStart, 7)
            val days = buildDaySummaries(eventsByDay, weekStart, weekEnd, dayFormatter)
            val totalSkips = days.sumOf { it.skipCount }
            val weekLabel = if (weekOffset == 0) {
                thisWeekLabel
            } else {
                "${weekFormatter.format(Date(weekStart))} - ${weekFormatter.format(Date(weekEnd - 1))}"
            }
            SkipWeekSummary(
                weekStartMillis = weekStart,
                weekEndMillis = weekEnd,
                weekLabel = weekLabel,
                totalSkips = totalSkips,
                days = days
            )
        }

        return SkipStatsSnapshot(
            todaySummary = todaySummary,
            weeklySummaries = weeklySummaries,
            totalAllTimeInRetention = events.size
        )
    }

    private fun loadEvents(context: Context, now: Long): List<SkipEventRecord> {
        val prefs = context.getSharedPreferences(SKIP_STATS_PREFS, Context.MODE_PRIVATE)
        return synchronized(lock) { getOrLoadEventsLocked(prefs, now) }
    }

    private fun getOrLoadEventsLocked(
        prefs: android.content.SharedPreferences,
        now: Long
    ): List<SkipEventRecord> {
        cachedEvents?.let { return pruneOldEvents(it, now) }

        val raw = prefs.getString(KEY_SKIP_EVENTS, null)
        val parsed = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            parseEventsJson(raw, now)
        }
        cachedEvents = parsed
        return parsed
    }

    internal fun parseEventsJson(raw: String, now: Long): List<SkipEventRecord> {
        val array = try {
            JSONArray(raw)
        } catch (_: Exception) {
            return emptyList()
        }

        val events = ArrayList<SkipEventRecord>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val timestamp = item.optLong("timestampMillis", -1L)
            val matchedText = item.optString("matchedText", "").trim()
            if (timestamp <= 0L || matchedText.isEmpty()) continue
            val note = if (item.isNull("note")) {
                null
            } else {
                item.optString("note", "").trim().takeIf { it.isNotEmpty() && it != "null" }
            }
            events += SkipEventRecord(
                timestampMillis = timestamp,
                matchedText = matchedText,
                note = note
            )
        }
        return pruneOldEvents(events, now)
    }

    private fun saveEvents(prefs: android.content.SharedPreferences, events: List<SkipEventRecord>) {
        val array = JSONArray()
        events.forEach { event ->
            array.put(
                JSONObject().apply {
                    put("timestampMillis", event.timestampMillis)
                    put("matchedText", event.matchedText)
                    if (event.note != null) {
                        put("note", event.note)
                    }
                }
            )
        }
        prefs.edit { putString(KEY_SKIP_EVENTS, array.toString()) }
    }

    private fun pruneOldEvents(events: List<SkipEventRecord>, now: Long): List<SkipEventRecord> {
        val retentionStart = addDays(startOfDayMillis(now), -(RETENTION_DAYS - 1))
        return events
            .filter { it.timestampMillis >= retentionStart }
            .sortedBy { it.timestampMillis }
    }

    private fun groupEventsByDay(events: List<SkipEventRecord>): Map<Long, List<SkipEventRecord>> {
        if (events.isEmpty()) return emptyMap()
        val calendar = Calendar.getInstance()
        return events.groupBy { event ->
            calendar.timeInMillis = event.timestampMillis
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            calendar.timeInMillis
        }
    }

    private fun buildDaySummaries(
        eventsByDay: Map<Long, List<SkipEventRecord>>,
        rangeStartMillis: Long,
        rangeEndMillis: Long,
        dayFormatter: SimpleDateFormat
    ): List<SkipDaySummary> {
        val summaries = mutableListOf<SkipDaySummary>()
        var cursor = rangeStartMillis
        while (cursor < rangeEndMillis) {
            val dayEvents = eventsByDay[cursor].orEmpty()
            summaries += SkipDaySummary(
                dayStartMillis = cursor,
                dayLabel = dayFormatter.format(Date(cursor)),
                skipCount = dayEvents.size,
                notes = dayEvents
                    .asReversed()
                    .map { it.note?.takeIf { note -> note.isNotBlank() } ?: it.matchedText }
                    .distinct()
                    .take(MAX_NOTES_PER_DAY)
            )
            cursor = addDays(cursor, 1)
        }
        return summaries
    }

    private fun emptyDaySummary(dayStartMillis: Long, dayFormatter: SimpleDateFormat): SkipDaySummary {
        return SkipDaySummary(
            dayStartMillis = dayStartMillis,
            dayLabel = dayFormatter.format(Date(dayStartMillis)),
            skipCount = 0,
            notes = emptyList()
        )
    }

    internal fun startOfDayMillis(timestamp: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    internal fun startOfWeekMillis(timestamp: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.firstDayOfWeek = Calendar.MONDAY
        calendar.timeInMillis = startOfDayMillis(timestamp)
        while (calendar.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
            calendar.add(Calendar.DAY_OF_MONTH, -1)
        }
        return calendar.timeInMillis
    }

    internal fun addDays(timestamp: Long, days: Int): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        calendar.add(Calendar.DAY_OF_MONTH, days)
        return calendar.timeInMillis
    }
}
