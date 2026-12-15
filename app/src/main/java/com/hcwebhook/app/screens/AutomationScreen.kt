package com.hcwebhook.app.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.hcwebhook.app.HealthDataType
import com.hcwebhook.app.PreferencesManager
import com.hcwebhook.app.R
import com.hcwebhook.app.SyncTrigger
import com.hcwebhook.app.SyncWindow
import com.hcwebhook.app.WindowResult
import com.hcwebhook.app.ui.SwitchRow

private enum class Target { ADB, TASKER, MACRODROID }

/**
 * Three steps: pick data, copy the intent, test it. One format shows at a time, so the
 * screen stays short and nobody has to guess the type names.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val enabled = remember { PreferencesManager(context).getEnabledDataTypes().sortedBy { it.ordinal } }
    var selected by remember { mutableStateOf(emptySet<HealthDataType>()) }
    var range by remember { mutableStateOf(RangeChoice()) }
    var target by remember { mutableStateOf(Target.ADB) }
    var allowed by remember { mutableStateOf(PreferencesManager(context).isExternalTriggerAllowed()) }

    val chosen = selected.sortedBy { it.ordinal }
    val extra = SyncTrigger.typesExtra(chosen)
    val window = range.extras()
    val packageName = context.packageName

    // What the user copies, and what they see. Fields for Tasker and MacroDroid copy one per line.
    val copyText = when (target) {
        Target.ADB -> SyncTrigger.adbCommand(packageName, chosen, window)
        else -> listOfNotNull(
            SyncTrigger.ACTION_SYNC,
            packageName,
            extra?.let { "${SyncTrigger.EXTRA_TYPES}:$it" },
        ).plus(window.map { (key, value) -> "$key:$value" }).joinToString("\n")
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.automation_title)) },
                windowInsets = WindowInsets(0.dp),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The switch only asks. The change happens after the user confirms.
            var pending by remember { mutableStateOf<Boolean?>(null) }
            AccessCard(allowed) { pending = it }
            pending?.let { turnOn ->
                ConsentSheet(
                    turnOn = turnOn,
                    onConfirm = {
                        allowed = turnOn
                        PreferencesManager(context).setExternalTriggerAllowed(turnOn)
                        pending = null
                    },
                    onDismiss = { pending = null },
                )
            }
            // Everything below is for other apps, so it shows only when they are allowed.
            if (!allowed) return@Column

            if (enabled.isEmpty()) {
                Text(
                    stringResource(R.string.automation_no_types),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            // 1. Pick data
            Step(stringResource(R.string.automation_step_pick))
            Hint(stringResource(R.string.automation_pick_hint))
            TypeSelector(enabled, selected, onChange = { selected = it })

            // 2. Time range
            Spacer(Modifier.height(8.dp))
            Step(stringResource(R.string.automation_step_range))
            RangeSelector(range, onChange = { range = it })

            // 3. Copy the intent
            Spacer(Modifier.height(8.dp))
            Step(stringResource(R.string.automation_step_copy))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    Target.ADB to R.string.automation_tab_adb,
                    Target.TASKER to R.string.automation_tab_tasker,
                    Target.MACRODROID to R.string.automation_tab_macrodroid,
                )
                tabs.forEachIndexed { index, (tab, label) ->
                    SegmentedButton(
                        selected = target == tab,
                        onClick = { target = tab },
                        shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                    ) { Text(stringResource(label)) }
                }
            }
            Hint(
                stringResource(
                    when (target) {
                        Target.ADB -> R.string.automation_how_adb
                        Target.TASKER -> R.string.automation_how_tasker
                        Target.MACRODROID -> R.string.automation_how_macrodroid
                    }
                )
            )
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (target == Target.ADB) {
                        Mono(copyText)
                    } else {
                        Field(stringResource(R.string.automation_field_action), SyncTrigger.ACTION_SYNC)
                        Field(stringResource(R.string.automation_field_package), packageName)
                        Field(stringResource(R.string.automation_field_target), stringResource(R.string.automation_target_value))
                        val extras = listOfNotNull(extra?.let { SyncTrigger.EXTRA_TYPES to it }) + window.toList()
                        if (extras.isEmpty()) {
                            Field(stringResource(R.string.automation_field_extra), stringResource(R.string.automation_extra_none))
                        } else {
                            extras.forEach { (key, value) -> Field(stringResource(R.string.automation_field_extra), "$key = $value") }
                        }
                    }
                }
            }
            Button(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(SyncTrigger.ACTION_SYNC, copyText))
                    Toast.makeText(context, context.getString(R.string.automation_copied), Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.automation_copy)) }

            // 4. Test it
            Spacer(Modifier.height(8.dp))
            Step(stringResource(R.string.automation_step_test))
            Hint(stringResource(R.string.automation_test_hint))
            OutlinedButton(
                enabled = range.isComplete,
                onClick = {
                    val started = SyncTrigger.request(context, "intent", types = chosen.ifEmpty { null }, window = testWindow(range))
                    Toast.makeText(
                        context,
                        context.getString(if (started) R.string.automation_test_started else R.string.automation_test_limit),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.automation_test)) }
        }
    }
}

/** Asks before the switch changes, in both directions. Same sheet style as the schedule sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsentSheet(turnOn: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (turnOn) R.string.consent_on_title else R.string.consent_off_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(if (turnOn) R.string.consent_on_text else R.string.consent_off_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (turnOn) R.string.consent_on_confirm else R.string.consent_off_confirm))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

/** The switch that lets other apps start a sync. Same card shape as the type picker row. */
@Composable
private fun AccessCard(allowed: Boolean, onChange: (Boolean) -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        SwitchRow(
            title = stringResource(R.string.external_trigger_title),
            summary = stringResource(R.string.external_trigger_desc),
            checked = allowed,
            onChange = onChange,
        )
    }
}

/** One row with the current choice. It opens a checkbox sheet. Empty selection means all types. */
@Composable
internal fun TypeSelector(
    enabled: List<HealthDataType>,
    selected: Set<HealthDataType>,
    onChange: (Set<HealthDataType>) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val chosen = selected.sortedBy { it.ordinal }
    val names = chosen.map { stringResource(it.nameResId) }
    OutlinedCard(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (chosen.isEmpty()) stringResource(R.string.automation_summary_all, enabled.size)
                else stringResource(R.string.automation_summary_some, names.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
    }
    if (showPicker) {
        TypePicker(enabled, selected, onChange, onDismiss = { showPicker = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypePicker(
    options: List<HealthDataType>,
    selected: Set<HealthDataType>,
    onChange: (Set<HealthDataType>) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.automation_step_pick), style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = { onChange(options.toSet()) }) { Text(stringResource(R.string.automation_select_all)) }
                    TextButton(onClick = { onChange(emptySet()) }) { Text(stringResource(R.string.automation_clear)) }
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                options.forEach { type ->
                    val on = type in selected
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = on, role = Role.Checkbox) { onChange(if (on) selected - type else selected + type) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(type.nameResId), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(stringResource(R.string.automation_done))
            }
        }
    }
}

@Composable
private fun Step(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Mono(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)

@Composable
private fun Field(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Mono(value)
    }
}

/** The window the test button sends: the same as the copied intent. */
private fun testWindow(range: RangeChoice): SyncWindow? =
    when (val result = SyncTrigger.parseWindow(range.extras()[SyncTrigger.EXTRA_DAYS], range.extras()[SyncTrigger.EXTRA_START], range.extras()[SyncTrigger.EXTRA_END])) {
        is WindowResult.Valid -> result.window
        else -> null
    }
