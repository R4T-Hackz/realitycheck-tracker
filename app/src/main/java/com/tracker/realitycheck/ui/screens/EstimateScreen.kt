package com.tracker.realitycheck.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.AppEstimate
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.ui.theme.CalmEmeraldDark
import com.tracker.realitycheck.ui.theme.CalmEmeraldLight
import com.tracker.realitycheck.ui.theme.LocalIsDarkTheme
import com.tracker.realitycheck.ui.theme.calmHairlineBorder
import com.tracker.realitycheck.ui.theme.categoryDisplayColor
import com.tracker.realitycheck.ui.theme.tabular

@Composable
fun EstimateScreen(
    estimate: UserEstimate,
    selectedSessionId: Long?,
    onSaveEstimate: (UserEstimate, lockAndOpenReport: Boolean) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight

    val categoryMinutes = remember(estimate.sessionId, estimate.updatedAtMs) {
        mutableStateMapOf<ActivityCategory, Int>().apply {
            ActivityCategory.entries.forEach { cat ->
                put(cat, estimate.categoryMinutes[cat] ?: 0)
            }
        }
    }
    var appEstimates by remember(estimate.sessionId, estimate.updatedAtMs) {
        mutableStateOf(estimate.appEstimates)
    }
    var note by remember(estimate.sessionId, estimate.updatedAtMs) {
        mutableStateOf(estimate.dailyIntentNote)
    }

    var newAppName by remember { mutableStateOf("") }
    var newAppMinutesText by remember { mutableStateOf("") }

    LaunchedEffect(estimate) {
        ActivityCategory.entries.forEach { cat ->
            categoryMinutes[cat] = estimate.categoryMinutes[cat] ?: 0
        }
        appEstimates = estimate.appEstimates
        note = estimate.dailyIntentNote
    }

    val totalMinutes = categoryMinutes.values.sum()

    fun buildCurrentEstimate(): UserEstimate = estimate.copy(
        categoryMinutes = categoryMinutes.filterValues { it > 0 }.toMap(),
        appEstimates = appEstimates,
        dailyIntentNote = note.trim()
    )

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    border = calmHairlineBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (selectedSessionId != null) {
                                    "Session #$selectedSessionId Estimate"
                                } else {
                                    "Day Estimate"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.semantics { heading() }
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = Formatters.formatDurationMinutes(totalMinutes.toDouble()),
                                    style = MaterialTheme.typography.titleSmall.tabular(),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = "Estimate how much screen time you expect (or think you spent) per category. No judgment — used strictly to compare perception vs. reality.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (estimate.lockedBeforeReport) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Locked",
                                    tint = emerald,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                                Text(
                                    "Blind estimate recorded",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = emerald
                                )
                            }
                        }
                    }
                }
            }

            items(ActivityCategory.entries) { category ->
                val mins = categoryMinutes[category] ?: 0
                CategoryEstimateRow(
                    category = category,
                    minutes = mins,
                    onChange = { next -> categoryMinutes[category] = next.coerceIn(0, 24 * 60) }
                )
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Optional: Specific App Estimates",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newAppName,
                                onValueChange = { newAppName = it },
                                label = { Text("App name") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = newAppMinutesText,
                                onValueChange = { newAppMinutesText = it.filter(Char::isDigit) },
                                label = { Text("Mins") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.8f)
                            )
                            IconButton(
                                onClick = {
                                    val parsedMins = newAppMinutesText.toIntOrNull() ?: 0
                                    if (newAppName.isNotBlank() && parsedMins > 0) {
                                        appEstimates = appEstimates + AppEstimate(
                                            appNameOrPackage = newAppName.trim(),
                                            estimatedMinutes = parsedMins
                                        )
                                        newAppName = ""
                                        newAppMinutesText = ""
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add app estimate")
                            }
                        }

                        appEstimates.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${item.appNameOrPackage} — ${Formatters.formatDurationMinutes(item.estimatedMinutes.toDouble())}",
                                    style = MaterialTheme.typography.bodyMedium.tabular()
                                )
                                IconButton(
                                    onClick = {
                                        appEstimates = appEstimates.filterIndexed { i, _ -> i != idx }
                                    },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove ${item.appNameOrPackage}")
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Brief reflection or day plan (optional)") },
                    placeholder = { Text("e.g., Focused ~4h on project, relaxed in the evening") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item { Spacer(Modifier.height(8.dp)) }
        }

        // Thumb-zone anchored Save / Lock dock
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSaveEstimate(buildCurrentEstimate(), false) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Save Draft")
                    }
                    Button(
                        onClick = { onSaveEstimate(buildCurrentEstimate(), true) },
                        modifier = Modifier
                            .weight(1.3f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            if (selectedSessionId != null) {
                                "Lock & Compare"
                            } else {
                                "Save Estimate"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryEstimateRow(
    category: ActivityCategory,
    minutes: Int,
    onChange: (Int) -> Unit
) {
    val dotColor = categoryDisplayColor(category)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = dotColor,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .width(8.dp)
                            .height(16.dp)
                    ) {}
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = category.displayName,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Text(
                    text = Formatters.formatDurationMinutes(minutes.toDouble()),
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    onClick = { onChange(0) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) { Text("0") }
                OutlinedButton(
                    onClick = { onChange(minutes - 15) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) { Text("-15m", style = MaterialTheme.typography.labelLarge.tabular()) }
                OutlinedButton(
                    onClick = { onChange(minutes + 15) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) { Text("+15m", style = MaterialTheme.typography.labelLarge.tabular()) }
                OutlinedButton(
                    onClick = { onChange(minutes + 60) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) { Text("+1h", style = MaterialTheme.typography.labelLarge.tabular()) }
            }
        }
    }
}
