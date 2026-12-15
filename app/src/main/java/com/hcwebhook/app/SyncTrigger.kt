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
    /** Optional. Last N days, 1 to [MAX_DAYS]. */
    const val EXTRA_DAYS = "days"
    /** Optional. ISO-8601 instant, date (YYYY-MM-DD) or epoch milliseconds. Wins over [EXTRA_DAYS]. */
    const val EXTRA_START = "start"
    /** Optional, needs [EXTRA_START]. Same formats. Missing: now. A date means the end of that day. */
    const val EXTRA_END = "end"
    const val MAX_DAYS = 365
    const val MIN_INTERVAL_MS = 60_000L
    private const val WORK_NAME = "triggered_sync"

    /** A clock that went backwards (e.g. a time change) does not block triggers. */
    internal fun allows(lastAcceptedMs: Long?, nowMs: Long): Boolean =
        lastAcceptedMs == null || nowMs < lastAcceptedMs || nowMs - lastAcceptedMs >= MIN_INTERVAL_MS

    /**
     * A running sync stays. Work that only waits (for the network or a retry backoff) is
     * replaced, so a new trigger is not lost behind a delay of up to some hours.
     */
    internal fun policyFor(states: List<WorkInfo.State>): ExistingWorkPolicy =
        if (WorkInfo.State.RUNNING in states) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE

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
    ): WindowResult {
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
    ): String =
        buildString {
            append("adb shell am broadcast -a $ACTION_SYNC -p $packageName")
            typesExtra(types)?.let { append(" --es $EXTRA_TYPES $it") }
            window.forEach { (key, value) -> append(" --es $key $value") }
        }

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

    /** Starts a sync. Returns false, and does nothing, when the last trigger was under a minute ago. */
    fun request(
        context: Context,
        source: String,
        nowMs: Long = System.currentTimeMillis(),
        types: List<HealthDataType>? = null,
        window: SyncWindow? = null,
    ): Boolean {
        val prefs = PreferencesManager(context)
        if (!allows(prefs.getLastTriggerTime(), nowMs)) return false
        prefs.setLastTriggerTime(nowMs)
        val webhookUrls = prefs.getWebhookConfigs().filter { it.isEnabled }.map { it.url }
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
                        SyncWorker.KEY_SYNC_TYPE to source,
                        types?.let { SyncWorker.KEY_TYPES to it.map(HealthDataType::name).toTypedArray() },
                        window?.days?.let { SyncWorker.KEY_DAYS to it },
                        window?.start?.let { SyncWorker.KEY_START_MS to it.toEpochMilli() },
                        window?.end?.let { SyncWorker.KEY_END_MS to it.toEpochMilli() },
                    ).toTypedArray()
                )
            )
            .build()
        val workManager = WorkManager.getInstance(context)
        val states = runCatching { workManager.getWorkInfosForUniqueWork(WORK_NAME).get().map { it.state } }
        // When the state is unknown, keep: that never cancels a running sync.
        val policy = states.map(::policyFor).getOrDefault(ExistingWorkPolicy.KEEP)
        workManager.enqueueUniqueWork(WORK_NAME, policy, request)
        return true
    }
}
