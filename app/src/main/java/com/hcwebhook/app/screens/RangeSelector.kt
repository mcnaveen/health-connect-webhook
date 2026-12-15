package com.hcwebhook.app.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

enum class RangeMode { SINCE_LAST, TODAY, YESTERDAY, DAYS, CUSTOM }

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
            RangeMode.SINCE_LAST, RangeMode.TODAY, RangeMode.YESTERDAY -> true
            RangeMode.DAYS -> days in 1..SyncTrigger.MAX_DAYS
            RangeMode.CUSTOM -> start != null
        }

    /** Extras for the intent. None for "since last sync" and for a range that is not complete. */
    fun extras(): Map<String, String> = when {
        !isComplete -> emptyMap()
        mode == RangeMode.TODAY -> mapOf(SyncTrigger.EXTRA_RANGE to "today")
        mode == RangeMode.YESTERDAY -> mapOf(SyncTrigger.EXTRA_RANGE to "yesterday")
        mode == RangeMode.DAYS -> SyncTrigger.windowExtras(days, null, null)
        mode == RangeMode.CUSTOM -> SyncTrigger.windowExtras(null, start, end)
        else -> emptyMap()
    }

    companion object {
        /** Reads saved extras back, e.g. from a Tasker bundle. */
        fun from(days: String?, start: String?, end: String?, preset: String? = null): RangeChoice {
            when (preset?.trim()?.lowercase()) {
                "today" -> return RangeChoice(RangeMode.TODAY)
                "yesterday" -> return RangeChoice(RangeMode.YESTERDAY)
            }
            val startDate = start?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (startDate != null) {
                return RangeChoice(RangeMode.CUSTOM, start = startDate, end = end?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
            }
            val count = days?.toIntOrNull()
            return if (count != null) RangeChoice(RangeMode.DAYS, days = count) else RangeChoice()
        }
    }
}

/** Chips: since last sync, today, yesterday, last N days, custom dates. Easy default: since last sync. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RangeSelector(choice: RangeChoice, onChange: (RangeChoice) -> Unit) {
    var showDates by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = listOf(
                RangeMode.SINCE_LAST to R.string.automation_range_since_last,
                RangeMode.TODAY to R.string.automation_range_today,
                RangeMode.YESTERDAY to R.string.automation_range_yesterday,
                RangeMode.DAYS to R.string.automation_range_days,
                RangeMode.CUSTOM to R.string.automation_range_custom,
            )
            options.forEach { (mode, label) ->
                val on = choice.mode == mode
                FilterChip(
                    selected = on,
                    onClick = {
                        onChange(choice.copy(mode = mode))
                        // Dates with nothing picked yet: open the picker at once.
                        if (mode == RangeMode.CUSTOM && choice.start == null) showDates = true
                    },
                    label = { Text(stringResource(label), maxLines = 1) },
                    leadingIcon = if (on) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                )
            }
        }
        when (choice.mode) {
            RangeMode.SINCE_LAST, RangeMode.TODAY, RangeMode.YESTERDAY -> Unit
            RangeMode.DAYS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 30, 90).forEach { n ->
                        FilterChip(
                            selected = choice.days == n,
                            onClick = { onChange(choice.copy(days = n)) },
                            label = { Text(stringResource(R.string.automation_range_days_chip, n)) },
                        )
                    }
                }
                OutlinedTextField(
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
            }
            RangeMode.CUSTOM -> {
                val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
                OutlinedCard(onClick = { showDates = true }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val start = choice.start
                        if (start == null) {
                            Text(stringResource(R.string.automation_range_pick_dates), style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(
                                stringResource(
                                    R.string.automation_range_dates,
                                    start.format(format),
                                    choice.end?.format(format) ?: stringResource(R.string.automation_range_now),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val count = ChronoUnit.DAYS.between(start, choice.end ?: LocalDate.now()) + 1
                            Text(
                                stringResource(R.string.automation_range_days_count, count.toInt()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // No end date follows the present day on every run.
                if (choice.end != null) {
                    TextButton(onClick = { onChange(choice.copy(end = null)) }) {
                        Text(stringResource(R.string.automation_range_end_today))
                    }
                }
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
        val today = remember { LocalDate.now() }
        fun ms(date: LocalDate?) = date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = ms(choice.start),
            initialSelectedEndDateMillis = ms(choice.end),
            // Open at the start of the range, or at the present month.
            initialDisplayedMonthMillis = ms(choice.start ?: today),
            // Nothing after the present day.
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= ms(today)!!
                override fun isSelectableYear(year: Int) = year <= today.year
            },
        )
        ModalBottomSheet(onDismissRequest = { showDates = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
                // One tap sets a common range. The calendar below follows it.
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = listOf(
                        R.string.automation_range_yesterday to (today.minusDays(1) to today.minusDays(1)),
                        R.string.automation_preset_week to (today.minusDays(6) to today),
                        R.string.automation_range_days_chip_30 to (today.minusDays(29) to today),
                        R.string.automation_preset_month to (today.withDayOfMonth(1) to today),
                    )
                    presets.forEach { (label, range) ->
                        AssistChip(
                            onClick = { state.setSelection(ms(range.first), ms(range.second)) },
                            label = { Text(stringResource(label), maxLines = 1) },
                        )
                    }
                }
                DateRangePicker(state = state, modifier = Modifier.weight(1f))
                Button(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        // The picker gives UTC midnight, so read the date in UTC.
                        fun toDate(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        onChange(choice.copy(start = toDate(state.selectedStartDateMillis), end = toDate(state.selectedEndDateMillis)))
                        showDates = false
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                ) { Text(stringResource(R.string.automation_done)) }
                TextButton(onClick = { showDates = false }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    }
}
