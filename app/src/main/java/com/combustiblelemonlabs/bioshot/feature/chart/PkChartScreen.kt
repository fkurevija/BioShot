package com.combustiblelemonlabs.bioshot.feature.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.pk.PkCalculator
import com.combustiblelemonlabs.bioshot.core.pk.PkCurvePolicy
import com.combustiblelemonlabs.bioshot.ui.theme.BioShotTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PkChartScreen(
    medications: List<MedicationEntity>,
    injectionLogs: List<InjectionLogEntity>,
    drugs: List<DrugEntity> = emptyList(),
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Chart and PDF consume the same policy, so step count, dose fallback and
    // bioavailability cannot drift between the two views. Per-drug half-lives come
    // from the linked drug catalog; unlinked meds fall back to the policy default.
    val curvePoints = remember(injectionLogs, medications, drugs) {
        PkCurvePolicy.curve(injectionLogs, medications = medications, drugs = drugs)
    }

    // The curve aggregates dose events, each resolved through its own medication's linked
    // drug — the header counts the medications that actually contributed doses, not every
    // medication record (inactive meds and dose-less meds contribute nothing).
    val contributingMedications = remember(injectionLogs, medications) {
        medications.filter { med -> injectionLogs.any { it.medicationId == med.id } }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Pharmacokinetic (PK) Curve") },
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
            // Mandatory Disclaimer Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Disclaimer",
                        modifier = Modifier.size(32.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "ESTIMATE ONLY DISCLAIMER",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = PkCalculator.DISCLAIMER_TEXT,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Text(
                text = "Estimated Serum Concentration",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Modeled using a one-compartment pharmacokinetic model with first-order absorption and elimination. Linked medications use their catalog drug's specific half-life.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Chart Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        // The curve aggregates every logged dose (each dose resolved through
                        // its own medication's linked drug), so the label must not imply a
                        // single medication when several contributed.
                        text = when {
                            medications.isEmpty() -> "No medications recorded"
                            contributingMedications.size == 1 -> "Medication: ${contributingMedications.first().name}"
                            contributingMedications.size > 1 -> "Aggregate across ${contributingMedications.size} medications"
                            else -> "No doses logged yet"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (curvePoints.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Record injection history to generate PK curve.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val lineColor = MaterialTheme.colorScheme.primary
                        val fillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

                        val maxConc = (curvePoints.maxOfOrNull { it.concentration } ?: 1.0).coerceAtLeast(10.0)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val width = size.width
                                val height = size.height
                                val paddingBottom = 30f
                                val chartHeight = height - paddingBottom

                                // Subtle horizontal gridlines behind the curve so it reads
                                // as a proper chart rather than a floating line.
                                val gridDivisions = 4
                                for (i in 0..gridDivisions) {
                                    val y = chartHeight * i / gridDivisions
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(0f, y),
                                        end = Offset(width, y),
                                        strokeWidth = 1f
                                    )
                                }

                                val stepX = width / (curvePoints.size - 1).coerceAtLeast(1)

                                val path = Path()
                                val fillPath = Path()

                                fillPath.moveTo(0f, chartHeight)

                                curvePoints.forEachIndexed { index, point ->
                                    val x = index * stepX
                                    val y = chartHeight - ((point.concentration / maxConc).toFloat() * chartHeight)
                                    if (index == 0) {
                                        path.moveTo(x, y)
                                        fillPath.lineTo(x, y)
                                    } else {
                                        path.lineTo(x, y)
                                        fillPath.lineTo(x, y)
                                    }
                                }

                                fillPath.lineTo(width, chartHeight)
                                fillPath.close()

                                // Draw fill under curve
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(fillColor, Color.Transparent),
                                        startY = 0f,
                                        endY = chartHeight
                                    )
                                )

                                // Draw curve line
                                drawPath(
                                    path = path,
                                    color = lineColor,
                                    style = Stroke(width = 4f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "-30 Days",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "+30 Days",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }

            // PK Modeling explanation card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            text = "How BioShot PK Works",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "The curve aggregates all recorded dose events in your injection history. Each dose undergoes exponential absorption and elimination to model serum concentration trends over time. Use this to visualize accumulation and time-to-trough.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PkChartScreenPreview() {
    BioShotTheme {
        PkChartScreen(
            medications = listOf(
                MedicationEntity(
                    id = 1,
                    name = "Humira",
                    dosage = "40mg",
                    frequency = ScheduleType.BIWEEKLY,
                    deviceType = DeviceType.PEN
                )
            ),
            injectionLogs = listOf(
                InjectionLogEntity(
                    id = 1,
                    medicationId = 1,
                    timestamp = System.currentTimeMillis() - 86400000L * 14,
                    site = InjectionSite.ABDOMEN_LEFT,
                    dosageGiven = "40mg"
                )
            ),
            onNavigateToSettings = {}
        )
    }
}
