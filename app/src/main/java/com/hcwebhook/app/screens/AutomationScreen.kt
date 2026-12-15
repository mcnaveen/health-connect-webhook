package com.hcwebhook.app.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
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

/** Shows the intent for the chosen data types, so nobody has to guess the type names. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val enabled = remember { PreferencesManager(context).getEnabledDataTypes().sortedBy { it.ordinal } }
    var selected by remember { mutableStateOf(emptySet<HealthDataType>()) }

    val extra = SyncTrigger.typesExtra(selected)
    val adb = SyncTrigger.adbCommand(context.packageName, selected)
    val fields = stringResource(
        R.string.automation_tasker_fields,
        SyncTrigger.ACTION_SYNC,
        context.packageName,
        extra?.let { "${SyncTrigger.EXTRA_TYPES} = $it (String)" } ?: stringResource(R.string.automation_no_extra),
    )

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
            Text(
                text = stringResource(
                    if (enabled.isEmpty()) R.string.automation_no_types else R.string.automation_intro
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                enabled.forEach { type ->
                    FilterChip(
                        selected = type in selected,
                        onClick = { selected = if (type in selected) selected - type else selected + type },
                        label = { Text(stringResource(type.nameResId)) },
                    )
                }
            }
            CopyBlock(stringResource(R.string.automation_adb), adb)
            CopyBlock(stringResource(R.string.automation_tasker), fields)
            OutlinedButton(
                onClick = {
                    val started = SyncTrigger.request(context, "intent", types = selected.toList().ifEmpty { null })
                    Toast.makeText(
                        context,
                        context.getString(if (started) R.string.automation_test_started else R.string.automation_test_limit),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                enabled = enabled.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.automation_test)) }
        }
    }
}

@Composable
private fun CopyBlock(title: String, text: String) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(title, text))
                Toast.makeText(context, context.getString(R.string.automation_copied), Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.automation_copy)) }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
        }
    }
}
