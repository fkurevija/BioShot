package com.combustiblelemonlabs.bioshot.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.feature.settings.components.DoctorReportSection

@Composable
fun DoctorExportScreen(
    medications: List<MedicationEntity>,
    injectionLogs: List<InjectionLogEntity>,
    symptomEntries: List<SymptomEntryEntity>,
    modifier: Modifier = Modifier,
) {
    DoctorReportSection(
        medications = medications,
        injectionLogs = injectionLogs,
        symptomEntries = symptomEntries,
        modifier = modifier,
    )
}
