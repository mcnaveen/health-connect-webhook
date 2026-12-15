package com.hcwebhook.app.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Webhook
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Bolt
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.hcwebhook.app.Automation
import com.hcwebhook.app.AutomationLog
import com.hcwebhook.app.HealthDataType
import com.hcwebhook.app.PreferencesManager
import com.hcwebhook.app.R
import com.hcwebhook.app.SyncTrigger
import com.hcwebhook.app.SyncWindow
import com.hcwebhook.app.WindowResult
import com.hcwebhook.app.ui.SwitchRow
import com.hcwebhook.app.ui.AppSwitch
import com.hcwebhook.app.ui.IconBadge
import java.time.LocalDate

private enum class Target { ADB, TASKER, MACRODROID }

/**
 * Saved automations: a list, and an editor with the steps pick data, pick webhooks, set range,
 * copy the intent. Other apps start an automation by name, so its picks change here only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    var allowed by remember { mutableStateOf(prefs.isExternalTriggerAllowed()) }
    var automations by remember { mutableStateOf(prefs.getAutomations()) }
    // Editor state: closed, a new automation, or an existing one.
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Automation?>(null) }
    val closeEditor = { editorOpen = false; editing = null }

    androidx.activity.compose.BackHandler(enabled = editorOpen) { closeEditor() }
    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.automation_title)) },
                windowInsets = WindowInsets(0.dp),
                navigationIcon = {
                    IconButton(onClick = { if (editorOpen) closeEditor() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (editorOpen) {
            AutomationEditor(
                initial = editing,
                others = automations.filter { it != editing },
                modifier = Modifier.padding(padding),
                onSave = { saved ->
                    automations = (automations.filter { it != editing } + saved).sortedBy { it.name.lowercase() }
                    prefs.setAutomations(automations)
                    editing = saved
                },
                onDelete = {
                    automations = automations.filter { it != editing }
                    prefs.setAutomations(automations)
                    closeEditor()
                },
            )
        } else {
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
            var announce by remember { mutableStateOf(prefs.isAnnounceResultsEnabled()) }
            val typeTotal = remember { prefs.getEnabledDataTypes().size }
            val hookTotal = remember { prefs.getWebhookConfigs().count { it.isEnabled } }
            var runTarget by remember { mutableStateOf<Automation?>(null) }
            pending?.let { turnOn ->
                ConsentSheet(
                    turnOn = turnOn,
                    onConfirm = {
                        allowed = turnOn
                        prefs.setExternalTriggerAllowed(turnOn)
                        pending = null
                    },
                    onDismiss = { pending = null },
                )
            }
            // Running sends real data, so it asks first.
            runTarget?.let { item ->
                RunSheet(
                    name = item.name,
                    summary = summaryOf(item),
                    onConfirm = {
                        val started = SyncTrigger.requestAutomation(context, item.name, "app")
                        Toast.makeText(
                            context,
                            context.getString(if (started) R.string.automation_test_started else R.string.automation_test_limit),
                            Toast.LENGTH_SHORT,
                        ).show()
                        runTarget = null
                    },
                    onDismiss = { runTarget = null },
                )
            }
            // The automations come first: they are what people open this screen for.
            if (allowed && automations.isEmpty()) {
                EmptyState(onCreate = { editing = null; editorOpen = true })
            } else if (allowed) {
                Step(stringResource(R.string.automation_list_title))
                OutlinedCard(Modifier.fillMaxWidth()) {
                    automations.forEachIndexed { index, item ->
                        ListItem(
                            leadingContent = { IconBadge(Icons.Filled.Bolt) },
                            headlineContent = { Text(item.name, maxLines = 1, style = MaterialTheme.typography.titleMedium) },
                            supportingContent = { AutomationMeta(item, typeTotal, hookTotal) },
                            trailingContent = {
                                IconButton(onClick = { runTarget = item }) { Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.automation_run)) }
                            },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            modifier = Modifier.clickable { editing = item; editorOpen = true },
                        )
                        if (index < automations.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.automation_new), color = MaterialTheme.colorScheme.primary) },
                        leadingContent = { Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickable { editing = null; editorOpen = true },
                    )
                }
            }

            // Access: who may start a sync, and who hears how it ended.
            Spacer(Modifier.height(4.dp))
            Step(stringResource(R.string.automation_access_title))
            OutlinedCard(Modifier.fillMaxWidth()) {
                AccessRow(
                    icon = Icons.Filled.Input,
                    title = stringResource(R.string.external_trigger_title),
                    summary = stringResource(R.string.external_trigger_desc),
                    checked = allowed,
                    onChange = { pending = it },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                AccessRow(
                    icon = Icons.Filled.Campaign,
                    title = stringResource(R.string.announce_title),
                    summary = stringResource(R.string.announce_desc),
                    checked = announce,
                    onChange = { announce = it; prefs.setAnnounceResultsEnabled(it) },
                )
            }
        }
        }
    }
}

/**
 * Nothing saved yet. One title, one line that says what an automation is for, one action.
 * It is seen rarely, so it may ease in: fade and a short rise, ease-out, under 250 ms.
 */
@Composable
private fun EmptyState(onCreate: () -> Unit) {
    val visible = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
    val easeOut = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    androidx.compose.animation.AnimatedVisibility(
        visibleState = visible,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, easing = easeOut)) +
            androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(220, easing = easeOut)) { it / 10 },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.automation_empty), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.automation_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onCreate) { Text(stringResource(R.string.automation_new)) }
        }
    }
}

/** "Sends heart rate to localhost, the last 7 days." Picks are tinted so they stand out. */
@Composable
private fun SummaryCard(types: List<HealthDataType>, hooks: Set<String>, range: RangeChoice) {
    val data = types.map { stringResource(it.nameResId) }.joinToString(", ").ifEmpty { stringResource(R.string.automation_phrase_all_data) }
    val where = hooks.sorted().joinToString(", ").ifEmpty { stringResource(R.string.automation_phrase_all_hooks) }
    val whenText = when (range.mode) {
        RangeMode.SINCE_LAST -> stringResource(R.string.automation_phrase_since)
        RangeMode.TODAY -> stringResource(R.string.automation_phrase_today)
        RangeMode.YESTERDAY -> stringResource(R.string.automation_phrase_yesterday)
        RangeMode.DAYS -> stringResource(R.string.automation_phrase_days, range.days)
        RangeMode.CUSTOM -> stringResource(
            R.string.automation_phrase_dates,
            range.start?.toString() ?: "…",
            range.end?.toString() ?: stringResource(R.string.automation_range_now),
        )
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.automation_sentence_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            SummaryLine(Icons.Filled.MonitorHeart, data)
            SummaryLine(Icons.Filled.Webhook, where)
            SummaryLine(Icons.Filled.Schedule, whenText)
        }
    }
}

@Composable
private fun SummaryLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
    }
}

/** One switch per enabled webhook. All off means all enabled webhooks. */
@Composable
internal fun WebhookSwitches(selected: Set<String>, onChange: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val configs = remember { PreferencesManager(context).getWebhookConfigs().filter { it.isEnabled } }
    if (configs.isEmpty()) {
        Hint(stringResource(R.string.automation_webhooks_none))
    } else {
        OutlinedCard(Modifier.fillMaxWidth()) {
            configs.forEach { config ->
                val key = SyncTrigger.webhookKey(config)
                SwitchRow(
                    title = key,
                    summary = config.url.takeIf { it != key },
                    checked = key in selected,
                    onChange = { on -> onChange(if (on) selected + key else selected - key) },
                )
            }
        }
        Hint(stringResource(R.string.automation_webhooks_hint))
    }
}

/** The name for an automation with no name: types, webhooks, range. A same name gets a number. */
@Composable
private fun autoName(types: List<HealthDataType>, hooks: Set<String>, range: RangeChoice, taken: List<String>): String {
    val names = types.map { stringResource(it.nameResId) }
    val typePart = when {
        names.isEmpty() -> stringResource(R.string.automation_auto_all)
        names.size <= 2 -> names.joinToString(" + ")
        else -> stringResource(R.string.automation_auto_types, names.size)
    }
    val hookPart = when (hooks.size) {
        0 -> null
        1 -> hooks.first()
        else -> stringResource(R.string.automation_auto_webhooks, hooks.size)
    }
    val rangePart = when (range.mode) {
        RangeMode.DAYS -> stringResource(R.string.plugin_blurb_days, range.days)
        RangeMode.CUSTOM -> range.start?.let { stringResource(R.string.plugin_blurb_dates, it.toString(), range.end?.toString() ?: stringResource(R.string.automation_range_now)) }
        RangeMode.SINCE_LAST -> null
        RangeMode.TODAY -> stringResource(R.string.automation_range_today)
        RangeMode.YESTERDAY -> stringResource(R.string.automation_range_yesterday)
    }
    val base = listOfNotNull(typePart, hookPart, rangePart).joinToString(" · ").take(40)
    var candidate = base
    var n = 2
    while (taken.any { it.trim().equals(candidate, ignoreCase = true) }) candidate = "$base ${n++}"
    return candidate
}

/** A switch row with the same round icon as the automation rows. */
@Composable
private fun AccessRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        leadingContent = { IconBadge(icon) },
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { AppSwitch(checked, null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
    )
}

/** Three small lines, each with an icon and a number where one fits: data, webhooks, range. */
@Composable
private fun AutomationMeta(item: Automation, typeTotal: Int, hookTotal: Int) {
    val names = item.typeList().map { stringResource(it.nameResId) }
    val data = when {
        names.isEmpty() -> stringResource(R.string.automation_meta_all_types, typeTotal)
        names.size <= 2 -> names.joinToString(" + ")
        else -> stringResource(R.string.automation_auto_types, names.size)
    }
    val hooks = when (item.webhooks.size) {
        0 -> stringResource(R.string.automation_meta_all_hooks, hookTotal)
        1 -> item.webhooks.first()
        else -> stringResource(R.string.automation_auto_webhooks, item.webhooks.size)
    }
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MetaLine(Icons.Filled.MonitorHeart, data)
        MetaLine(Icons.Filled.Webhook, hooks)
        MetaLine(Icons.Filled.Schedule, rangeLabel(item))
    }
}

@Composable
private fun MetaLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun rangeLabel(item: Automation): String = when (item.mode) {
    "TODAY" -> stringResource(R.string.automation_range_today)
    "YESTERDAY" -> stringResource(R.string.automation_range_yesterday)
    "DAYS" -> stringResource(R.string.plugin_blurb_days, item.days)
    "CUSTOM" -> stringResource(R.string.plugin_blurb_dates, item.start.orEmpty(), item.end ?: stringResource(R.string.automation_range_now))
    else -> stringResource(R.string.automation_range_since_last)
}

/** One line: types, webhooks, range. */
@Composable
private fun summaryOf(item: Automation): String {
    val names = item.typeList().map { stringResource(it.nameResId) }
    val types = if (names.isEmpty()) stringResource(R.string.plugin_blurb_all) else names.joinToString(", ")
    val hooks = item.webhooks.sorted().joinToString(", ").ifEmpty { stringResource(R.string.automation_phrase_all_hooks) }
    val range = when (item.mode) {
        "TODAY" -> stringResource(R.string.automation_range_today)
        "YESTERDAY" -> stringResource(R.string.automation_range_yesterday)
        "DAYS" -> stringResource(R.string.plugin_blurb_days, item.days)
        "CUSTOM" -> stringResource(R.string.plugin_blurb_dates, item.start.orEmpty(), item.end ?: stringResource(R.string.automation_range_now))
        else -> stringResource(R.string.automation_range_since_last)
    }
    return listOf(types, hooks, range).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutomationEditor(
    initial: Automation?,
    others: List<Automation>,
    modifier: Modifier,
    onSave: (Automation) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val enabled = remember { PreferencesManager(context).getEnabledDataTypes().sortedBy { it.ordinal } }
    val liveKeys = remember { PreferencesManager(context).getWebhookConfigs().filter { it.isEnabled }.map(SyncTrigger::webhookKey) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var selected by remember { mutableStateOf(initial?.typeList().orEmpty().filter { it in enabled }.toSet()) }
    // A webhook that was deleted or renamed since the save must not stay selected.
    var hooks by remember { mutableStateOf(initial?.webhooks.orEmpty().filter { it in liveKeys }.toSet()) }
    var range by remember {
        mutableStateOf(
            RangeChoice(
                mode = RangeMode.entries.firstOrNull { it.name == initial?.mode } ?: RangeMode.SINCE_LAST,
                days = initial?.days ?: 7,
                start = initial?.start?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                end = initial?.end?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            )
        )
    }
    var target by remember { mutableStateOf(Target.ADB) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmTest by remember { mutableStateOf(false) }

    val chosen = selected.sortedBy { it.ordinal }
    val autoName = autoName(chosen, hooks, range, others.map { it.name })
    val current = Automation(
        // Blank name: the app builds one from the picks, and keeps it after the save.
        name = name.trim().ifEmpty { autoName },
        types = chosen.map { it.name }.toSet(),
        webhooks = hooks,
        mode = range.mode.name,
        days = range.days,
        start = range.start?.toString(),
        end = range.end?.toString(),
    )
    val nameTaken = others.any { it.name.trim().equals(name.trim(), ignoreCase = true) }
    val valid = !nameTaken && range.isComplete
    val dirty = current != initial
    val packageName = context.packageName
    val copyText = when (target) {
        Target.ADB -> SyncTrigger.adbCommand(packageName, emptyList(), automation = current.name)
        else -> listOf(SyncTrigger.ACTION_SYNC, packageName, "${SyncTrigger.EXTRA_AUTOMATION}:${current.name}").joinToString("\n")
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // The result in one sentence. It changes as the picks change.
            SummaryCard(chosen, hooks, range)

            // Name comes first. Blank is fine: the app builds one from the picks.
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text(stringResource(R.string.automation_name_label)) },
                singleLine = true,
                isError = nameTaken,
                supportingText = {
                    Text(if (nameTaken) stringResource(R.string.automation_name_taken) else stringResource(R.string.automation_name_blank, autoName))
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // What to send: data and time range.
            Step(stringResource(R.string.automation_group_what))
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (enabled.isEmpty()) {
                        Hint(stringResource(R.string.automation_no_types))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Hint(stringResource(R.string.automation_pick_hint))
                            TypeSelector(enabled, selected, onChange = { selected = it })
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Hint(stringResource(R.string.automation_range_label))
                        RangeSelector(range, onChange = { range = it })
                    }
                }
            }

            // Where to send: one switch per enabled webhook.
            Step(stringResource(R.string.automation_group_where))
            WebhookSwitches(hooks, onChange = { hooks = it })

            // Use it: the intent, a test, delete.
            Step(stringResource(R.string.automation_group_use))
            val saved = initial != null && !dirty
            if (!saved) Hint(stringResource(R.string.automation_save_first))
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
                        Field(stringResource(R.string.automation_field_extra), "${SyncTrigger.EXTRA_AUTOMATION} = ${current.name}")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = saved,
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(SyncTrigger.ACTION_SYNC, copyText))
                        Toast.makeText(context, context.getString(R.string.automation_copied), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.automation_copy)) }
                OutlinedButton(
                    enabled = range.isComplete,
                    onClick = { confirmTest = true },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.automation_test)) }
            }
            if (initial != null) {
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.automation_delete)) }
            }
        }
        // Name is optional and Save stays in reach.
        Surface(tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(enabled = valid && dirty, onClick = { onSave(current) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.automation_save))
                }
            }
        }
    }
    if (confirmTest) {
        RunSheet(
            name = current.name,
            summary = summaryOf(current),
            onConfirm = {
                val started = SyncTrigger.request(
                    context, "app",
                    types = chosen.ifEmpty { null },
                    window = testWindow(range),
                    webhooks = hooks.toList().ifEmpty { null },
                )
                Toast.makeText(
                    context,
                    context.getString(if (started) R.string.automation_test_started else R.string.automation_test_limit),
                    Toast.LENGTH_SHORT,
                ).show()
                confirmTest = false
            },
            onDismiss = { confirmTest = false },
        )
    }
    if (confirmDelete) {
        ConfirmSheet(
            title = stringResource(R.string.automation_delete_title),
            detail = initial?.name.orEmpty(),
            confirm = stringResource(R.string.automation_delete),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** A bottom sheet that asks before a change that cannot be undone. The red button does it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmSheet(title: String, detail: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(confirm) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

/** Asks before a sync runs. A run sends real data to the webhooks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RunSheet(name: String, summary: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.run_title), style = MaterialTheme.typography.titleLarge)
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.run_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.run_confirm)) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_cancel)) }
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
        OptionPicker(
            title = stringResource(R.string.automation_step_pick),
            options = enabled,
            selected = selected,
            label = { stringResource(it.nameResId) },
            onChange = onChange,
            onDismiss = { showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OptionPicker(
    title: String,
    options: List<T>,
    selected: Set<T>,
    label: @Composable (T) -> String,
    onChange: (Set<T>) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium)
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
                        Text(label(type), style = MaterialTheme.typography.bodyLarge)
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
    when (val result = SyncTrigger.parseWindow(range.extras())) {
        is WindowResult.Valid -> result.window
        else -> null
    }

/** One row with the current choice. It opens a checkbox sheet. Empty selection means all enabled webhooks. */
@Composable
internal fun WebhookSelector(selected: Set<String>, onChange: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val configs = remember { PreferencesManager(context).getWebhookConfigs().filter { it.isEnabled } }
    val keys = configs.map(SyncTrigger::webhookKey)
    var showPicker by remember { mutableStateOf(false) }
    if (configs.isEmpty()) {
        Hint(stringResource(R.string.automation_webhooks_none))
        return
    }
    val shown = selected.sorted()
    OutlinedCard(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (shown.isEmpty()) stringResource(R.string.automation_webhooks_all, configs.size)
                else stringResource(R.string.automation_webhooks_some, shown.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
    }
    if (showPicker) {
        OptionPicker(
            title = stringResource(R.string.automation_step_webhooks),
            options = keys,
            selected = selected,
            label = { it },
            onChange = onChange,
            onDismiss = { showPicker = false },
        )
    }
}

/** The last runs, newest first. Tap a run for its reason and the raw extras that started it. */
@Composable
internal fun AutomationLogView(modifier: Modifier, inSheet: Boolean = false) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(AutomationLog.all(context)) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val format = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT) }
    Column(
        modifier = (if (inSheet) modifier.fillMaxWidth().heightIn(max = 560.dp) else modifier).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (inSheet) Text(stringResource(R.string.log_title), style = MaterialTheme.typography.titleLarge)
        if (entries.isEmpty()) {
            Hint(stringResource(R.string.log_empty))
        } else {
            entries.forEach { entry ->
                val open = expanded == entry.id
                val status = entry.result ?: if (entry.outcome == "started") "running" else "ignored"
                val bad = status == "failed" || status == "ignored"
                OutlinedCard(onClick = { expanded = if (open) null else entry.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconBadge(viaIcon(entry.via), size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(entry.caller ?: entry.automation ?: stringResource(viaLabel(entry.via)), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                val time = format.format(java.util.Date(entry.timeMs))
                                Hint(listOfNotNull(entry.automation, time).joinToString(" · "))
                            }
                            Text(
                                stringResource(statusLabel(status)),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (open) {
                            entry.reason?.let { Hint(it) }
                            entry.error?.let { Hint(it) }
                            if (entry.items > 0) Hint(stringResource(R.string.log_items, entry.items))
                            Hint(stringResource(R.string.log_raw))
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                                Box(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Mono(entry.raw.ifEmpty { stringResource(R.string.log_raw_none) })
                                }
                            }
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("automation", entry.raw))
                                Toast.makeText(context, context.getString(R.string.automation_copied), Toast.LENGTH_SHORT).show()
                            }) { Text(stringResource(R.string.automation_copy)) }
                        }
                    }
                }
            }
            TextButton(
                onClick = { confirmClear = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.log_clear)) }
        }
    }
    if (confirmClear) {
        ConfirmSheet(
            title = stringResource(R.string.log_clear),
            detail = null,
            confirm = stringResource(R.string.log_clear),
            onConfirm = { AutomationLog.clear(context); entries = emptyList(); confirmClear = false },
            onDismiss = { confirmClear = false },
        )
    }
}

private fun viaIcon(via: String) = when (via) {
    "tasker" -> Icons.Filled.Bolt
    "tile" -> Icons.Filled.GridView
    "widget" -> Icons.Filled.Widgets
    "app" -> Icons.Filled.PhoneAndroid
    else -> Icons.Filled.Input
}

private fun viaLabel(via: String) = when (via) {
    "tasker" -> R.string.log_via_tasker
    "tile" -> R.string.log_via_tile
    "widget" -> R.string.log_via_widget
    "app" -> R.string.log_via_app
    else -> R.string.log_via_intent
}

private fun statusLabel(status: String) = when (status) {
    "success" -> R.string.log_status_success
    "failed" -> R.string.log_status_failed
    "no_data" -> R.string.log_status_no_data
    "running" -> R.string.log_status_running
    else -> R.string.log_status_ignored
}
