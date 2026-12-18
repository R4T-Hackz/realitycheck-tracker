package com.tracker.realitycheck.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.ui.theme.categoryDisplayColor
import com.tracker.realitycheck.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivityLogScreen(
    entries: List<ActivityLogEntry>,
    wasAutoCleaned: Boolean,
    onOverrideCategory: (packageName: String, ActivityCategory) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var inspectedEntry by remember { mutableStateOf<ActivityLogEntry?>(null) }

    val filtered = remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            entries
        } else {
            entries.filter {
                it.appLabel.lowercase().contains(q) ||
                    it.packageName.lowercase().contains(q) ||
                    it.windowTitle.lowercase().contains(q) ||
                    it.contextSnippet.lowercase().contains(q) ||
                    it.category.displayName.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
            placeholder = { Text("Filter logs by app, window, or topic…") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "${filtered.size} deduplicated change logs · Documents/RealityCheck",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (wasAutoCleaned && searchQuery.isBlank()) {
                        "Raw activity logs for this completed session were automatically cleaned after your 24h report was saved to minimize local storage. Open the Report tab to inspect your saved summary."
                    } else {
                        "No activity log entries recorded yet for this session."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { entry ->
                    ActivityLogCard(
                        entry = entry,
                        onInspect = { if (entry.isScreenOn) inspectedEntry = entry }
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    inspectedEntry?.let { entry ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedEntry = null },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "Drag handle" },
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle()
                }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    entry.appLabel,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "${entry.packageName} · ${entry.contextSource.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Duration: ${Formatters.formatDurationMinutes(entry.intervalMs / 60_000.0)} (${entry.mergedCount} x 5s checks)",
                    style = MaterialTheme.typography.bodyMedium.tabular()
                )
                if (entry.windowTitle.isNotBlank()) {
                    Text("Window: ${entry.windowTitle}", style = MaterialTheme.typography.bodySmall)
                }
                if (entry.contextSnippet.isNotBlank()) {
                    Text("Context: ${entry.contextSnippet}", style = MaterialTheme.typography.bodySmall)
                }

                Text(
                    "Reassign category",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ActivityCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = cat == entry.category,
                            onClick = {
                                onOverrideCategory(entry.packageName, cat)
                                inspectedEntry = null
                            },
                            label = { Text(cat.shortLabel) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ActivityLogCard(
    entry: ActivityLogEntry,
    onInspect: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val catColor = categoryDisplayColor(entry.category)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(
                enabled = entry.isScreenOn,
                onClickLabel = "Inspect or recategorize ${entry.appLabel}",
                onClick = onInspect
            )
            .semantics {
                if (entry.isScreenOn) {
                    customActions = listOf(
                        CustomAccessibilityAction("Change app category") {
                            onInspect()
                            true
                        }
                    )
                }
            }
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${timeFmt.format(Date(entry.timestampMs))} · ${Formatters.formatDurationMinutes(entry.intervalMs / 60_000.0)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = catColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = entry.category.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = catColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "${entry.mergedCount} checks · ${entry.contextSource.label}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val contextLine = listOf(entry.windowTitle, entry.contextSnippet)
                .filter { it.isNotBlank() }
                .joinToString(" — ")
            if (contextLine.isNotBlank()) {
                Text(
                    text = contextLine,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
