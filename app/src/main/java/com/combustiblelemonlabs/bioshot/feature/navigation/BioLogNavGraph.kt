package com.combustiblelemonlabs.bioshot.feature.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.feature.chart.PkChartScreen
import com.combustiblelemonlabs.bioshot.feature.dashboard.DashboardScreen
import com.combustiblelemonlabs.bioshot.feature.log.InjectionLogScreen
import com.combustiblelemonlabs.bioshot.feature.medication.MedicationDraft
import com.combustiblelemonlabs.bioshot.feature.medication.MedicationListScreen
import com.combustiblelemonlabs.bioshot.feature.medication.MedicationSetupWizardScreen
import com.combustiblelemonlabs.bioshot.feature.settings.DoctorExportAndSettingsScreen
import com.combustiblelemonlabs.bioshot.feature.symptom.SymptomDiaryScreen
import com.combustiblelemonlabs.bioshot.feature.viewmodel.BioShotViewModel

sealed class NavigationItem(val route: Screen, val label: String, val icon: ImageVector) {
    data object Dashboard : NavigationItem(Screen.Dashboard, "Dashboard", Icons.Rounded.Dashboard)
    data object Medications : NavigationItem(Screen.MedicationList, "Medications", Icons.Rounded.Medication)
    data object InjectionLog : NavigationItem(Screen.InjectionLog, "Body Map", Icons.Rounded.LocationOn)
    data object SymptomDiary : NavigationItem(Screen.SymptomDiary, "Symptoms", Icons.Rounded.Healing)
    data object PkChart : NavigationItem(Screen.PkChart, "PK Curve", Icons.AutoMirrored.Rounded.ShowChart)
}

/**
 * The back stack is the single source of navigation truth. It is remembered with
 * [rememberNavBackStack], so it survives configuration changes and process death, and system Back
 * pops one entry at a time via [NavDisplay]'s onBack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BioShotNavGraph(
    viewModel: BioShotViewModel,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(Screen.Dashboard)

    // ViewModel is the single source of truth for domain data.
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val injectionLogs by viewModel.injectionLogs.collectAsStateWithLifecycle()
    val symptomEntries by viewModel.symptomEntries.collectAsStateWithLifecycle()
    val weights by viewModel.weightLogs.collectAsStateWithLifecycle()
    val drugs by viewModel.drugs.collectAsStateWithLifecycle()

    val currentScreen = backStack.lastOrNull() ?: Screen.Dashboard

    fun navigateToTab(tab: Screen) {
        if (backStack.lastOrNull() != tab) {
            backStack.clear()
            backStack.add(tab)
        }
    }

    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    val navItems = listOf(
        NavigationItem.Dashboard,
        NavigationItem.Medications,
        NavigationItem.InjectionLog,
        NavigationItem.SymptomDiary,
        NavigationItem.PkChart
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar(
                tonalElevation = 0.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                navItems.forEach { item ->
                    NavigationBarItem(
                        selected = currentScreen == item.route,
                        onClick = { navigateToTab(item.route) },
                        icon = { Icon(imageVector = item.icon, contentDescription = item.label) },
                        label = {
                            Text(
                                item.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                onBack = { pop() },
                entryProvider = entryProvider<NavKey>(
                    fallback = { key -> NavEntry(key) { Text("Unknown screen: $key") } }
                ) {
                    entry<Screen.Dashboard> {
                        DashboardScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            weightLogs = weights,
                            onQuickLogClick = { backStack.add(Screen.InjectionLog) },
                            onNavigateToMedications = { backStack.add(Screen.MedicationList) },
                            onNavigateToLog = { backStack.add(Screen.InjectionLog) },
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) },
                            onAddWeightLog = { w, unit, fat, waist, notes ->
                                viewModel.insertWeightLog(w, unit, fat, waist, notes)
                            },
                            innerPadding = innerPadding
                        )
                    }
                    entry<Screen.MedicationList> {
                        MedicationListScreen(
                            medications = medications,
                            onAddMedicationClick = { backStack.add(Screen.MedicationSetupWizard()) },
                            onEditMedication = { medication ->
                                backStack.add(Screen.MedicationSetupWizard(medication.id))
                            },
                            onDeleteMedication = { viewModel.deleteMedication(it) },
                            onDeactivateMedication = { viewModel.deactivateMedication(it) },
                            onActivateMedication = { viewModel.activateMedication(it) },
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) },
                            // Sit above the bottom navigation bar so the add FAB isn't hidden
                            // behind it (only Dashboard previously received innerPadding).
                            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
                        )
                    }
                    entry<Screen.MedicationSetupWizard> { key ->
                        val initialMedication = medications.firstOrNull { it.id == key.medicationId }
                        // On process-death restore the first composition can precede Room's
                        // first emission; composing the wizard then initializes it in add-mode
                        // (rememberSaveable captures initial values once). Hold at a spinner
                        // until the list has emitted, so the wizard initializes in the
                        // correct mode. Known edge: the gate cannot distinguish "not yet
                        // emitted" from "emitted empty", so an edit route over a genuinely
                        // empty database would spin — unreachable via the UI (the edit route
                        // requires an existing med, and reset is not reachable from the
                        // wizard); system Back escapes.
                        if (key.medicationId != null && initialMedication == null && medications.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                        var pendingDraft by remember { mutableStateOf<MedicationDraft?>(null) }
                        // Id of the med being edited while a type-conflict dialog awaits confirmation.
                        var pendingEditId by remember { mutableStateOf<Long?>(null) }
                        var showConflictDialog by remember { mutableStateOf(false) }
                        val activeSameType = medications.firstOrNull {
                            it.isActive &&
                                it.medicationType == pendingDraft?.medicationType &&
                                it.id != pendingEditId
                        }

                        fun applyDraftTo(entity: MedicationEntity, draft: MedicationDraft): MedicationEntity = entity.copy(
                            name = draft.name,
                            dosage = draft.dosage,
                            frequency = draft.frequency,
                            customIntervalDays = draft.customIntervalDays,
                            deviceType = draft.deviceType,
                            notes = draft.notes,
                            isInitialLoadingDose = draft.isInitialLoadingDose,
                            loadingDoseAmount = draft.dosage.takeIf { draft.isInitialLoadingDose },
                            inventoryCount = draft.inventoryCount,
                            expirationDate = draft.expirationDate,
                            medicationType = draft.medicationType,
                            drugId = draft.drugId,
                        )

                        MedicationSetupWizardScreen(
                            initialMedication = initialMedication,
                            drugs = drugs,
                            onSaveMedication = { draft ->
                                if (initialMedication != null) {
                                    // Editing existing — a type change on an active med can collide
                                    // with another active med of the new type, so check first.
                                    val typeChanged = draft.medicationType != initialMedication.medicationType
                                    val editConflict = if (initialMedication.isActive && typeChanged) {
                                        medications.firstOrNull {
                                            it.isActive &&
                                                it.medicationType == draft.medicationType &&
                                                it.id != initialMedication.id
                                        }
                                    } else {
                                        null
                                    }
                                    if (editConflict != null) {
                                        pendingDraft = draft
                                        pendingEditId = initialMedication.id
                                        showConflictDialog = true
                                    } else {
                                        viewModel.updateMedication(applyDraftTo(initialMedication, draft))
                                        pop()
                                    }
                                } else if (draft.isActive) {
                                    // New active med — check for conflict
                                    pendingDraft = draft
                                    pendingEditId = null
                                    val existing = medications.firstOrNull { it.isActive && it.medicationType == draft.medicationType }
                                    if (existing != null) {
                                        showConflictDialog = true
                                    } else {
                                        viewModel.insertMedication(
                                            name = draft.name,
                                            dosage = draft.dosage,
                                            frequency = draft.frequency,
                                            customIntervalDays = draft.customIntervalDays,
                                            deviceType = draft.deviceType,
                                            notes = draft.notes,
                                            isInitialLoadingDose = draft.isInitialLoadingDose,
                                            inventoryCount = draft.inventoryCount,
                                            expirationDate = draft.expirationDate,
                                            medicationType = draft.medicationType,
                                            drugId = draft.drugId,
                                        )
                                        pop()
                                    }
                                } else {
                                    // Future/inactive med — no conflict possible
                                    viewModel.insertMedication(
                                        name = draft.name,
                                        dosage = draft.dosage,
                                        frequency = draft.frequency,
                                        customIntervalDays = draft.customIntervalDays,
                                        deviceType = draft.deviceType,
                                        notes = draft.notes,
                                        isInitialLoadingDose = draft.isInitialLoadingDose,
                                        inventoryCount = draft.inventoryCount,
                                        expirationDate = draft.expirationDate,
                                        medicationType = draft.medicationType,
                                        isActive = false,
                                        drugId = draft.drugId,
                                    )
                                    pop()
                                }
                            },
                            onNavigateBack = { pop() }
                        )

                        if (showConflictDialog && pendingDraft != null && activeSameType != null) {
                            val isEdit = pendingEditId != null
                            AlertDialog(
                                onDismissRequest = { showConflictDialog = false; pendingDraft = null; pendingEditId = null },
                                title = { Text("Replace Active Medication?") },
                                text = {
                                    if (isEdit) {
                                        Text("Your active ${activeSameType.medicationType.uppercase()} medication (${activeSameType.name}) will be deactivated when you save this edit. Continue?")
                                    } else {
                                        Text("Your active ${activeSameType.medicationType.uppercase()} medication (${activeSameType.name}) will be deactivated when you add this new medication. Continue?")
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        // Deactivating the conflicting active med and writing the
                                        // replacement commit together in a single SQLite
                                        // transaction, so a crash between the two can never leave
                                        // zero active medications of the type.
                                        val editId = pendingEditId
                                        pendingDraft?.let { draft ->
                                            if (editId != null && initialMedication != null) {
                                                // Save the edit in place, keeping the med's id.
                                                viewModel.replaceActiveMedication(
                                                    deactivated = activeSameType,
                                                    replacement = applyDraftTo(initialMedication, draft),
                                                    insertReplacement = false,
                                                )
                                            } else {
                                                viewModel.replaceActiveMedication(
                                                    deactivated = activeSameType,
                                                    replacement = draft.toEntity(),
                                                    insertReplacement = true,
                                                )
                                            }
                                        }
                                        showConflictDialog = false
                                        pendingDraft = null
                                        pendingEditId = null
                                        pop()
                                    }) { Text("Replace") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showConflictDialog = false; pendingDraft = null; pendingEditId = null }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }
                        }
                    }
                    entry<Screen.InjectionLog> {
                        InjectionLogScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            shotCount = viewModel.shotCount.collectAsStateWithLifecycle().value,
                            selectedMedicationId = viewModel.selectedMedicationId.collectAsStateWithLifecycle().value,
                            onMedicationSelected = { selectedId -> viewModel.setSelectedMedicationId(selectedId) },
                            onSaveInjectionLog = { draft ->
                                viewModel.insertInjectionLog(draft)
                            },
                            onUpdateInjectionLog = { viewModel.updateInjectionLog(it) },
                            onDeleteInjectionLog = { viewModel.deleteInjectionLog(it) },
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) }
                        )
                    }
                    entry<Screen.SymptomDiary> {
                        SymptomDiaryScreen(
                            symptomEntries = symptomEntries,
                            injectionLogs = injectionLogs,
                            medications = medications,
                            onSaveSymptomEntry = { severity, name, notes, tags ->
                                viewModel.insertSymptomEntry(severity, name, notes, tags)
                            },
                            onDeleteSymptomEntry = { entry -> viewModel.deleteSymptomEntry(entry) },
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) }
                        )
                    }
                    entry<Screen.PkChart> {
                        PkChartScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            drugs = drugs,
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) }
                        )
                    }
                    entry<Screen.DoctorExportAndSettings> {
                        DoctorExportAndSettingsScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            symptomEntries = symptomEntries,
                            drugs = drugs,
                            forceDark = viewModel.forceDark.collectAsStateWithLifecycle().value,
                            remindersEnabled = viewModel.remindersEnabled.collectAsStateWithLifecycle().value,
                            customReminders = viewModel.customReminders.collectAsStateWithLifecycle().value,
                            reminderHour = viewModel.reminderHour.collectAsStateWithLifecycle().value,
                            reminderMinute = viewModel.reminderMinute.collectAsStateWithLifecycle().value,
                            migrationError = viewModel.migrationError.collectAsStateWithLifecycle().value,
                            onForceDarkChanged = { viewModel.setForceDark(it) },
                            onRemindersChanged = { viewModel.setRemindersEnabled(it) },
                            onCustomRemindersChanged = { viewModel.setCustomReminders(it) },
                            onReminderTimeChanged = { h, m -> viewModel.setReminderTime(h, m) },
                            onCheckDatabaseErrors = { viewModel.checkDatabaseErrors() },
                            onResetDatabase = { viewModel.resetDatabase() },
                            onDataImported = { viewModel.invalidateReminders() },
                            onLoadDemoData = { viewModel.loadDemoData() }
                        )
                    }
                }
            )
        }
    }
}
