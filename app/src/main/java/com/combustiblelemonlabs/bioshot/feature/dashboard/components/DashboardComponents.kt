package com.combustiblelemonlabs.bioshot.feature.dashboard.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.getFormattedFrequency
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.schedule.DoseSchedule
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme
import java.text.SimpleDateFormat
import java.util.*

/** Displays the next dose countdown with days/hours remaining. */
@Composable
fun NextDoseCountdownCard(
    latestMedication: MedicationEntity?,
    latestLog: InjectionLogEntity?,
    diffMillis: Long,
    intervalProgress: DoseSchedule.IntervalProgress? = null,
    onNavigateToMedications: () -> Unit,
    onQuickLogClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Next Dose Countdown",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (latestMedication == null) {
                Text(
                    text = "No medication configured yet. Tap to set up your biologic medication.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = onNavigateToMedications,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Set Up Medication")
                }
            } else {
                Text(
                    text = latestMedication.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Dosage: " + latestMedication.dosage + " (" + latestMedication.getFormattedFrequency() + ")",
                    style = MaterialTheme.typography.bodyMedium
                )

                Spacer(modifier = Modifier.height(4.dp))

                if (diffMillis > 0) {
                    val (daysRemaining, hoursRemaining) = DoseSchedule.countdownParts(diffMillis)

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CountdownUnit(value = daysRemaining.toString(), label = "Days")
                            CountdownUnit(value = hoursRemaining.toString(), label = "Hours")
                        }
                    }
                } else {
                    Text(
                        text = "Dose is due or overdue!",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Derived interval progress ("Day X of Y"). Shown whenever the schedule has a
                // defined interval; the value comes from the last-dose instant and the medication
                // schedule, not from a stored field — hence the "derived" caption.
                if (intervalProgress != null) {
                    IntervalProgressBar(intervalProgress)
                }

                Button(
                    onClick = onQuickLogClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(imageVector = Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Quick Log Injection")
                }
            }
        }
    }
}

/** Displays the last injection site information. */
@Composable
fun LatestInjectionInfoCard(
    latestLog: InjectionLogEntity?,
    onNavigateToLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Last Injection Site",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (latestLog != null) {
                val dateFormat = SimpleDateFormat("MMM dd, yyyy - HH:mm", androidx.compose.ui.platform.LocalLocale.current.platformLocale).apply {
                    timeZone = TimeZone.getDefault()
                }
                val formattedDate = dateFormat.format(Date(latestLog.timestamp))

                Text(
                    text = "Site: " + latestLog.site.name.replace("_", " "),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Administered on: " + formattedDate,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Tip: Rotate your injection site to avoid lipohypertrophy and ensure optimal absorption.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
            } else {
                Text(
                    text = "No injection history recorded yet.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            OutlinedButton(
                onClick = onNavigateToLog,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("View Body Map & History")
            }
        }
    }
}

/**
 * "Day X of Y" interval progress bar with a LinearProgressIndicator.
 *
 * The day/total values are derived at runtime from the last-dose instant and the medication
 * schedule (see [DoseSchedule.intervalProgress]); nothing is stored. The caption says so
 * explicitly so the number is never mistaken for a clinical field.
 */
@Composable
fun IntervalProgressBar(
    progress: DoseSchedule.IntervalProgress,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Day ${progress.dayOfInterval} of ${progress.totalDays}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${(progress.fraction * 100).toInt()}% of interval",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
        )
        Text(
            text = "Derived from your last dose date and schedule — not a stored value.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Small unit for displaying a value with a label (used in countdown). */
@Composable
fun CountdownUnit(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
