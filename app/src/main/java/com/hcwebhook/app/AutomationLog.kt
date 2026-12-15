package com.hcwebhook.app

import android.content.Context
import android.os.Bundle
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * One line of the automation log: what started a run, the raw extras it sent, and how it ended.
 * [via] is "intent", "tasker", "tile", "widget" or "app". [outcome] is "started" or "ignored".
 * [result] is "success", "no_data" or "failed" once the sync has finished.
 */
@Serializable
data class LogEntry(
    val id: String,
    val timeMs: Long,
    val via: String,
    val automation: String? = null,
    /** The app that sent the broadcast, when Android tells us. */
    val caller: String? = null,
    val raw: String = "",
    val outcome: String,
    val reason: String? = null,
    val result: String? = null,
    val items: Int = 0,
    val error: String? = null,
)

/** The last runs that other apps, the tile, the widget or the app itself started. It stays on the device. */
object AutomationLog {
    const val MAX_ENTRIES = 100
    private const val MAX_RAW = 500
    private val lock = Any()

    /** The new entry goes first. The list never holds more than [max] entries. */
    internal fun append(list: List<LogEntry>, entry: LogEntry, max: Int = MAX_ENTRIES): List<LogEntry> =
        (listOf(entry) + list).take(max)

    internal fun finish(list: List<LogEntry>, id: String, result: String, items: Int, error: String?): List<LogEntry> =
        list.map { if (it.id == id) it.copy(result = result, items = items, error = error) else it }

    /** The extras as lines of key=value, sorted. Long values are cut. */
    fun rawOf(extras: Bundle?): String =
        extras?.keySet()?.sorted()?.joinToString("\n") { "$it=${extras.get(it)}" }.orEmpty().take(MAX_RAW)

    /**
     * The app that sent this broadcast. Android 14 and newer tell the receiver. adb shows as "shell".
     * Older Android gives no answer, so the result is null.
     */
    fun callerOf(context: Context, receiver: android.content.BroadcastReceiver): String? {
        if (android.os.Build.VERSION.SDK_INT < 34) return null
        val pm = context.packageManager
        val pkg = receiver.sentFromPackage ?: receiver.sentFromUid.takeIf { it >= 0 }?.let { uid ->
            if (uid == 2000) return "shell (adb)"
            pm.getPackagesForUid(uid)?.firstOrNull()
        } ?: return null
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
        return if (label == null || label == pkg) pkg else "$label ($pkg)"
    }

    fun all(context: Context): List<LogEntry> =
        runCatching { Json.decodeFromString<List<LogEntry>>(PreferencesManager(context).getAutomationLogJson()) }.getOrDefault(emptyList())

    /** Adds a line and returns its id, so the sync can add its result later. */
    fun add(
        context: Context,
        via: String,
        outcome: String,
        raw: String = "",
        automation: String? = null,
        reason: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        caller: String? = null,
    ): String {
        val entry = LogEntry(UUID.randomUUID().toString(), nowMs, via, automation, caller, raw.take(MAX_RAW), outcome, reason)
        synchronized(lock) {
            val prefs = PreferencesManager(context)
            prefs.setAutomationLogJson(Json.encodeToString(append(all(context), entry)))
        }
        return entry.id
    }

    fun finish(context: Context, id: String, result: String, items: Int, error: String?) {
        synchronized(lock) {
            val prefs = PreferencesManager(context)
            prefs.setAutomationLogJson(Json.encodeToString(finish(all(context), id, result, items, error)))
        }
    }

    fun clear(context: Context) = PreferencesManager(context).setAutomationLogJson("[]")
}
