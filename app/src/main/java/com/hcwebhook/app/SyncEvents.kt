package com.hcwebhook.app

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Tells other apps how a sync ended, so anyone can build on it: Tasker, MacroDroid, a home-screen tool, your own app.
 * It is off until the user turns it on. The broadcast holds no health data: only the result, the source and a count.
 *
 * Any app that registers a receiver for [ACTION_RESULT] while it runs hears it. Android 8 and newer do not
 * deliver a general broadcast to a receiver that is only in the manifest.
 */
object SyncEvents {
    const val ACTION_RESULT = "com.hcwebhook.app.ACTION_SYNC_RESULT"
    const val EXTRA_STATUS = "status"
    const val EXTRA_SOURCE = "source"
    const val EXTRA_ITEMS = "items"
    const val EXTRA_REASON = "reason"

    /** "success", "no_data" or "failed". */
    internal fun statusOf(result: Result<SyncResult>): String = when {
        result.isFailure -> "failed"
        result.getOrNull() is SyncResult.Success -> "success"
        else -> "no_data"
    }

    internal fun itemsOf(result: Result<SyncResult>): Int =
        (result.getOrNull() as? SyncResult.Success)?.syncCounts?.values?.sum() ?: 0

    fun announce(context: Context, result: Result<SyncResult>, source: String) {
        val prefs = PreferencesManager(context)
        if (!prefs.isAnnounceResultsEnabled()) return
        val intent = Intent(ACTION_RESULT)
            .putExtra(EXTRA_STATUS, statusOf(result))
            .putExtra(EXTRA_SOURCE, source)
            .putExtra(EXTRA_ITEMS, itemsOf(result))
        // The error class only. A message can hold a URL with a token.
        result.exceptionOrNull()?.let { intent.putExtra(EXTRA_REASON, it::class.java.simpleName) }
        runCatching { context.sendBroadcast(intent) }
        Log.d("SyncEvents", "Announced ${statusOf(result)} (source $source)")
    }
}
