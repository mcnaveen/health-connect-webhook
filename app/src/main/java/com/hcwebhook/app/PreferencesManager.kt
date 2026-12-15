package com.hcwebhook.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.hcwebhook.app.ui.AppearanceState

enum class SyncMode {
    INTERVAL,    // Continuous sync at specified interval
    SCHEDULED    // Sync at specific times (morning & evening)
}

class PreferencesManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "hc_webhook_prefs"
        private const val KEY_LAST_SYNC_TS_PREFIX = "last_sync_ts_"
        private const val KEY_LAST_SYNC_IDS_PREFIX = "last_sync_ids_"
        private const val KEY_BUCKET_DEDUP = "bucket_dedup"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_MCP_ENABLED = "mcp_enabled"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_EXTERNAL_TRIGGER = "external_trigger"
        private const val KEY_RECENT_TRIGGERS = "recent_triggers"
        private const val KEY_AUTOMATIONS = "automations"
        private const val KEY_ANNOUNCE_RESULTS = "announce_results"
        private const val KEY_AUTOMATION_LOG = "automation_log"
        private const val KEY_TODAY_SNAPSHOT = "widget_today"
        private const val KEY_MCP_SYNC_ALLOWED = "mcp_sync_allowed"
        private const val KEY_CHANGES_TOKEN_PREFIX = "changes_token_"
        private const val KEY_LAST_STEPS_SYNC_TS = "last_steps_sync_ts"
        private const val KEY_LAST_SLEEP_SYNC_TS = "last_sleep_sync_ts"
        private const val KEY_SYNC_INTERVAL_MINUTES = "sync_interval_minutes"
        private const val KEY_WEBHOOK_URLS = "webhook_urls"
        private const val KEY_WEBHOOK_CONFIGS = "webhook_configs"
        private const val KEY_FAILING_WEBHOOK_URLS = "failing_webhook_urls"
        private const val KEY_ENABLED_DATA_TYPES = "enabled_data_types"
        private const val KEY_WEBHOOK_LOGS = "webhook_logs"
        private const val KEY_LAST_SYNC_TIME = "last_sync_time"
        private const val KEY_LAST_SYNC_SUMMARY = "last_sync_summary"
        private const val DEFAULT_SYNC_INTERVAL_MINUTES = 60
        private const val MAX_LOGS = 100
        private const val KEY_SCHEDULED_SYNC_ENABLED = "scheduled_sync_enabled"
        private const val KEY_MORNING_SYNC_HOUR = "morning_sync_hour"
        private const val KEY_MORNING_SYNC_MINUTE = "morning_sync_minute"
        private const val KEY_EVENING_SYNC_HOUR = "evening_sync_hour"
        private const val KEY_EVENING_SYNC_MINUTE = "evening_sync_minute"
        private const val KEY_SYNC_MODE = "sync_mode"
        private const val KEY_SCHEDULED_SYNCS = "scheduled_syncs"
        private const val KEY_KNOWN_GRANTED_PERMISSIONS = "known_granted_permissions"
        private const val KEY_HAS_SEEN_ONBOARDING = "has_seen_onboarding"
        private const val KEY_LAST_TRIGGER_TIME = "last_trigger_time"
        private const val KEY_TIMESTAMP_STYLE = "timestamp_style"
        private const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
        private const val KEY_LOCAL_TCP_ENABLED = "local_tcp_enabled"
        private const val KEY_LOCAL_TCP_PORT = "local_tcp_port"
        private const val DEFAULT_LOCAL_TCP_PORT = 8787
        private const val KEY_LOCAL_HTTP_AUTH_ENABLED = "local_http_auth_enabled"
        private const val KEY_LOCAL_HTTP_TOKEN = "local_http_token"
        private const val KEY_NOTIFICATION_CONFIGS = "notification_configs"
        private const val KEY_HR_DOWNSAMPLE_MINUTES = "hr_downsample_minutes"
        private const val KEY_STEPS_RESOLUTION_MINUTES = "steps_resolution_minutes"
        private const val KEY_DATA_TYPE_RESOLUTIONS = "data_type_resolutions"
        private const val KEY_BATTERY_BANNER_DISMISSED = "battery_banner_dismissed"
        private const val KEY_MAX_LOGS = "max_logs"
        private const val KEY_LOCAL_FEEDBACK = "local_feedback"
        private const val KEY_FIRST_OPEN_TIME = "first_open_time"
        private const val KEY_WEEKLY_FEEDBACK_PROMPT_DISMISSED = "weekly_feedback_prompt_dismissed"
        private const val WEEKLY_FEEDBACK_PROMPT_MS = 7L * 24 * 60 * 60 * 1000
        val MAX_LOG_OPTIONS = listOf(50, 100, 500)
        private const val DEFAULT_MAX_LOGS = 100
        private const val MAX_LOCAL_FEEDBACK = 50
    }


    fun getLastStepsSyncTimestamp(): Long? {
        val timestamp = prefs.getLong(KEY_LAST_STEPS_SYNC_TS, -1)
        return if (timestamp == -1L) null else timestamp
    }

    fun setLastStepsSyncTimestamp(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_STEPS_SYNC_TS, timestamp).apply()
    }

    fun getLastSleepSyncTimestamp(): Long? {
        val timestamp = prefs.getLong(KEY_LAST_SLEEP_SYNC_TS, -1)
        return if (timestamp == -1L) null else timestamp
    }

    fun setLastSleepSyncTimestamp(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SLEEP_SYNC_TS, timestamp).apply()
    }

    fun getSyncIntervalMinutes(): Int {
        return prefs.getInt(KEY_SYNC_INTERVAL_MINUTES, DEFAULT_SYNC_INTERVAL_MINUTES)
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_SYNC_INTERVAL_MINUTES, minutes).apply()
    }

    fun getWebhookUrls(): List<String> {
        val urlsString = prefs.getString(KEY_WEBHOOK_URLS, "") ?: ""
        return if (urlsString.isEmpty()) emptyList() else urlsString.split(",")
    }

    fun setWebhookUrls(urls: List<String>) {
        val urlsString = urls.joinToString(",")
        prefs.edit().putString(KEY_WEBHOOK_URLS, urlsString).apply()
    }

    fun getWebhookConfigs(): List<WebhookConfig> {
        val configsJson = prefs.getString(KEY_WEBHOOK_CONFIGS, null)
        
        // If we have new format configs, use them
        if (configsJson != null) {
            return try {
                Json.decodeFromString<List<WebhookConfig>>(configsJson)
            } catch (e: Exception) {
                // If JSON parsing fails, fall back to old format
                getWebhookUrls().map { WebhookConfig.fromUrl(it) }
            }
        }
        
        // Fall back to old format for backward compatibility
        return getWebhookUrls().map { WebhookConfig.fromUrl(it) }
    }

    // URLs of webhooks whose last sync failed. Not part of settings export.
    fun getFailingWebhookUrls(): Set<String> =
        prefs.getStringSet(KEY_FAILING_WEBHOOK_URLS, null)?.toSet().orEmpty()

    fun setWebhookFailing(url: String, failing: Boolean) {
        val current = getFailingWebhookUrls()
        val updated = if (failing) current + url else current - url
        if (updated != current) {
            prefs.edit().putStringSet(KEY_FAILING_WEBHOOK_URLS, updated).apply()
        }
    }

    fun setWebhookConfigs(configs: List<WebhookConfig>) {
        val configsJson = Json.encodeToString(configs)
        prefs.edit().putString(KEY_WEBHOOK_CONFIGS, configsJson).apply()
        
        // Also update old format for backward compatibility
        val urls = configs.map { it.url }
        setWebhookUrls(urls)
    }


    fun getEnabledDataTypes(): Set<HealthDataType> {
        val typesString = prefs.getString(KEY_ENABLED_DATA_TYPES, "") ?: ""
        return if (typesString.isEmpty()) {
            emptySet()
        } else {
            typesString.split(",").mapNotNull {
                try { HealthDataType.valueOf(it) } catch (e: Exception) { null }
            }.toSet()
        }
    }

    fun setEnabledDataTypes(types: Set<HealthDataType>) {
        val typesString = types.joinToString(",") { it.name }
        prefs.edit().putString(KEY_ENABLED_DATA_TYPES, typesString).apply()
    }

    fun getKnownGrantedPermissions(): Set<String> {
        return prefs.getStringSet(KEY_KNOWN_GRANTED_PERMISSIONS, emptySet()) ?: emptySet()
    }

    fun setKnownGrantedPermissions(permissions: Set<String>) {
        prefs.edit().putStringSet(KEY_KNOWN_GRANTED_PERMISSIONS, permissions).apply()
    }

    fun getLastSyncTimestamp(type: HealthDataType): Long? {
        val timestamp = prefs.getLong(KEY_LAST_SYNC_TS_PREFIX + type.name, -1)
        return if (timestamp == -1L) null else timestamp
    }

    /**
     * Stores [type]'s last sync timestamp and the ids of the records sent at that exact
     * millisecond, so the next sync does not send them again (see [ChangedRecords.keeps]).
     */
    fun setLastSyncTimestamp(type: HealthDataType, timestamp: Long, boundaryIds: Set<String> = emptySet()) {
        prefs.edit()
            .putLong(KEY_LAST_SYNC_TS_PREFIX + type.name, timestamp)
            .putStringSet(KEY_LAST_SYNC_IDS_PREFIX + type.name, boundaryIds)
            .apply()
    }

    /** Ids of the records sent at [type]'s last sync timestamp. */
    fun getLastSyncBoundaryIds(type: HealthDataType): Set<String> =
        prefs.getStringSet(KEY_LAST_SYNC_IDS_PREFIX + type.name, null)?.toSet().orEmpty()

    /** Health Connect Changes API token for this type, used to find edited and deleted records. */
    fun getChangesToken(type: HealthDataType): String? =
        prefs.getString(KEY_CHANGES_TOKEN_PREFIX + type.name, null)

    fun setChangesToken(type: HealthDataType, token: String?) {
        val key = KEY_CHANGES_TOKEN_PREFIX + type.name
        if (token == null) prefs.edit().remove(key).apply() else prefs.edit().putString(key, token).apply()
    }

    fun getWebhookLogs(): List<WebhookLog> {
        val logsJson = prefs.getString(KEY_WEBHOOK_LOGS, null) ?: return emptyList()
        return try {
            Json.decodeFromString<List<WebhookLog>>(logsJson)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getMaxLogs(): Int = prefs.getInt(KEY_MAX_LOGS, DEFAULT_MAX_LOGS)

    fun setMaxLogs(max: Int) {
        prefs.edit().putInt(KEY_MAX_LOGS, max).apply()
        val current = getWebhookLogs()
        if (current.size > max) {
            prefs.edit().putString(KEY_WEBHOOK_LOGS, Json.encodeToString(current.take(max))).apply()
        }
    }

    fun addWebhookLog(log: WebhookLog) {
        val currentLogs = getWebhookLogs().toMutableList()
        currentLogs.add(0, log)
        val trimmedLogs = currentLogs.take(getMaxLogs())
        val logsJson = Json.encodeToString(trimmedLogs)
        prefs.edit().putString(KEY_WEBHOOK_LOGS, logsJson).apply()
    }

    fun removeWebhookLog(id: String) {
        val updated = getWebhookLogs().filter { it.id != id }
        val logsJson = Json.encodeToString(updated)
        prefs.edit().putString(KEY_WEBHOOK_LOGS, logsJson).apply()
    }

    fun removeWebhookLogs(ids: Set<String>) {
        val updated = getWebhookLogs().filter { it.id !in ids }
        prefs.edit().putString(KEY_WEBHOOK_LOGS, Json.encodeToString(updated)).apply()
    }

    fun clearWebhookLogs() {
        prefs.edit().remove(KEY_WEBHOOK_LOGS).apply()
    }

    fun isScheduledSyncEnabled(): Boolean {
        return prefs.getBoolean(KEY_SCHEDULED_SYNC_ENABLED, true)
    }

    fun setScheduledSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCHEDULED_SYNC_ENABLED, enabled).apply()
    }

    fun getMorningSyncHour(): Int = prefs.getInt(KEY_MORNING_SYNC_HOUR, 8)
    fun getMorningSyncMinute(): Int = prefs.getInt(KEY_MORNING_SYNC_MINUTE, 0)

    fun setMorningSyncTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(KEY_MORNING_SYNC_HOUR, hour)
            .putInt(KEY_MORNING_SYNC_MINUTE, minute)
            .apply()
    }

    fun getEveningSyncHour(): Int = prefs.getInt(KEY_EVENING_SYNC_HOUR, 21)
    fun getEveningSyncMinute(): Int = prefs.getInt(KEY_EVENING_SYNC_MINUTE, 0)

    fun setEveningSyncTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(KEY_EVENING_SYNC_HOUR, hour)
            .putInt(KEY_EVENING_SYNC_MINUTE, minute)
            .apply()
    }

    fun getSyncMode(): SyncMode {
        val modeString = prefs.getString(KEY_SYNC_MODE, SyncMode.INTERVAL.name) ?: SyncMode.INTERVAL.name
        return try {
            SyncMode.valueOf(modeString)
        } catch (e: Exception) {
            SyncMode.INTERVAL // Default to interval mode for backward compatibility
        }
    }

    fun setSyncMode(mode: SyncMode) {
        prefs.edit().putString(KEY_SYNC_MODE, mode.name).apply()
    }

    fun getScheduledSyncs(): List<ScheduledSync> {
        val syncsJson = prefs.getString(KEY_SCHEDULED_SYNCS, null)
        
        if (syncsJson != null) {
            return try {
                Json.decodeFromString<List<ScheduledSync>>(syncsJson)
            } catch (e: Exception) {
                // If JSON parsing fails, persist defaults so schedule IDs stay stable
                val defaults = getDefaultScheduledSyncs()
                setScheduledSyncs(defaults)
                defaults
            }
        }
        
        // For backward compatibility, migrate from old morning/evening settings
        val morningHour = getMorningSyncHour()
        val morningMinute = getMorningSyncMinute()
        val eveningHour = getEveningSyncHour()
        val eveningMinute = getEveningSyncMinute()
        
        // Check if these are default values (8:00 and 21:00)
        val isDefaultValues = morningHour == 8 && morningMinute == 0 && eveningHour == 21 && eveningMinute == 0
        
        val syncs = if (isDefaultValues) {
            getDefaultScheduledSyncs()
        } else {
            // Migrate user's custom times
            listOf(
                ScheduledSync.create(morningHour, morningMinute, "Morning"),
                ScheduledSync.create(eveningHour, eveningMinute, "Evening")
            )
        }
        // Persist so AlarmManager PendingIntent request codes stay stable across restarts
        setScheduledSyncs(syncs)
        return syncs
    }

    fun setScheduledSyncs(syncs: List<ScheduledSync>) {
        val syncsJson = Json.encodeToString(syncs)
        prefs.edit().putString(KEY_SCHEDULED_SYNCS, syncsJson).apply()
    }
    
    private fun getDefaultScheduledSyncs(): List<ScheduledSync> {
        return listOf(
            ScheduledSync.create(8, 0, "Morning"),
            ScheduledSync.create(21, 0, "Evening")
        )
    }

    fun getLastSyncTime(): Long? {
        val timestamp = prefs.getLong(KEY_LAST_SYNC_TIME, -1)
        return if (timestamp == -1L) null else timestamp
    }

    fun setLastSyncTime(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_TIME, timestamp).apply()
    }

    /** When the tile, widget or broadcast last started a sync (see SyncTrigger). */
    fun getLastTriggerTime(target: String = ""): Long? =
        prefs.getLong(triggerKey(target), -1L).takeIf { it >= 0 }

    fun setLastTriggerTime(timestamp: Long, target: String = "") {
        prefs.edit().putLong(triggerKey(target), timestamp).apply()
    }

    fun getRecentTriggers(): List<Long> =
        prefs.getString(KEY_RECENT_TRIGGERS, "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }

    fun setRecentTriggers(times: List<Long>) {
        prefs.edit().putString(KEY_RECENT_TRIGGERS, times.joinToString(",")).apply()
    }

    /** Empty target: the old key, so a limit that is running stays. */
    private fun triggerKey(target: String) = if (target.isEmpty()) KEY_LAST_TRIGGER_TIME else "${KEY_LAST_TRIGGER_TIME}_$target"

    fun getLastSyncSummary(): String? {
        return prefs.getString(KEY_LAST_SYNC_SUMMARY, null)
    }

    fun setLastSyncSummary(summary: String) {
        prefs.edit().putString(KEY_LAST_SYNC_SUMMARY, summary).apply()
    }

    fun hasSeenOnboarding(): Boolean = prefs.getBoolean(KEY_HAS_SEEN_ONBOARDING, false)

    /**
     * Stores the timestamp style on the first launch with this setting. Existing installs keep
     * UTC so their automations do not break; new installs get local time. Call this before
     * onboarding can mark the install as seen.
     */
    fun initTimestampStyle() {
        if (prefs.contains(KEY_TIMESTAMP_STYLE)) return
        val isExistingUser = hasSeenOnboarding() || prefs.contains(KEY_WEBHOOK_CONFIGS)
        setTimestampStyle(if (isExistingUser) TimestampStyle.UTC else TimestampStyle.LOCAL)
    }

    fun getTimestampStyle(): TimestampStyle =
        prefs.getString(KEY_TIMESTAMP_STYLE, null)
            ?.let { stored -> TimestampStyle.entries.firstOrNull { it.name == stored } }
            ?: TimestampStyle.UTC

    fun setTimestampStyle(style: TimestampStyle) {
        prefs.edit().putString(KEY_TIMESTAMP_STYLE, style.name).apply()
    }

    fun payloadTime(): PayloadTime = PayloadTime(getTimestampStyle())

    /**
     * Stores the bucket total setting on the first launch with it. Existing installs keep the
     * raw sum so their hourly values do not change; new installs count overlapping apps once.
     * Call this before onboarding can mark the install as seen.
     */
    fun initBucketDedup() {
        if (prefs.contains(KEY_BUCKET_DEDUP)) return
        val isExistingUser = hasSeenOnboarding() || prefs.contains(KEY_WEBHOOK_CONFIGS)
        setBucketDedup(!isExistingUser)
    }

    /** N-minute steps, distance and active calories from the Health Connect aggregate. */
    fun isBucketDedup(): Boolean = prefs.getBoolean(KEY_BUCKET_DEDUP, false)

    fun setBucketDedup(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUCKET_DEDUP, enabled).apply()
    }

    fun getTodaySnapshot(): TodaySnapshot? =
        prefs.getString(KEY_TODAY_SNAPSHOT, null)?.let { runCatching { Json.decodeFromString<TodaySnapshot>(it) }.getOrNull() }

    fun setTodaySnapshot(snapshot: TodaySnapshot) {
        prefs.edit().putString(KEY_TODAY_SNAPSHOT, Json.encodeToString(snapshot)).apply()
    }

    /** Ask for the device screen lock when the app opens (see [AppLock]). */
    /** Other apps may start a sync with the broadcast intent or the Tasker plugin. On by default, so existing automations keep working. */
    fun isExternalTriggerAllowed(): Boolean = prefs.getBoolean(KEY_EXTERNAL_TRIGGER, true)

    fun setExternalTriggerAllowed(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_EXTERNAL_TRIGGER, allowed).apply()
    }

    /** The named automations the user saved. */
    fun getAutomations(): List<Automation> =
        runCatching { Json.decodeFromString<List<Automation>>(prefs.getString(KEY_AUTOMATIONS, null) ?: "[]") }.getOrDefault(emptyList())

    fun setAutomations(list: List<Automation>) {
        prefs.edit().putString(KEY_AUTOMATIONS, Json.encodeToString(list)).apply()
    }

    /** Tell Tasker and MacroDroid how each sync ended (see [SyncEvents]). Off by default. */
    fun isAnnounceResultsEnabled(): Boolean = prefs.getBoolean(KEY_ANNOUNCE_RESULTS, false)

    fun setAnnounceResultsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANNOUNCE_RESULTS, enabled).apply()
    }

    /** The automation log as JSON. See [AutomationLog]. */
    fun getAutomationLogJson(): String = prefs.getString(KEY_AUTOMATION_LOG, "[]") ?: "[]"

    fun setAutomationLogJson(json: String) {
        prefs.edit().putString(KEY_AUTOMATION_LOG, json).apply()
    }

    fun isAppLockEnabled(): Boolean = prefs.getBoolean(KEY_APP_LOCK, false)

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    /** MCP server on the local HTTP server, at /mcp. Off until the user turns it on. */
    fun isMcpEnabled(): Boolean = prefs.getBoolean(KEY_MCP_ENABLED, false)

    fun setMcpEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MCP_ENABLED, enabled).apply()
    }

    /** Whether MCP clients can start a sync (the sync_now tool). Off by default. */
    fun isMcpSyncAllowed(): Boolean = prefs.getBoolean(KEY_MCP_SYNC_ALLOWED, false)

    fun setMcpSyncAllowed(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_MCP_SYNC_ALLOWED, allowed).apply()
    }

    /** Colors from the wallpaper instead of the brand colors (Android 12+). */
    fun isDynamicColor(): Boolean = prefs.getBoolean(KEY_DYNAMIC_COLOR, false)

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        AppearanceState.dynamicColor.value = enabled
    }

    fun setHasSeenOnboarding() {
        prefs.edit().putBoolean(KEY_HAS_SEEN_ONBOARDING, true).apply()
    }

    fun getLastSeenVersionCode(): Int =
        prefs.getInt(KEY_LAST_SEEN_VERSION_CODE, 0)

    fun setLastSeenVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_LAST_SEEN_VERSION_CODE, versionCode).apply()
    }

    fun isLocalTcpEnabled(): Boolean {
        return prefs.getBoolean(KEY_LOCAL_TCP_ENABLED, false)
    }

    fun setLocalTcpEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_TCP_ENABLED, enabled).apply()
    }

    fun getLocalTcpPort(): Int {
        val configuredPort = prefs.getInt(KEY_LOCAL_TCP_PORT, DEFAULT_LOCAL_TCP_PORT)
        return if (configuredPort in 1024..65535) configuredPort else DEFAULT_LOCAL_TCP_PORT
    }

    fun setLocalTcpPort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        prefs.edit().putInt(KEY_LOCAL_TCP_PORT, safePort).apply()
    }

    fun isLocalHttpAuthEnabled(): Boolean = prefs.getBoolean(KEY_LOCAL_HTTP_AUTH_ENABLED, false)

    fun setLocalHttpAuthEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_HTTP_AUTH_ENABLED, enabled).apply()
    }

    fun getLocalHttpToken(): String {
        val existing = prefs.getString(KEY_LOCAL_HTTP_TOKEN, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_LOCAL_HTTP_TOKEN, generated).apply()
        return generated
    }

    fun regenerateLocalHttpToken(): String {
        val token = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_LOCAL_HTTP_TOKEN, token).apply()
        return token
    }

    fun getNotificationConfigs(): List<NotificationConfig> {
        val configsJson = prefs.getString(KEY_NOTIFICATION_CONFIGS, null)
        if (configsJson != null) {
            return try {
                Json.decodeFromString<List<NotificationConfig>>(configsJson)
            } catch (e: Exception) {
                emptyList()
            }
        }
        return emptyList()
    }

    fun setNotificationConfigs(configs: List<NotificationConfig>) {
        val configsJson = Json.encodeToString(configs)
        prefs.edit().putString(KEY_NOTIFICATION_CONFIGS, configsJson).apply()
    }

    /**
     * Heart rate downsampling interval in minutes. 0 means full resolution
     * (every raw sample is sent). A positive value groups samples into buckets
     * of that size and sends one avg/min/max summary per bucket, shrinking the
     * payload. Defaults to 0 to preserve the existing full-resolution behavior.
     */
    fun getHeartRateDownsampleMinutes(): Int =
        getDataTypeResolution(HealthDataType.HEART_RATE)

    fun setHeartRateDownsampleMinutes(minutes: Int) {
        setDataTypeResolution(HealthDataType.HEART_RATE, minutes.coerceAtLeast(0))
    }

    /**
     * Steps resolution in minutes: negative = daily cumulative total (default,
     * the original behavior), 0 = full (every raw interval), positive = group raw
     * intervals into buckets of that size and sum the counts. Controls how
     * granular the step data sent to webhooks is.
     */
    fun getStepsResolutionMinutes(): Int =
        getDataTypeResolution(HealthDataType.STEPS)

    fun setStepsResolutionMinutes(minutes: Int) {
        setDataTypeResolution(HealthDataType.STEPS, minutes)
    }

    fun getDataTypeResolution(type: HealthDataType): Int {
        val stored = readResolutionMap()[type.name]
        return stored ?: type.defaultResolutionMinutes
    }

    fun setDataTypeResolution(type: HealthDataType, minutes: Int) {
        val map = readResolutionMap().toMutableMap()
        map[type.name] = minutes
        writeResolutionMap(map)
        syncLegacyResolutionKeys(type, minutes)
    }

    fun getDataTypeResolutions(): Map<HealthDataType, Int> =
        HealthDataType.entries
            .filter { it.supportsResolution }
            .associateWith { getDataTypeResolution(it) }

    private fun readResolutionMap(): Map<String, Int> {
        val json = prefs.getString(KEY_DATA_TYPE_RESOLUTIONS, null)
        if (json != null) {
            return try {
                Json.decodeFromString<Map<String, Int>>(json)
            } catch (_: Exception) {
                emptyMap()
            }
        }
        return buildMap {
            if (prefs.contains(KEY_HR_DOWNSAMPLE_MINUTES)) {
                put(HealthDataType.HEART_RATE.name, prefs.getInt(KEY_HR_DOWNSAMPLE_MINUTES, RESOLUTION_FULL))
            }
            if (prefs.contains(KEY_STEPS_RESOLUTION_MINUTES)) {
                put(HealthDataType.STEPS.name, prefs.getInt(KEY_STEPS_RESOLUTION_MINUTES, RESOLUTION_DAILY))
            }
        }
    }

    private fun writeResolutionMap(map: Map<String, Int>) {
        prefs.edit()
            .putString(KEY_DATA_TYPE_RESOLUTIONS, Json.encodeToString(map))
            .apply()
    }

    private fun syncLegacyResolutionKeys(type: HealthDataType, minutes: Int) {
        when (type) {
            HealthDataType.HEART_RATE ->
                prefs.edit().putInt(KEY_HR_DOWNSAMPLE_MINUTES, minutes.coerceAtLeast(0)).apply()
            HealthDataType.STEPS ->
                prefs.edit().putInt(KEY_STEPS_RESOLUTION_MINUTES, minutes).apply()
            else -> Unit
        }
    }

    private fun applyResolutionMap(map: Map<String, Int>) {
        writeResolutionMap(map)
        map[HealthDataType.HEART_RATE.name]?.let { syncLegacyResolutionKeys(HealthDataType.HEART_RATE, it) }
        map[HealthDataType.STEPS.name]?.let { syncLegacyResolutionKeys(HealthDataType.STEPS, it) }
    }

    fun isBatteryBannerDismissed(): Boolean =
        prefs.getBoolean(KEY_BATTERY_BANNER_DISMISSED, false)

    fun setBatteryBannerDismissed(dismissed: Boolean) {
        prefs.edit().putBoolean(KEY_BATTERY_BANNER_DISMISSED, dismissed).apply()
    }

    // -------------------------------------------------------------------------
    // Export / Import
    // -------------------------------------------------------------------------

    /**
     * Builds a [SettingsExport] snapshot of all current user-configurable preferences.
     */
    fun exportSettings(): SettingsExport {
        return SettingsExport(
            exportedAt = System.currentTimeMillis(),
            webhookConfigs = getWebhookConfigs(),
            enabledDataTypes = getEnabledDataTypes().map { it.name },
            syncMode = getSyncMode().name,
            syncIntervalMinutes = getSyncIntervalMinutes(),
            scheduledSyncs = getScheduledSyncs(),
            localTcpEnabled = isLocalTcpEnabled(),
            localTcpPort = getLocalTcpPort(),
            notificationConfigs = getNotificationConfigs(),
            heartRateDownsampleMinutes = getHeartRateDownsampleMinutes(),
            stepsResolutionMinutes = getStepsResolutionMinutes(),
            dataTypeResolutions = getDataTypeResolutions().mapKeys { it.key.name },
            timestampStyle = getTimestampStyle().name,
            bucketDedup = isBucketDedup(),
        )
    }

    /**
     * Restores all user-configurable preferences from a [SettingsExport].
     */
    fun importSettings(export: SettingsExport) {
        setWebhookConfigs(export.webhookConfigs)

        val dataTypes = export.enabledDataTypes.mapNotNull { name ->
            try { HealthDataType.valueOf(name) } catch (e: Exception) { null }
        }.toSet()
        setEnabledDataTypes(dataTypes)

        val mode = try { SyncMode.valueOf(export.syncMode) } catch (e: Exception) { SyncMode.INTERVAL }
        setSyncMode(mode)

        setSyncIntervalMinutes(export.syncIntervalMinutes)
        setScheduledSyncs(export.scheduledSyncs)
        setLocalTcpEnabled(export.localTcpEnabled)
        setLocalTcpPort(export.localTcpPort)
        setNotificationConfigs(export.notificationConfigs)
        if (export.dataTypeResolutions.isNotEmpty()) {
            applyResolutionMap(export.dataTypeResolutions)
        } else {
            setHeartRateDownsampleMinutes(export.heartRateDownsampleMinutes)
            setStepsResolutionMinutes(export.stepsResolutionMinutes)
        }
        TimestampStyle.entries.firstOrNull { it.name == export.timestampStyle }?.let(::setTimestampStyle)
        export.bucketDedup?.let(::setBucketDedup)
    }

    fun getLocalFeedback(): List<LocalFeedbackEntry> {
        val json = prefs.getString(KEY_LOCAL_FEEDBACK, null) ?: return emptyList()
        return try {
            Json.decodeFromString<List<LocalFeedbackEntry>>(json)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addLocalFeedback(entry: LocalFeedbackEntry) {
        val updated = (listOf(entry) + getLocalFeedback()).take(MAX_LOCAL_FEEDBACK)
        prefs.edit().putString(KEY_LOCAL_FEEDBACK, Json.encodeToString(updated)).apply()
    }

    fun ensureFirstOpenTime() {
        if (!prefs.contains(KEY_FIRST_OPEN_TIME)) {
            prefs.edit().putLong(KEY_FIRST_OPEN_TIME, System.currentTimeMillis()).apply()
        }
    }

    fun shouldShowWeeklyFeedbackPrompt(): Boolean {
        ensureFirstOpenTime()
        if (prefs.getBoolean(KEY_WEEKLY_FEEDBACK_PROMPT_DISMISSED, false)) return false
        val firstOpen = prefs.getLong(KEY_FIRST_OPEN_TIME, System.currentTimeMillis())
        return System.currentTimeMillis() - firstOpen >= WEEKLY_FEEDBACK_PROMPT_MS
    }

    fun setWeeklyFeedbackPromptDismissed(dismissed: Boolean) {
        prefs.edit().putBoolean(KEY_WEEKLY_FEEDBACK_PROMPT_DISMISSED, dismissed).apply()
    }

    /** Debug only: backdate first open and clear dismiss so the weekly Home card shows. */
    fun debugForceWeeklyFeedbackPrompt() {
        prefs.edit()
            .putLong(KEY_FIRST_OPEN_TIME, System.currentTimeMillis() - WEEKLY_FEEDBACK_PROMPT_MS - 1_000L)
            .putBoolean(KEY_WEEKLY_FEEDBACK_PROMPT_DISMISSED, false)
            .apply()
    }
}