package com.combustiblelemonlabs.bioshot.feature.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) }
                        )
                    }
                    entry<Screen.MedicationSetupWizard> { key ->
                        val initialMedication = medications.firstOrNull { it.id == key.medicationId }
                        var pendingDraft by remember { mutableStateOf<MedicationDraft?>(null) }
                        var showConflictDialog by remember { mutableStateOf(false) }
                        val activeSameType = medications.firstOrNull { it.isActive && it.medicationType == pendingDraft?.medicationType }

                        MedicationSetupWizardScreen(
                            initialMedication = initialMedication,
                            onSaveMedication = { draft ->
                                if (initialMedication != null) {
                                    // Editing existing — just update
                                    viewModel.updateMedication(
                                        initialMedication.copy(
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
                                        )
                                    )
                                    pop()
                                } else if (draft.isActive) {
                                    // New active med — check for conflict
                                    pendingDraft = draft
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
                                    )
                                    pop()
                                }
                            },
                            onNavigateBack = { pop() }
                        )

                        if (showConflictDialog && pendingDraft != null && activeSameType != null) {
                            AlertDialog(
                                onDismissRequest = { showConflictDialog = false; pendingDraft = null },
                                title = { Text("Replace Active Medication?") },
                                text = {
                                    Text("You already have an active ${activeSameType.medicationType.uppercase()} medication (${activeSameType.name}). Adding this new medication will make it inactive. Continue?")
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        // Deactivate current active, then insert new
                                        viewModel.deactivateMedication(activeSameType)
                                        pendingDraft?.let { draft ->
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
                                            )
                                        }
                                        showConflictDialog = false
                                        pendingDraft = null
                                        pop()
                                    }) { Text("Replace") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showConflictDialog = false; pendingDraft = null }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }
                    }
                    entry<Screen.InjectionLog> {
                        InjectionLogScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            shotCount = viewModel.shotCount.collectAsStateWithLifecycle().value,
                            selectedMedicationId = viewModel.selectedMedicationId.collectAsStateWithLifecycle().value,
                            onMedicationSelected = { selectedId -> viewModel.setSelectedMedicationId(selectedId) },
                            onSaveInjectionLog = { medId, site, dosage, lot, notes, pain, sideEffects, timestamp ->
                                viewModel.insertInjectionLog(medId, site, dosage, lot, notes, pain, sideEffects, timestamp)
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
                            onNavigateToSettings = { backStack.add(Screen.DoctorExportAndSettings) }
                        )
                    }
                    entry<Screen.DoctorExportAndSettings> {
                        DoctorExportAndSettingsScreen(
                            medications = medications,
                            injectionLogs = injectionLogs,
                            symptomEntries = symptomEntries,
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
                            onDataImported = { viewModel.invalidateReminders() }
                        )
                    }
                }
            )
        }
    }
}
