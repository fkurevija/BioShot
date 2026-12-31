package com.combustiblelemonlabs.bioshot.feature.medication

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.pk.DrugCatalog
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import com.combustiblelemonlabs.bioshot.core.schedule.LoadingDosePolicy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.combustiblelemonlabs.bioshot.core.schedule.InductionNotes
import com.combustiblelemonlabs.bioshot.core.schedule.InductionPhase
import com.combustiblelemonlabs.bioshot.feature.medication.components.SyringeCalculatorCard
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicationSetupWizardScreen(
    onSaveMedication: (MedicationDraft) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialMedication: MedicationEntity? = null,
    drugs: List<DrugEntity> = emptyList(),
) {
    var name by rememberSaveable { mutableStateOf(initialMedication?.name ?: "") }
    var dosage by rememberSaveable { mutableStateOf(initialMedication?.dosage ?: "") }

    val initialPreset = if (initialMedication != null) {
        FrequencyPreset.entries.find { it.scheduleType == initialMedication.frequency } ?: FrequencyPreset.CUSTOM
    } else {
        FrequencyPreset.BIWEEKLY
    }
    var selectedPreset by rememberSaveable { mutableStateOf(initialPreset) }

    val initialInterval = if (initialMedication?.frequency == ScheduleType.CUSTOM) {
        DoseSchedule.splitIntervalDays(initialMedication.customIntervalDays)
    } else {
        null
    }
    var customNumberText by rememberSaveable {
        mutableStateOf(initialInterval?.first?.toString() ?: "4")
    }
    var customUnit by rememberSaveable {
        mutableStateOf(
            if (initialInterval != null) {
                CustomUnit.entries.firstOrNull { it.daysMultiplier == initialInterval.second } ?: CustomUnit.DAYS
            } else {
                CustomUnit.WEEKS
            }
        )
    }

    var deviceType by rememberSaveable { mutableStateOf(initialMedication?.deviceType ?: DeviceType.PEN) }

    // v4 columns are edited in the wizard instead of staying permanently at their defaults.
    var inventoryText by rememberSaveable {
        mutableStateOf(initialMedication?.inventoryCount?.takeIf { it > 0 }?.toString() ?: "")
    }
    var expirationText by rememberSaveable {
        mutableStateOf(
            initialMedication?.expirationDate?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
            } ?: ""
        )
    }

    // Induction is a typed, editable field. Parsing/formatting round-trips through the notes
    // column, so editing an existing therapy restores the exact induction text.
    val initialNotes = InductionNotes.parse(initialMedication?.notes)
    var inductionEnabled by rememberSaveable { mutableStateOf(initialNotes.first.enabled) }
    var inductionText by rememberSaveable { mutableStateOf(initialNotes.first.description) }
    var notes by rememberSaveable { mutableStateOf(initialNotes.second) }

    var freqExpanded by remember { mutableStateOf(false) }
    var unitExpanded by remember { mutableStateOf(false) }
    var deviceExpanded by remember { mutableStateOf(false) }
    var typeExpanded by remember { mutableStateOf(false) }
    var medicationType by rememberSaveable { mutableStateOf(initialMedication?.medicationType ?: "biologic") }

    // Linked drug drives the per-drug PK half-life. Smart pre-select from the med name until the
    // user picks manually; editing an existing med keeps its current link. Suggestions narrow to
    // the selected medication type so a GLP-1 name won't link under Biologic (and vice versa).
    var selectedDrugId by rememberSaveable { mutableStateOf(initialMedication?.drugId) }
    var drugExpanded by remember { mutableStateOf(false) }
    // rememberSaveable, not remember: on rotation/process restore a plain remember would
    // reset this to false, the suggestion effect below would re-run, and a drug link the
    // user explicitly chose (or declined) would be silently replaced by the name-based
    // suggestion — saving an unconfirmed drugId.
    var drugPickedManually by rememberSaveable { mutableStateOf(initialMedication != null) }
    // A linked drug must match the current medication type. Switching the type clears a link
    // that no longer fits and re-arms name-based suggestions for the new type, so a
    // mismatched drugId can never be saved under the wrong type. Declared BEFORE the
    // suggestion effect so a clear is followed by a fresh suggestion in the same change.
    // Keyed on (medicationType, drugs): the catalog can emit AFTER the wizard's first
    // composition (the nav gate waits for medications, not drugs), so keying on the type
    // alone would leave a pre-existing mismatched link uncleared until some later change —
    // the same DB state behaving differently run-to-run. With drugs in the keys, the clear
    // is deterministic once the catalog arrives.
    LaunchedEffect(medicationType, drugs) {
        val linked = drugs.firstOrNull { it.id == selectedDrugId }
        if (linked != null && DrugCatalog.typeOf(linked) != medicationType) {
            selectedDrugId = null
            drugPickedManually = false
        }
    }
    LaunchedEffect(name, drugs, medicationType) {
        if (!drugPickedManually) {
            val typedDrugs = drugs.filter { DrugCatalog.typeOf(it) == medicationType }
            selectedDrugId = DrugCatalog.suggestFor(name, typedDrugs)?.id
        }
    }

    val finalScheduleType = selectedPreset.scheduleType
    val parsedCustomDays = if (finalScheduleType == ScheduleType.CUSTOM) {
        DoseSchedule.parseCustomIntervalDays(customNumberText, customUnit.daysMultiplier)
    } else {
        null
    }
    val customIntervalError = if (finalScheduleType == ScheduleType.CUSTOM && parsedCustomDays == null) {
        "Enter a whole number of ${customUnit.label.lowercase()} greater than 0"
    } else {
        null
    }
    val finalIntervalDays = if (finalScheduleType == ScheduleType.CUSTOM) {
        parsedCustomDays ?: 0
    } else {
        selectedPreset.defaultDays
    }

    val isFormValid = name.isNotBlank() && dosage.isNotBlank() && customIntervalError == null
    val loadingIntervals = if (inductionEnabled) LoadingDosePolicy.parseIntervalsDays(inductionText) else null
    val parsedInventory = inventoryText.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
    val parsedExpiration = try {
        if (expirationText.isBlank()) null
        else LocalDate.parse(expirationText.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (_: Exception) {
        null
    }

    val saveAction = {
        if (isFormValid) {
            onSaveMedication(
                MedicationDraft(
                    name = name.trim(),
                    dosage = dosage.trim(),
                    frequency = finalScheduleType,
                    customIntervalDays = finalIntervalDays,
                    deviceType = deviceType,
                    notes = InductionNotes.format(InductionPhase(inductionEnabled, inductionText), notes),
                    isInitialLoadingDose = inductionEnabled && loadingIntervals != null,
                    loadingIntervalsDays = loadingIntervals,
                    inventoryCount = parsedInventory,
                    expirationDate = parsedExpiration,
                    medicationType = medicationType,
                    drugId = selectedDrugId,
                )
            )
        }
    }

    val applyPresetAction: (BiologicPreset, String) -> Unit = { (presetName, defaultDosage, scheduleType, defaultDays), type ->
        name = presetName
        medicationType = type
        if (dosage.isBlank()) dosage = defaultDosage
        selectedPreset = when (scheduleType) {
            ScheduleType.DAILY -> FrequencyPreset.DAILY
            ScheduleType.WEEKLY -> FrequencyPreset.WEEKLY
            ScheduleType.BIWEEKLY -> FrequencyPreset.BIWEEKLY
            ScheduleType.MONTHLY -> FrequencyPreset.MONTHLY
            ScheduleType.AS_NEEDED -> FrequencyPreset.AS_NEEDED
            ScheduleType.CUSTOM -> {
                DoseSchedule.splitIntervalDays(defaultDays)?.let { (number, multiplier) ->
                    customNumberText = number.toString()
                    customUnit = CustomUnit.entries.first { it.daysMultiplier == multiplier }
                }
                FrequencyPreset.CUSTOM
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(if (initialMedication != null) "Edit Therapy" else "Add Biologics or GLP-1") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = saveAction,
                        enabled = isFormValid
                    ) {
                        Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Button(
                        onClick = saveAction,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = isFormValid,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(imageVector = Icons.Rounded.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Medication", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                text = if (initialMedication != null) "Edit Medication Details" else "Therapy Setup Wizard",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Track your prescribed biologic therapy or GLP-1 peptide treatment with precise pharmacokinetic estimates and reminders.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Medication type — choose GLP-1 or Biologic first. Everything below (presets and the
            // Linked Drug list) narrows to the chosen type so the two never get mixed together.
            ExposedDropdownMenuBox(
                expanded = typeExpanded,
                onExpandedChange = { typeExpanded = !typeExpanded }
            ) {
                OutlinedTextField(
                    value = if (medicationType == "glp1") "GLP-1 / Peptide" else "Biologic",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Medication Type *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Biologic") },
                        onClick = { medicationType = "biologic"; typeExpanded = false }
                    )
                    DropdownMenuItem(
                        text = { Text("GLP-1 / Peptide") },
                        onClick = { medicationType = "glp1"; typeExpanded = false }
                    )
                }
            }

            // Syringe Calculator Card for GLP-1s / Peptides
            SyringeCalculatorCard(
                onApplyDosage = { calculatedDosage ->
                    dosage = calculatedDosage
                }
            )

            // Quick-select presets — only the chosen type's, so the two lists never mix.
            if (medicationType == "biologic") {
                PresetChipsSection("Quick Select Biologic", BIOLOGIC_PRESETS, name, applyPresetAction, "biologic")
            }
            if (medicationType == "glp1") {
                PresetChipsSection("Quick Select GLP-1 Peptide", GLP1_PRESETS, name, applyPresetAction, "glp1")
            }

            // Linked Drug — pick this first. It auto-fills the medication name below and drives
            // the per-drug PK half-life. The list narrows to the selected medication type.
            val selectedDrug = drugs.firstOrNull { it.id == selectedDrugId }
            val typedDrugs = drugs.filter { DrugCatalog.typeOf(it) == medicationType }
            ExposedDropdownMenuBox(
                expanded = drugExpanded,
                onExpandedChange = { drugExpanded = !drugExpanded }
            ) {
                OutlinedTextField(
                    value = selectedDrug?.let { d -> d.genericName?.let { "${d.name} ($it)" } ?: d.name }
                        ?: "Not linked",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Linked Drug (PK half-life)") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = drugExpanded) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = drugExpanded,
                    onDismissRequest = { drugExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Not linked (default PK)") },
                        onClick = {
                            selectedDrugId = null
                            drugPickedManually = true
                            drugExpanded = false
                        }
                    )
                    typedDrugs.forEach { drug ->
                        DropdownMenuItem(
                            text = { Text(drug.genericName?.let { "${drug.name} ($it)" } ?: drug.name) },
                            onClick = {
                                selectedDrugId = drug.id
                                // Auto-fill the medication name as "Brand (generic)".
                                name = drug.genericName?.let { "${drug.name} ($it)" } ?: drug.name
                                drugPickedManually = true
                                drugExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Medication Name *") },
                placeholder = { Text("e.g. Humira, Mounjaro (Tirzepatide)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(imageVector = Icons.Rounded.Medication, contentDescription = null) }
            )

            OutlinedTextField(
                value = dosage,
                onValueChange = { dosage = it },
                label = { Text("Dosage * (e.g. 40mg / 2.5mg)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(imageVector = Icons.Rounded.Science, contentDescription = null) }
            )

            // Frequency Preset Dropdown
            ExposedDropdownMenuBox(
                expanded = freqExpanded,
                onExpandedChange = { freqExpanded = !freqExpanded }
            ) {
                OutlinedTextField(
                    value = selectedPreset.label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Frequency Schedule *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = freqExpanded) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = freqExpanded,
                    onDismissRequest = { freqExpanded = false }
                ) {
                    FrequencyPreset.entries.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label) },
                            onClick = {
                                selectedPreset = preset
                                freqExpanded = false
                            }
                        )
                    }
                }
            }

            if (selectedPreset == FrequencyPreset.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customNumberText,
                        onValueChange = { customNumberText = it },
                        label = { Text("Every...") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        isError = customIntervalError != null
                    )
                    ExposedDropdownMenuBox(
                        expanded = unitExpanded,
                        onExpandedChange = { unitExpanded = !unitExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = customUnit.label,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitExpanded) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = unitExpanded,
                            onDismissRequest = { unitExpanded = false }
                        ) {
                            CustomUnit.entries.forEach { unit ->
                                DropdownMenuItem(
                                    text = { Text(unit.label) },
                                    onClick = {
                                        customUnit = unit
                                        unitExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (customIntervalError != null) {
                    Text(
                        text = customIntervalError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Device Type Dropdown
            ExposedDropdownMenuBox(
                expanded = deviceExpanded,
                onExpandedChange = { deviceExpanded = !deviceExpanded }
            ) {
                OutlinedTextField(
                    value = deviceType.name.replace("_", " "),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Delivery Device Type *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = deviceExpanded) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = deviceExpanded,
                    onDismissRequest = { deviceExpanded = false }
                ) {
                    DeviceType.entries.forEach { device ->
                        DropdownMenuItem(
                            text = { Text(device.name.replace("_", " ")) },
                            onClick = {
                                deviceType = device
                                deviceExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Rounded.Timeline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(text = "Initial Loading / Induction Doses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Switch(
                            checked = inductionEnabled,
                            onCheckedChange = { inductionEnabled = it }
                        )
                    }
                    if (inductionEnabled) {
                        Text(
                            text = "Configures protocol for initial ramp-up / double dosing phases common in biologic therapy and GLP-1 titration schedules.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = inductionText,
                            onValueChange = { inductionText = it },
                            label = { Text("Induction schedule (e.g. Weeks 0, 2, 4)") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes / Instructions (Optional)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )

            OutlinedTextField(
                value = inventoryText,
                onValueChange = { inventoryText = it },
                label = { Text("Doses on hand (Optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = expirationText,
                onValueChange = { expirationText = it },
                label = { Text("Expiration yyyy-MM-dd (Optional)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
    }
}

@Composable
fun PresetChipsSection(
    title: String,
    presets: List<BiologicPreset>,
    selectedName: String,
    onPresetSelected: (BiologicPreset, String) -> Unit,
    medicationType: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                val isSelected = selectedName == preset.name
                FilterChip(
                    selected = isSelected,
                    onClick = { onPresetSelected(preset, medicationType) },
                    label = { Text(preset.name) }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MedicationSetupWizardScreenPreview() {
    BioShotTheme {
        MedicationSetupWizardScreen(
            onSaveMedication = { _ -> },
            onNavigateBack = {}
        )
    }
}
