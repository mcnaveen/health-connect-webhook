package com.hcwebhook.app.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hcwebhook.app.R
import com.hcwebhook.app.SyncTrigger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

enum class RangeMode { SINCE_LAST, DAYS, CUSTOM }

/** What the user picked for the time range. Same choice in the Automation screen and the Tasker plugin. */
data class RangeChoice(
    val mode: RangeMode = RangeMode.SINCE_LAST,
    val days: Int = 7,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
) {
    /** A custom range needs a start. Days must be in the limit. */
    val isComplete: Boolean
        get() = when (mode) {
            RangeMode.SINCE_LAST -> true
            RangeMode.DAYS -> days in 1..SyncTrigger.MAX_DAYS
            RangeMode.CUSTOM -> start != null
        }

    /** Extras for the intent. None for "since last sync" and for a range that is not complete. */
    fun extras(): Map<String, String> = when {
        !isComplete -> emptyMap()
        mode == RangeMode.DAYS -> SyncTrigger.windowExtras(days, null, null)
        mode == RangeMode.CUSTOM -> SyncTrigger.windowExtras(null, start, end)
        else -> emptyMap()
    }

    companion object {
        /** Reads saved extras back, e.g. from a Tasker bundle. */
        fun from(days: String?, start: String?, end: String?): RangeChoice {
            val startDate = start?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (startDate != null) {
                return RangeChoice(RangeMode.CUSTOM, start = startDate, end = end?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
            }
            val count = days?.toIntOrNull()
            return if (count != null) RangeChoice(RangeMode.DAYS, days = count) else RangeChoice()
        }
    }
}

/** Three choices: since last sync, last N days, custom dates. Easy default: since last sync. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangeSelector(choice: RangeChoice, onChange: (RangeChoice) -> Unit) {
    var showDates by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options = listOf(
                RangeMode.SINCE_LAST to R.string.automation_range_since_last,
                RangeMode.DAYS to R.string.automation_range_days,
                RangeMode.CUSTOM to R.string.automation_range_custom,
            )
            options.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = choice.mode == mode,
                    onClick = { onChange(choice.copy(mode = mode)) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(stringResource(label), maxLines = 1) }
            }
        }
        when (choice.mode) {
            RangeMode.SINCE_LAST -> Unit
            RangeMode.DAYS -> OutlinedTextField(
                value = choice.days.takeIf { it > 0 }?.toString().orEmpty(),
                onValueChange = { text ->
                    val digits = text.filter(Char::isDigit).take(3)
                    onChange(choice.copy(days = digits.toIntOrNull() ?: 0))
                },
                label = { Text(stringResource(R.string.automation_range_days_label, SyncTrigger.MAX_DAYS)) },
                singleLine = true,
                isError = !choice.isComplete,
                modifier = Modifier.fillMaxWidth(),
            )
            RangeMode.CUSTOM -> OutlinedCard(onClick = { showDates = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = choice.start?.let { start ->
                        stringResource(R.string.automation_range_dates, start.toString(), choice.end?.toString() ?: stringResource(R.string.automation_range_now))
                    } ?: stringResource(R.string.automation_range_pick_dates),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
        Text(
            stringResource(
                when (choice.mode) {
                    RangeMode.SINCE_LAST -> R.string.automation_range_hint_since_last
                    else -> R.string.automation_range_hint_window
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (showDates) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = choice.start?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            initialSelectedEndDateMillis = choice.end?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDates = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        // The picker gives UTC midnight, so read the date in UTC.
                        fun toDate(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        onChange(choice.copy(start = toDate(state.selectedStartDateMillis), end = toDate(state.selectedEndDateMillis)))
                        showDates = false
                    },
                ) { Text(stringResource(R.string.automation_done)) }
            },
            dismissButton = { TextButton(onClick = { showDates = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DateRangePicker(state = state, modifier = Modifier.weight(1f, fill = false))
        }
    }
}
