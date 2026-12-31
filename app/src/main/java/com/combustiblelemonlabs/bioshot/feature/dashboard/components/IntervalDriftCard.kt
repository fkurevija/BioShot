package com.combustiblelemonlabs.bioshot.feature.dashboard.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLocale
import com.combustiblelemonlabs.bioshot.core.schedule.IntervalDriftAnalyzer

/**
 * Interval-drift insight card — surfaces the gap between actual between-dose intervals and the
 * prescribed schedule. Design guardrails honored here: drift is surfaced, never smoothed, and
 * explicitly labeled as derived. A *shortening* interval (the loss-of-response signal) is
 * flagged for care-team discussion; a lengthening one is shown neutrally.
 */
@Composable
fun IntervalDriftCard(
    drift: IntervalDriftAnalyzer.Result?,
    modifier: Modifier = Modifier
) {
    if (drift == null) return // AS_NEEDED schedule — no interval to track against
    // Observable locale read: Locale.getDefault() inside a composable trips the
    // NonObservableLocale lint error (and would not recompose on locale change).
    val locale = LocalLocale.current.platformLocale
    val (statusLabel, statusColor, statusDetail) = when (drift.status) {
        IntervalDriftAnalyzer.Status.INSUFFICIENT_DATA -> Triple(
            "Not enough data",
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Log at least two doses to see how your intervals are trending."
        )
        IntervalDriftAnalyzer.Status.ON_TRACK -> Triple(
            "On track",
            MaterialTheme.colorScheme.tertiary,
            "Your intervals match your prescribed schedule."
        )
        IntervalDriftAnalyzer.Status.RUNNING_LONG -> Triple(
            "Running long",
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Intervals are running longer than prescribed — worth noting; often seen with step-down."
        )
        IntervalDriftAnalyzer.Status.RUNNING_SHORT -> Triple(
            "Running short",
            MaterialTheme.colorScheme.error,
            "Intervals are shortening — this can signal changing response. Consider discussing it with your care team."
        )
    }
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
                    imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                    contentDescription = null,
                    tint = statusColor
                )
                Text(
                    text = "Interval Drift",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
            Text(
                text = statusDetail,
                style = MaterialTheme.typography.bodyMedium
            )

            if (drift.status != IntervalDriftAnalyzer.Status.INSUFFICIENT_DATA) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Average " +
                                String.format(locale, "%.1f", drift.averageIntervalDays) +
                                "d interval · prescribed " + drift.prescribedDays + "d · " +
                                signedDays(drift.averageDriftDays) + " drift",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Latest: " + drift.latestIntervalDays + "d (" +
                                signedDays(drift.latestDriftDays.toDouble()) + ") · " +
                                drift.completedIntervals +
                                if (drift.completedIntervals == 1) " interval tracked" else " intervals tracked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "Derived from your logged doses — not a stored value.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun signedDays(value: Double): String {
    val rounded = Math.round(value)
    val sign = if (rounded > 0) "+" else ""
    return "$sign${rounded}d"
}