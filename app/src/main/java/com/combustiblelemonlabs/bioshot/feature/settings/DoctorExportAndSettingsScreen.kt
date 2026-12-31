package com.combustiblelemonlabs.bioshot.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.tooling.preview.Preview
import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoctorExportAndSettingsScreen(
    medications: List<MedicationEntity>,
    injectionLogs: List<InjectionLogEntity>,
    symptomEntries: List<SymptomEntryEntity>,
    drugs: List<DrugEntity> = emptyList(),
    modifier: Modifier = Modifier,
    forceDark: Boolean = false,
    remindersEnabled: Boolean = false,
    customReminders: List<CustomReminder> = CustomReminder.DEFAULT_REMINDERS,
    reminderHour: Int = -1,
    reminderMinute: Int = -1,
    migrationError: String? = null,
    onForceDarkChanged: (Boolean) -> Unit = {},
    onRemindersChanged: (Boolean) -> Unit = {},
    onCustomRemindersChanged: (List<CustomReminder>) -> Unit = {},
    onReminderTimeChanged: (Int, Int) -> Unit = { _, _ -> },
    onCheckDatabaseErrors: () -> Unit = {},
    onResetDatabase: () -> Unit = {},
    onDataImported: () -> Unit = {},
    // Non-null default: a caller that forgets to wire the callback gets an honest toast
    // instead of the "success" message (null is the success sentinel).
    onLoadDemoData: suspend () -> String? = { "Demo seeding is not available" },
) {
    val context = LocalContext.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Doctor Visit Export & Settings") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(16.dp)
                .padding(bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Report Export Section
            DoctorExportScreen(
                medications = medications,
                injectionLogs = injectionLogs,
                symptomEntries = symptomEntries,
                drugs = drugs,
            )

            // Settings Section
            Text(
                text = "App Settings & Preferences",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            SettingsScreen(
                forceDark = forceDark,
                remindersEnabled = remindersEnabled,
                customReminders = customReminders,
                reminderHour = reminderHour,
                reminderMinute = reminderMinute,
                medications = medications,
                injectionLogs = injectionLogs,
                onForceDarkChanged = onForceDarkChanged,
                onRemindersChanged = onRemindersChanged,
                onCustomRemindersChanged = onCustomRemindersChanged,
                onReminderTimeChanged = onReminderTimeChanged,
                onLoadDemoData = onLoadDemoData,
            )

            BackupImportScreen(
                migrationError = migrationError,
                onCheckDatabaseErrors = onCheckDatabaseErrors,
                onResetDatabase = onResetDatabase,
                onDataImported = onDataImported,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorExportAndSettingsScreenPreview() {
    BioShotTheme {
        DoctorExportAndSettingsScreen(
            medications = emptyList(),
            injectionLogs = emptyList(),
            symptomEntries = emptyList()
        )
    }
}
