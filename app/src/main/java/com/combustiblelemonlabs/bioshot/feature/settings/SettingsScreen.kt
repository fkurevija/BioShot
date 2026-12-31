package com.combustiblelemonlabs.bioshot.feature.settings

import android.Manifest.permission
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.ReminderUnit
import com.combustiblelemonlabs.bioshot.core.notifications.WorkManagerReminderScheduler
import com.combustiblelemonlabs.bioshot.BuildConfig
import com.combustiblelemonlabs.bioshot.core.usecase.RescheduleRemindersUseCase
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    forceDark: Boolean = false,
    remindersEnabled: Boolean = false,
    customReminders: List<CustomReminder> = CustomReminder.DEFAULT_REMINDERS,
    reminderHour: Int = -1,
    reminderMinute: Int = -1,
    medications: List<MedicationEntity> = emptyList(),
    injectionLogs: List<InjectionLogEntity> = emptyList(),
    onForceDarkChanged: (Boolean) -> Unit = {},
    onRemindersChanged: (Boolean) -> Unit = {},
    onCustomRemindersChanged: (List<CustomReminder>) -> Unit = {},
    onReminderTimeChanged: (Int, Int) -> Unit = { _, _ -> },
    onLoadDemoData: suspend () -> String? = { null },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    // In-flight guard for the debug demo-seed chip (see the AssistChip below).
    var seedingDemoData by remember { mutableStateOf(false) }

    val rescheduleUseCase = remember(appContext) {
        RescheduleRemindersUseCase(WorkManagerReminderScheduler(appContext))
    }

    // Request POST_NOTIFICATIONS at runtime (required on Android 13+, targetSdk 37).
    // Without it, WorkManager enqueues but notifications are silently dropped.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            // Permission granted: enable reminders. The ViewModel funnel
            // (onRemindersChanged → invalidateReminders → rescheduleAllReminders)
            // handles scheduling WorkManager jobs.
            onRemindersChanged(true)
        } else {
            // Permission denied: keep reminders disabled, show a hint
            Toast.makeText(
                context,
                "Notifications disabled — enable them in Settings to receive injection reminders.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Helper to reschedule notifications when settings change
    fun triggerReschedule(
        enabled: Boolean,
        remindersList: List<CustomReminder>,
        newHour: Int = reminderHour,
        newMinute: Int = reminderMinute
    ) {
        rescheduleUseCase(
            medications = medications,
            injectionLogs = injectionLogs,
            remindersEnabled = enabled,
            reminders = remindersList,
            preferredHour = newHour,
            preferredMinute = newMinute,
        )
    }

    var showAddReminderDialog by remember { mutableStateOf(value = false) }

    Card(
        modifier = Modifier.fillMaxWidth().then(modifier),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Injection Reminders (Google Calendar Style)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column {
                            Text(
                                text = "Injection Reminders",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val timeText = if ((reminderHour >= 0) && (reminderMinute >= 0)) {
                                String.format(
                                    androidx.compose.ui.platform.LocalLocale.current.platformLocale,
                                    "Preferred daily time: %02d:%02d",
                                    reminderHour,
                                    reminderMinute
                                )
                            } else {
                                "Default time: Derived from dose schedule"
                            }
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = remindersEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                val alreadyGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (alreadyGranted) {
                                    onRemindersChanged(true)
                                    triggerReschedule(true, customReminders)
                                } else {
                                    // Request runtime permission before enabling reminders
                                    notificationPermissionLauncher.launch(permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                onRemindersChanged(false)
                                triggerReschedule(false, customReminders)
                            }
                        },
                    )
                }

                if (remindersEnabled) {
                    // Reminders List
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (customReminders.isEmpty()) {
                                Text(
                                    text = "No reminders configured. Tap 'Add notification' below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                customReminders.forEach { reminder ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.NotificationsActive,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = reminder.getFormattedLabel(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val updatedList = customReminders.filter { (id) -> id != reminder.id }
                                                onCustomRemindersChanged(updatedList)
                                                triggerReschedule(remindersEnabled, updatedList)
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove reminder",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }

                            TextButton(
                                onClick = { showAddReminderDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Add notification")
                            }
                        }
                    }

                    var showTimePicker by remember { mutableStateOf(value = false) }
                    if (showTimePicker) {
                        val timePickerState = rememberTimePickerState(
                            initialHour = if (reminderHour >= 0) reminderHour else 9,
                            initialMinute = if (reminderMinute >= 0) reminderMinute else 0,
                            is24Hour = false
                        )
                        AlertDialog(
                            onDismissRequest = { showTimePicker = false },
                            title = { Text("Configure Preferred Time of Day") },
                            text = {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TimePicker(state = timePickerState)
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        onReminderTimeChanged(timePickerState.hour, timePickerState.minute)
                                        triggerReschedule(remindersEnabled, customReminders, timePickerState.hour, timePickerState.minute)
                                        showTimePicker = false
                                    }
                                ) {
                                    Text("Save Time")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
                            }
                        )
                    }

                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(imageVector = Icons.Rounded.Schedule, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Set Preferred Time of Day")
                    }
                }
            }

            if (showAddReminderDialog) {
                var customAmountInput by remember { mutableStateOf("10") }
                var selectedUnit by remember { mutableStateOf(ReminderUnit.MINUTES) }

                AlertDialog(
                    onDismissRequest = { showAddReminderDialog = false },
                    title = { Text("Add Reminder") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Quick Presets:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SuggestionChip(
                                    onClick = {
                                        val newReminder = CustomReminder(amount = 10, unit = ReminderUnit.MINUTES)
                                        val updatedList = customReminders + newReminder
                                        onCustomRemindersChanged(updatedList)
                                        triggerReschedule(remindersEnabled, updatedList)
                                        showAddReminderDialog = false
                                    },
                                    label = { Text("10 mins") }
                                )
                                SuggestionChip(
                                    onClick = {
                                        val newReminder = CustomReminder(amount = 1, unit = ReminderUnit.HOURS)
                                        val updatedList = customReminders + newReminder
                                        onCustomRemindersChanged(updatedList)
                                        triggerReschedule(remindersEnabled, updatedList)
                                        showAddReminderDialog = false
                                    },
                                    label = { Text("1 hour") }
                                )
                                SuggestionChip(
                                    onClick = {
                                        val newReminder = CustomReminder(amount = 1, unit = ReminderUnit.DAYS)
                                        val updatedList = customReminders + newReminder
                                        onCustomRemindersChanged(updatedList)
                                        triggerReschedule(remindersEnabled, updatedList)
                                        showAddReminderDialog = false
                                    },
                                    label = { Text("1 day") }
                                )
                                SuggestionChip(
                                    onClick = {
                                        val newReminder = CustomReminder(amount = 1, unit = ReminderUnit.WEEKS)
                                        val updatedList = customReminders + newReminder
                                        onCustomRemindersChanged(updatedList)
                                        triggerReschedule(remindersEnabled, updatedList)
                                        showAddReminderDialog = false
                                    },
                                    label = { Text("1 week") }
                                )
                            }

                            HorizontalDivider()

                            Text("Custom Reminder:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customAmountInput,
                                    onValueChange = { customAmountInput = it.filter { char -> char.isDigit() } },
                                    label = { Text("Amount") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )

                                var unitExpanded by remember { mutableStateOf(value = false) }
                                ExposedDropdownMenuBox(
                                    expanded = unitExpanded,
                                    onExpandedChange = { unitExpanded = !unitExpanded },
                                    modifier = Modifier.weight(1.5f)
                                ) {
                                    OutlinedTextField(
                                        value = selectedUnit.name.lowercase().replaceFirstChar { it.uppercase() },
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Unit") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitExpanded) },
                                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                                    )
                                    ExposedDropdownMenu(
                                        expanded = unitExpanded,
                                        onDismissRequest = { unitExpanded = false }
                                    ) {
                                        ReminderUnit.entries.forEach { u ->
                                            DropdownMenuItem(
                                                text = { Text(u.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                                onClick = {
                                                    selectedUnit = u
                                                    unitExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val amt = customAmountInput.toIntOrNull() ?: 1
                                val newReminder = CustomReminder(amount = amt, unit = selectedUnit)
                                val updatedList = customReminders + newReminder
                                onCustomRemindersChanged(updatedList)
                                triggerReschedule(remindersEnabled, updatedList)
                                showAddReminderDialog = false
                            }
                        ) {
                            Text("Add")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAddReminderDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            HorizontalDivider()

            // 2. Dark Theme
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Rounded.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column {
                        Text(text = "Dark Theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(text = "Uses system theme if disabled", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(checked = forceDark, onCheckedChange = onForceDarkChanged)
            }

            HorizontalDivider()

            // Debug section — only rendered in debug builds; invisible in release.
            if (BuildConfig.DEBUG) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Rounded.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text(text = "Debug", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(text = "Loads clearly-labeled demo data to preview dashboard cards", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    AssistChip(
                        enabled = !seedingDemoData,
                        onClick = {
                            // Await the seed, then report the ACTUAL outcome: the success
                            // toast used to fire synchronously before the async seed even
                            // started, and failures were never surfaced at all. The chip
                            // disables while seeding so a double-tap can't race the
                            // ViewModel's dedupe from two concurrent launches.
                            seedingDemoData = true
                            scope.launch {
                                try {
                                    val error = onLoadDemoData()
                                    Toast.makeText(
                                        context,
                                        error ?: "Demo data loaded — open your Dashboard to see it",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } finally {
                                    seedingDemoData = false
                                }
                            }
                        },
                        label = { Text("Load demo data") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                    )
                }

                HorizontalDivider()
            }

            // 6. About BioShot (at the bottom)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column {
                        Text(text = "About BioShot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(text = "Version 1.0.0 • Biologic & Biosimilar Tracker", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Preset chip used by the add-reminder dialog.
 * The monolith referenced `SuggestionChip` without defining it; this is the minimal
 * stand-in that keeps the existing (onClick, label) call contract.
 */
@Composable
private fun SuggestionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        label()
    }
}
