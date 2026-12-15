package com.hcwebhook.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hcwebhook.app.screens.TypeSelector
import com.hcwebhook.app.ui.AppearanceState
import com.hcwebhook.app.ui.theme.HCWebhookTheme

/**
 * Action plugin for Tasker and MacroDroid, in the Locale plugin format. The automation app shows
 * [TaskerEditActivity] to set up the action, and sends [ACTION_FIRE] to [TaskerFireReceiver] to run it.
 * The saved bundle holds one string: the data types, e.g. "steps,heart_rate". None means all enabled types.
 */
object TaskerPlugin {
    const val ACTION_EDIT = "com.twofortyfouram.locale.intent.action.EDIT_SETTING"
    const val ACTION_FIRE = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    const val EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val EXTRA_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    const val KEY_TYPES = "com.hcwebhook.app.extra.TYPES"

    /** Value must be a primitive: the automation app stores the bundle and reads it back. */
    fun bundleFor(types: Collection<HealthDataType>): Bundle = Bundle().apply {
        SyncTrigger.typesExtra(types)?.let { putString(KEY_TYPES, it) }
    }

    /** The summary line under the action in the automation app. */
    internal fun blurb(typeNames: List<String>, allText: String): String =
        if (typeNames.isEmpty()) allText else typeNames.joinToString(", ")
}

class TaskerFireReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TaskerPlugin.ACTION_FIRE) return
        if (!PreferencesManager(context).isExternalTriggerAllowed()) {
            Log.d("TaskerFireReceiver", "Ignored: other apps may not start syncs")
            return
        }
        val raw = intent.getBundleExtra(TaskerPlugin.EXTRA_BUNDLE)?.getString(TaskerPlugin.KEY_TYPES)
        val types = SyncTrigger.parseTypes(raw)
        if (types != null && types.isEmpty()) {
            Log.w("TaskerFireReceiver", "Ignored: no known data type in \"$raw\"")
            return
        }
        val started = SyncTrigger.request(context, "intent", types = types)
        Log.d("TaskerFireReceiver", if (started) "Sync started" else "Ignored: under a minute since the last trigger")
    }
}

/** Setup screen of the plugin. It shows only type names, no health data, so it needs no app lock. */
class TaskerEditActivity : ComponentActivity() {
    private var selected by mutableStateOf(emptySet<HealthDataType>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val enabled = PreferencesManager(this).getEnabledDataTypes().sortedBy { it.ordinal }
        if (savedInstanceState == null) {
            val saved = intent.getBundleExtra(TaskerPlugin.EXTRA_BUNDLE)?.getString(TaskerPlugin.KEY_TYPES)
            selected = SyncTrigger.parseTypes(saved).orEmpty().filter { it in enabled }.toSet()
        }
        setContent {
            HCWebhookTheme(dynamicColor = AppearanceState.dynamicColor.value) {
                BackHandler { save() }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.plugin_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(if (enabled.isEmpty()) R.string.automation_no_types else R.string.automation_pick_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (enabled.isNotEmpty()) {
                            TypeSelector(enabled, selected, onChange = { selected = it })
                        }
                        Button(onClick = ::save, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.plugin_save))
                        }
                    }
                }
            }
        }
    }

    private fun save() {
        val chosen = selected.sortedBy { it.ordinal }
        val blurb = TaskerPlugin.blurb(chosen.map { getString(it.nameResId) }, getString(R.string.plugin_blurb_all))
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(TaskerPlugin.EXTRA_BUNDLE, TaskerPlugin.bundleFor(chosen))
                .putExtra(TaskerPlugin.EXTRA_BLURB, blurb),
        )
        finish()
    }
}
