package com.hcwebhook.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receives [SyncTrigger.ACTION_SYNC] from Tasker, MacroDroid, adb or any other app. The user can turn this off.
 * Extras: an optional list of data types and an optional range (days, or start and end). It starts a normal sync,
 * limited to those types when given. A type the user did not enable is never synced.
 */
class SyncTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SyncTrigger.ACTION_SYNC) return
        if (!PreferencesManager(context).isExternalTriggerAllowed()) {
            Log.d("SyncTriggerReceiver", "Ignored: other apps may not start syncs")
            return
        }
        val source = "intent"
        val rawTypes = intent.getStringExtra(SyncTrigger.EXTRA_TYPES)
        val types = SyncTrigger.parseTypes(rawTypes)
        if (types != null && types.isEmpty()) {
            Log.w("SyncTriggerReceiver", "Ignored: no known data type in \"$rawTypes\"")
            return
        }
        // Tasker sends numbers as int or string, so read every value as text.
        val window = when (val result = SyncTrigger.parseWindow(
            days = intent.extras?.get(SyncTrigger.EXTRA_DAYS)?.toString(),
            start = intent.extras?.get(SyncTrigger.EXTRA_START)?.toString(),
            end = intent.extras?.get(SyncTrigger.EXTRA_END)?.toString(),
        )) {
            is WindowResult.Invalid -> {
                Log.w("SyncTriggerReceiver", "Ignored: ${result.message}")
                return
            }
            is WindowResult.Valid -> result.window
            WindowResult.None -> null
        }
        val started = SyncTrigger.request(context, source, types = types, window = window)
        Log.d("SyncTriggerReceiver", if (started) "Sync started ($source)" else "Ignored: under a minute since the last trigger")
    }

}

/** The widget buttons use this receiver. It is not exported, so only this app can reach it, and it ignores the "other apps" setting. */
class WidgetSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SyncTrigger.ACTION_SYNC) return
        val started = SyncTrigger.request(context, "widget")
        Log.d("WidgetSyncReceiver", if (started) "Sync started" else "Ignored: under a minute since the last trigger")
    }
}
