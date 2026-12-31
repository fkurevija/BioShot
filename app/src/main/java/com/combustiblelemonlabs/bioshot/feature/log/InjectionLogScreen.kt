package com.combustiblelemonlabs.bioshot.feature.log

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.schedule.SiteRotation
import com.combustiblelemonlabs.bioshot.feature.log.components.InjectionLogBodyMap
import com.combustiblelemonlabs.bioshot.feature.log.components.InjectionLogInjectionForm
import com.combustiblelemonlabs.bioshot.feature.log.components.InjectionLogItemCard
import com.combustiblelemonlabs.bioshot.feature.log.components.EditInjectionLogDialog
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InjectionLogScreen(
    medications: List<MedicationEntity>,
    injectionLogs: List<InjectionLogEntity>,
    shotCount: Int,
    selectedMedicationId: Long,
    onMedicationSelected: (Long) -> Unit,
    onSaveInjectionLog: (InjectionLogDraft) -> Unit,
    onUpdateInjectionLog: (InjectionLogEntity) -> Unit,
    onDeleteInjectionLog: (InjectionLogEntity) -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedSite by remember { mutableStateOf(InjectionSite.ABDOMEN_LEFT) }
    var administrationKind by remember { mutableStateOf(AdministrationKind.SC_INJECTION) }
    var infusionValues by remember { mutableStateOf(InfusionFormValues()) }

    val recommendedSite = remember(injectionLogs) {
        SiteRotation.recommendedSite(injectionLogs.map { it.site })
    }

    var dosageInput by remember { mutableStateOf("") }
    var lotNumberInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }
    var painLevelInput by remember { mutableFloatStateOf(1f) }

    var selectedTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(value = false) }
    var showTimePicker by remember { mutableStateOf(value = false) }
    var tempDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var logToEdit by remember { mutableStateOf<InjectionLogEntity?>(null) }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedTimestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = millis
                            }
                            val localCal = Calendar.getInstance(TimeZone.getDefault()).apply {
                                timeInMillis = selectedTimestamp
                                set(Calendar.YEAR, utcCal[Calendar.YEAR])
                                set(Calendar.MONTH, utcCal[Calendar.MONTH])
                                set(Calendar.DAY_OF_MONTH, utcCal[Calendar.DAY_OF_MONTH])
                            }
                            tempDateMillis = localCal.timeInMillis
                        }
                        showDatePicker = false
                        showTimePicker = true
                    },
                ) { Text("Next (Time)") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                ) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = selectedTimestamp }
        val timePickerState = rememberTimePickerState(
            initialHour = cal[Calendar.HOUR_OF_DAY],
            initialMinute = cal[Calendar.MINUTE],
            is24Hour = false,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Injection Time") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val calendar = Calendar.getInstance(TimeZone.getDefault()).apply {
                            timeInMillis = tempDateMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        selectedTimestamp = calendar.timeInMillis
                        showTimePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }

    if (logToEdit != null) {
        EditInjectionLogDialog(
            log = logToEdit!!,
            medications = medications,
            onDismiss = { logToEdit = null },
            onSave = { updatedLog ->
                onUpdateInjectionLog(updatedLog)
                logToEdit = null
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Injection & Site Rotation") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(imageVector = Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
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
            // Shot Count Badge — a proper tonal pill with an icon instead of a flat gray box.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (shotCount == 1) "1 shot logged" else "$shotCount shots logged",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            // Body Map Component
            InjectionLogBodyMap(
                selectedSite = selectedSite,
                onSiteSelected = { selectedSite = it }
            )

            // Injection Form Card
            InjectionLogInjectionForm(
                medications = medications,
                selectedMedicationId = selectedMedicationId,
                onMedicationSelected = onMedicationSelected,
                dosageGiven = dosageInput,
                onDosageChanged = { dosageInput = it },
                lotNumber = lotNumberInput,
                onLotNumberChanged = { lotNumberInput = it },
                painLevel = painLevelInput,
                onPainLevelChanged = { painLevelInput = it },
                notes = notesInput,
                onNotesChanged = { notesInput = it },
                selectedSite = selectedSite,
                onSiteSelected = { selectedSite = it },
                recentSites = SiteRotation.recentSites(injectionLogs.map { it.site }),
                recommendedSite = recommendedSite,
                selectedTimestamp = selectedTimestamp,
                onShowDateTimePicker = { showDatePicker = true },
                administrationKind = administrationKind,
                onAdministrationKindSelected = { administrationKind = it },
                infusionValues = infusionValues,
                onInfusionValuesChanged = { infusionValues = it },
                onSave = {
                    // Require an existing ACTIVE medication. A stale or deleted selection must
                    // not silently write a log against a missing medication (no FK enforces
                    // this); the form disables Save when none is selected, so this is the
                    // second line of defense. The dosage fallback uses the med's own dosage —
                    // never a fabricated constant.
                    val med = medications.find { it.id == selectedMedicationId && it.isActive }
                    if (med != null) {
                        val isIv = administrationKind == AdministrationKind.IV_INFUSION
                        onSaveInjectionLog(
                            InjectionLogDraft(
                                medicationId = selectedMedicationId,
                                site = selectedSite,
                                dosageGiven = dosageInput.ifBlank { med.dosage },
                                lotNumber = lotNumberInput.ifBlank { null },
                                notes = notesInput.ifBlank { null },
                                painLevel = if (isIv) null else painLevelInput.toInt(),
                                sideEffects = emptyList(),
                                timestamp = selectedTimestamp,
                                kind = administrationKind,
                                infusionStartedAt = if (isIv) infusionValues.startedAt ?: selectedTimestamp else null,
                                infusionEndedAt = if (isIv) infusionValues.endedAt ?: infusionValues.startedAt ?: selectedTimestamp else null,
                                premedication = if (isIv) infusionValues.premedication else null,
                                reactionSeverity = if (isIv) infusionValues.reactionSeverity else null,
                                facility = if (isIv) infusionValues.facility else null,
                            )
                        )
                        dosageInput = ""
                        lotNumberInput = ""
                        notesInput = ""
                        selectedTimestamp = System.currentTimeMillis()
                        infusionValues = InfusionFormValues()
                        administrationKind = AdministrationKind.SC_INJECTION
                    }
                }
            )

            // Past Logs History Section
            Text(
                text = "Injection History",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (injectionLogs.isEmpty()) {
                Text(
                    text = "No injection history recorded yet. Log your first shot above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
                        .padding(16.dp)
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    injectionLogs.forEach { log ->
                        InjectionLogItemCard(
                            log = log,
                            onEdit = { logToEdit = log },
                            onDelete = { onDeleteInjectionLog(log) }
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun InjectionLogScreenPreview() {
    BioShotTheme {
        InjectionLogScreen(
            medications = emptyList(),
            injectionLogs = emptyList(),
            shotCount = 0,
            selectedMedicationId = 0,
            onMedicationSelected = {},
            onSaveInjectionLog = { _ -> },
            onUpdateInjectionLog = {},
            onDeleteInjectionLog = {},
            onNavigateToSettings = {}
        )
    }
}
