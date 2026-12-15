package com.hcwebhook.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Which part of history an outside trigger syncs. Null fields: the normal sync since the last
 * one. [days] reads the last N days. [start] and [end] read a fixed range. A range reads the
 * whole window and does not move the sync cursor, so it suits a backfill, not a routine run.
 */
data class SyncWindow(val days: Int? = null, val start: Instant? = null, val end: Instant? = null)

sealed interface WindowResult {
    /** No range extra was set: the normal sync. */
    object None : WindowResult
    data class Valid(val window: SyncWindow) : WindowResult
    data class Invalid(val message: String) : WindowResult
}

/**
 * One way in for syncs started outside the app: the Quick Settings tile, the home screen
 * widget and the broadcast intent for Tasker / MacroDroid. They share a one-minute limit.
 *
 * The sync runs as expedited WorkManager work. A broadcast receiver may not start a
 * foreground service from the background on Android 12+, but it may enqueue work.
 */
object SyncTrigger {
    /** Broadcast action. Send it to this app's package; Android does not deliver it otherwise. */
    const val ACTION_SYNC = "com.hcwebhook.app.ACTION_SYNC"
    const val EXTRA_SOURCE = "source"
    /** Optional comma list of data type names, e.g. "steps,heart_rate". Missing: all enabled types. */
    const val EXTRA_TYPES = "types"
    /** Optional. The name of a saved automation (see [Automation]). It replaces the other extras. */
    const val EXTRA_AUTOMATION = "automation"
    /** Optional comma list of webhook names (or hosts, for a webhook with no name; the full URL works too). Missing: all enabled webhooks. */
    const val EXTRA_WEBHOOKS = "webhooks"
    /** Optional. "today" or "yesterday", read on the day the sync runs. For automations that repeat. */
    const val EXTRA_RANGE = "range"
    /** Optional. Last N days, 1 to [MAX_DAYS]. */
    const val EXTRA_DAYS = "days"
    /** Optional. ISO-8601 instant, date (YYYY-MM-DD) or epoch milliseconds. Wins over [EXTRA_DAYS]. */
    const val EXTRA_START = "start"
    /** Optional, needs [EXTRA_START]. Same formats. Missing: now. A date means the end of that day. */
    const val EXTRA_END = "end"
    const val MAX_DAYS = 365
    const val MIN_INTERVAL_MS = 60_000L
    private const val WORK_NAME = "triggered_sync"

    /**
     * One id for what a trigger asks for. The one-minute limit and the queue slot belong to it, so
     * "heart to webhook A" and "sleep to webhook B" can run one after the other. The same request
     * twice is still limited. No filter at all (tile, widget, plain intent): empty id.
     */
    internal fun targetId(types: List<HealthDataType>?, window: SyncWindow?, webhooks: List<String>?): String {
        val parts = listOf(
            types?.map { it.name }?.sorted()?.joinToString(",").orEmpty(),
            webhooks?.map { it.lowercase() }?.sorted()?.joinToString(",").orEmpty(),
            window?.let { "${it.days}|${it.start}|${it.end}" }.orEmpty(),
        )
        return if (parts.all { it.isEmpty() }) "" else Integer.toHexString(parts.joinToString(";").hashCode())
    }

    /** A clock that went backwards (e.g. a time change) does not block triggers. */
    internal fun allows(lastAcceptedMs: Long?, nowMs: Long): Boolean =
        lastAcceptedMs == null || nowMs < lastAcceptedMs || nowMs - lastAcceptedMs >= MIN_INTERVAL_MS

    /**
     * A running sync stays and the new trigger runs after it. Work that only waits (for the
     * network or a retry backoff) is replaced, so a new trigger is not lost behind a delay of
     * up to some hours.
     */
    internal fun policyFor(states: List<WorkInfo.State>): ExistingWorkPolicy =
        if (WorkInfo.State.RUNNING in states) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE

    /** All targets together: other apps can make many different targets, so a total cap stays. */
    const val MAX_TRIGGERS_PER_MINUTE = 10
    internal fun withinGlobalCap(recentMs: List<Long>, nowMs: Long): Boolean =
        recentMs.count { nowMs - it in 0 until 60_000 } < MAX_TRIGGERS_PER_MINUTE

    /** "heart_rate", "HEART-RATE" and " heart rate " all name HEART_RATE. Unknown: null. */
    internal fun parseType(name: String): HealthDataType? {
        val key = name.trim().uppercase().replace('-', '_').replace(' ', '_')
        return HealthDataType.entries.firstOrNull { it.name == key }
    }

    /** Null: no filter. Empty list: the extra was set, but no name is known, so nothing syncs. */
    internal fun parseTypes(raw: String?): List<HealthDataType>? {
        if (raw == null || raw.isBlank()) return null
        return raw.split(',').filter { it.isNotBlank() }.mapNotNull(::parseType).distinct()
    }

    private fun hostOf(url: String): String? =
        runCatching { URI(if ("://" in url) url else "//$url").host }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** How the intent API names a webhook: its name, or its host when it has no name. Same label as the Webhooks screen. */
    fun webhookKey(config: WebhookConfig): String = config.name.trim().ifEmpty { hostOf(config.url) ?: config.url }

    /** Null: no filter. Empty list: the extra was set, but it holds no value. */
    internal fun parseWebhooks(raw: String?): List<String>? {
        if (raw == null || raw.isBlank()) return null
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /** Value for the "webhooks" extra. Empty selection: null, the extra is left out and all enabled webhooks sync. */
    fun webhooksExtra(keys: Collection<String>): String? = keys.sorted().joinToString(",").ifEmpty { null }

    /** The enabled webhooks that match a name (any case) or a URL. A name that matches nothing is dropped. */
    internal fun resolveWebhooks(keys: Collection<String>, configs: List<WebhookConfig>): List<WebhookConfig> =
        configs.filter { config ->
            config.isEnabled && keys.any { key -> key.equals(webhookKey(config), ignoreCase = true) || key.equals(config.name.trim(), ignoreCase = true) || key == config.url }
        }

    /**
     * Reads the range extras. A start or end wins over days, because an automation runs with
     * nobody to see an error: a clear date is better than a skipped sync. A bad value is
     * [WindowResult.Invalid], so a typo never turns into a full sync.
     */
    internal fun parseWindow(
        days: String?,
        start: String?,
        end: String?,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Instant = Instant.now(),
        preset: String? = null,
    ): WindowResult {
        // A day by name. Start and days win, like for the other extras.
        if (!preset.isNullOrBlank() && start.isNullOrBlank() && end.isNullOrBlank() && days.isNullOrBlank()) {
            val today = now.atZone(zone).toLocalDate()
            return when (preset.trim().lowercase()) {
                "today" -> WindowResult.Valid(SyncWindow(start = today.atStartOfDay(zone).toInstant()))
                "yesterday" -> WindowResult.Valid(SyncWindow(start = today.minusDays(1).atStartOfDay(zone).toInstant(), end = today.atStartOfDay(zone).toInstant()))
                else -> WindowResult.Invalid("range must be today or yesterday")
            }
        }
        val params = buildMap {
            start?.let { put(EXTRA_START, it) }
            end?.let { put(EXTRA_END, it) }
        }
        return when (val range = LocalHttpRange.parse(params, zone, now)) {
            is LocalHttpRange.Result.Valid -> WindowResult.Valid(SyncWindow(start = range.start, end = range.end))
            is LocalHttpRange.Result.Invalid -> WindowResult.Invalid(range.message)
            LocalHttpRange.Result.None -> {
                if (days.isNullOrBlank()) return WindowResult.None
                val count = days.trim().toIntOrNull()
                if (count == null || count !in 1..MAX_DAYS) WindowResult.Invalid("days must be 1 to $MAX_DAYS")
                else WindowResult.Valid(SyncWindow(days = count))
            }
        }
    }

    /** Reads a map of range extras, the same keys the intent uses. */
    internal fun parseWindow(extras: Map<String, String>): WindowResult =
        parseWindow(extras[EXTRA_DAYS], extras[EXTRA_START], extras[EXTRA_END], preset = extras[EXTRA_RANGE])

    /** The name of a type in the intent API, e.g. "heart_rate". The app shows it, so nobody guesses. */
    fun apiName(type: HealthDataType): String = type.name.lowercase()

    /** Value for the "types" extra. Empty selection: null, the extra is left out and all enabled types sync. */
    fun typesExtra(types: Collection<HealthDataType>): String? =
        types.map(::apiName).sorted().joinToString(",").ifEmpty { null }

    /** Range extras for a UI choice, in the order of the intent API. */
    fun windowExtras(days: Int?, start: LocalDate?, end: LocalDate?): Map<String, String> = buildMap {
        if (start != null) {
            put(EXTRA_START, start.toString())
            end?.let { put(EXTRA_END, it.toString()) }
        } else if (days != null) {
            put(EXTRA_DAYS, days.toString())
        }
    }

    fun adbCommand(
        packageName: String,
        types: Collection<HealthDataType>,
        window: Map<String, String> = emptyMap(),
        webhooks: Collection<String> = emptyList(),
        automation: String? = null,
    ): String =
        buildString {
            append("adb shell am broadcast -a $ACTION_SYNC -p $packageName")
            if (automation != null) {
                append(" --es $EXTRA_AUTOMATION ${shellQuote(automation)}")
                return@buildString
            }
            typesExtra(types)?.let { append(" --es $EXTRA_TYPES $it") }
            webhooksExtra(webhooks)?.let { append(" --es $EXTRA_WEBHOOKS ${shellQuote(it)}") }
            window.forEach { (key, value) -> append(" --es $key $value") }
        }

    /** Single quotes keep a name with spaces in one piece. adb runs the line in a shell. */
    internal fun shellQuote(value: String): String =
        if (value.all { it.isLetterOrDigit() || it in "_-.,:/@" }) value else "'" + value.replace("'", "'\\''") + "'"

    private fun isLoopback(url: String): Boolean {
        // A gRPC target may be a bare host:port, which needs "//" to parse.
        val target = url.trim().let { if ("://" in it) it else "//$it" }
        val host = runCatching { URI(target).host }.getOrNull()
        return host == "localhost" || host == "[::1]" || host?.startsWith("127.") == true
    }

    private val PHYSICAL_TRANSPORTS = listOf(
        NetworkCapabilities.TRANSPORT_WIFI,
        NetworkCapabilities.TRANSPORT_CELLULAR,
        NetworkCapabilities.TRANSPORT_ETHERNET,
        NetworkCapabilities.TRANSPORT_BLUETOOTH,
    )

    /**
     * False without an active network, also when the system still blocks it for an app that a
     * broadcast just woke ("Unable to resolve host"). A VPN stays active with nothing under
     * it, so the network must have a physical transport.
     */
    private fun hasUsableNetwork(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return PHYSICAL_TRANSPORTS.any(capabilities::hasTransport)
    }

    /**
     * Wait for a connection only when the app has no usable network and a webhook needs one.
     * [NetworkType.CONNECTED] also demands working internet, so it must not apply to a LAN
     * without internet (that network is usable) or to webhooks on this device.
     */
    internal fun needsNetworkWait(hasUsableNetwork: Boolean, webhookUrls: List<String>): Boolean =
        !hasUsableNetwork && webhookUrls.any { !isLoopback(it) }

    /** Starts a saved automation by name. False, and nothing starts, for an unknown name or a broken range. */
    fun requestAutomation(context: Context, name: String, source: String = "intent", raw: String = "", caller: String? = null): Boolean {
        val automation = Automation.find(name, PreferencesManager(context).getAutomations()) ?: run {
            AutomationLog.add(context, via(source), "ignored", raw, name, "No automation with this name", caller = caller)
            return false
        }
        val window = when (val result = automation.window()) {
            is WindowResult.Invalid -> {
                AutomationLog.add(context, via(source), "ignored", raw, automation.name, result.message, caller = caller)
                return false
            }
            is WindowResult.Valid -> result.window
            WindowResult.None -> null
        }
        return request(
            context, source,
            types = automation.typeList().ifEmpty { null },
            window = window,
            webhooks = automation.webhooks.toList().ifEmpty { null },
            automation = automation.name,
            raw = raw,
            caller = caller,
        )
    }

    /** The word the log shows for what started the run. */
    internal fun via(source: String): String = when (source) {
        "intent", "tasker", "tile", "widget", "app" -> source
        else -> "app"
    }

    /** Starts a sync. Returns false, and does nothing, when the last trigger was under a minute ago. */
    fun request(
        context: Context,
        source: String,
        nowMs: Long = System.currentTimeMillis(),
        types: List<HealthDataType>? = null,
        window: SyncWindow? = null,
        webhooks: List<String>? = null,
        automation: String? = null,
        raw: String = "",
        caller: String? = null,
    ): Boolean {
        val prefs = PreferencesManager(context)
        val enabledConfigs = prefs.getWebhookConfigs().filter { it.isEnabled }
        fun refuse(reason: String): Boolean {
            AutomationLog.add(context, via(source), "ignored", raw, automation, reason, nowMs, caller)
            return false
        }
        // A webhook list that matches nothing must never turn into "all webhooks".
        if (webhooks != null && resolveWebhooks(webhooks, enabledConfigs).isEmpty()) return refuse("No enabled webhook matches")
        val target = targetId(types, window, webhooks)
        if (!allows(prefs.getLastTriggerTime(target), nowMs)) return refuse("Same request under a minute ago")
        val recent = prefs.getRecentTriggers()
        if (!withinGlobalCap(recent, nowMs)) return refuse("Too many triggers in a minute")
        val logId = AutomationLog.add(context, via(source), "started", raw, automation, null, nowMs, caller)
        prefs.setLastTriggerTime(nowMs, target)
        prefs.setRecentTriggers(recent.filter { nowMs - it in 0 until 60_000 } + nowMs)
        val webhookUrls = (if (webhooks != null) resolveWebhooks(webhooks, enabledConfigs) else enabledConfigs).map { it.url }
        val constraints = Constraints.Builder()
        if (needsNetworkWait(hasUsableNetwork(context), webhookUrls)) {
            constraints.setRequiredNetworkType(NetworkType.CONNECTED)
        }
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(constraints.build())
            .setInputData(
                workDataOf(
                    *listOfNotNull(
                        // The webhook log knows "intent" and "manual", so the new names map to those.
                        SyncWorker.KEY_SYNC_TYPE to when (source) { "tasker" -> "intent"; "app" -> "manual"; else -> source },
                        SyncWorker.KEY_LOG_ID to logId,
                        types?.let { SyncWorker.KEY_TYPES to it.map(HealthDataType::name).toTypedArray() },
                        webhooks?.let { SyncWorker.KEY_WEBHOOKS to it.toTypedArray() },
                        window?.days?.let { SyncWorker.KEY_DAYS to it },
                        window?.start?.let { SyncWorker.KEY_START_MS to it.toEpochMilli() },
                        window?.end?.let { SyncWorker.KEY_END_MS to it.toEpochMilli() },
                    ).toTypedArray()
                )
            )
            .build()
        val workName = if (target.isEmpty()) WORK_NAME else "${WORK_NAME}_$target"
        val workManager = WorkManager.getInstance(context)
        val states = runCatching { workManager.getWorkInfosForUniqueWork(workName).get().map { it.state } }
        // When the state is unknown, keep: that never cancels a running sync.
        val policy = states.map(::policyFor).getOrDefault(ExistingWorkPolicy.KEEP)
        workManager.enqueueUniqueWork(workName, policy, request)
        return true
    }
}
