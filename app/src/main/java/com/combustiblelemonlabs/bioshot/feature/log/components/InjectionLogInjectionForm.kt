package com.combustiblelemonlabs.bioshot.feature.log.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InjectionLogInjectionForm(
    medications: List<MedicationEntity>,
    selectedMedicationId: Long,
    onMedicationSelected: (Long) -> Unit,
    dosageGiven: String,
    onDosageChanged: (String) -> Unit,
    lotNumber: String,
    onLotNumberChanged: (String) -> Unit,
    painLevel: Float,
    onPainLevelChanged: (Float) -> Unit,
    notes: String,
    onNotesChanged: (String) -> Unit,
    selectedSite: InjectionSite,
    onSiteSelected: (InjectionSite) -> Unit,
    recentSites: List<InjectionSite>,
    recommendedSite: InjectionSite,
    selectedTimestamp: Long,
    onShowDateTimePicker: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = SimpleDateFormat("MMM dd, yyyy - HH:mm", androidx.compose.ui.platform.LocalLocale.current.platformLocale).apply {
        timeZone = TimeZone.getDefault()
    }
    val formattedDateTime = dateFormat.format(Date(selectedTimestamp))
    val isRecentSite = recentSites.contains(selectedSite)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Record New Injection",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Site Rotation Warning Banner
        if (isRecentSite) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Rounded.Warning, contentDescription = "Warning")
                        Text(
                            text = "Site Rotation Warning",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "You injected at ${selectedSite.name.replace("_", " ")} within your last 3 injections. Proper site rotation prevents tissue damage and ensures consistent absorption.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = { onSiteSelected(recommendedSite) },
                        border = BorderStroke(2.dp, MaterialTheme.colorScheme.onErrorContainer),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text("Switch to Recommended (${recommendedSite.name.replace("_", " ")})")
                    }
                }
            }
        }

        // Date & Time Selector Card
        OutlinedCard(
            onClick = onShowDateTimePicker,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(imageVector = Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Date & Time:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formattedDateTime,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(imageVector = Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }

        // Medication selector — only show active medications
        val activeMedications = medications.filter { it.isActive }
        if (activeMedications.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            val selectedMed = activeMedications.find { it.id == selectedMedicationId }
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = selectedMed?.name ?: "Select medication",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Medication") },
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    activeMedications.forEach { med ->
                        DropdownMenuItem(
                            text = { Text(med.name) },
                            onClick = {
                                onMedicationSelected(med.id)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = dosageGiven,
                onValueChange = { onDosageChanged(it) },
                label = { Text("Dosage (e.g. 40mg)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = lotNumber,
                onValueChange = { onLotNumberChanged(it) },
                label = { Text("Lot #") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Slider(
                value = painLevel,
                onValueChange = { onPainLevelChanged(it) },
                valueRange = 0f..10f,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Pain: ${painLevel.toInt()}/10",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { onNotesChanged(it) },
            label = { Text("Notes (optional)") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = { onSave() },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Injection Log", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun InjectionLogInjectionFormPreview() {
    BioShotTheme {
        InjectionLogInjectionForm(
            medications = emptyList(),
            selectedMedicationId = 0L,
            onMedicationSelected = {},
            dosageGiven = "40mg",
            onDosageChanged = {},
            lotNumber = "LOT123",
            onLotNumberChanged = {},
            painLevel = 2f,
            onPainLevelChanged = {},
            notes = "Feeling good",
            onNotesChanged = {},
            selectedSite = InjectionSite.ABDOMEN_LEFT,
            onSiteSelected = {},
            recentSites = emptyList(),
            recommendedSite = InjectionSite.THIGH_LEFT,
            selectedTimestamp = System.currentTimeMillis(),
            onShowDateTimePicker = {},
            onSave = {}
        )
    }
}
