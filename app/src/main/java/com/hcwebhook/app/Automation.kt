package com.hcwebhook.app

import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * A saved, named sync. Other apps start it by name (`automation` extra), so the picks live in this
 * app and change here without an edit in Tasker, MacroDroid or a script.
 * [mode] is "SINCE_LAST", "DAYS" or "CUSTOM". Types hold [HealthDataType] names, webhooks hold [SyncTrigger.webhookKey] values.
 */
@Serializable
data class Automation(
    val name: String,
    val types: Set<String> = emptySet(),
    val webhooks: Set<String> = emptySet(),
    val mode: String = "SINCE_LAST",
    val days: Int = 7,
    val start: String? = null,
    val end: String? = null,
) {
    fun typeList(): List<HealthDataType> = HealthDataType.entries.filter { it.name in types }

    /** The range as intent extras, the same keys the raw intent uses. */
    fun windowExtras(): Map<String, String> = when (mode) {
        "TODAY" -> mapOf(SyncTrigger.EXTRA_RANGE to "today")
        "YESTERDAY" -> mapOf(SyncTrigger.EXTRA_RANGE to "yesterday")
        "DAYS" -> SyncTrigger.windowExtras(days, null, null)
        "CUSTOM" -> SyncTrigger.windowExtras(null, start?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, end?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
        else -> emptyMap()
    }

    /** Null: the normal sync since the last one. A broken range is Invalid, so it never turns into a full sync. */
    fun window(): WindowResult {
        val extras = windowExtras()
        if (mode != "SINCE_LAST" && extras.isEmpty()) return WindowResult.Invalid("range is not complete")
        if (extras.isEmpty()) return WindowResult.None
        return SyncTrigger.parseWindow(extras)
    }

    companion object {
        fun find(name: String, all: List<Automation>): Automation? =
            all.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
    }
}
