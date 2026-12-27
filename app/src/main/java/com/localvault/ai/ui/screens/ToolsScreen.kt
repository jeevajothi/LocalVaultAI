package com.localvault.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localvault.ai.data.model.FileEntry
import com.localvault.ai.data.model.TrashEntry
import com.localvault.ai.data.model.formatBytes
import com.localvault.ai.data.model.formatTimestamp
import com.localvault.ai.ui.ToolsUiState
import com.localvault.ai.ui.components.EmptyStateView
import com.localvault.ai.ui.components.FileIconBadge
import com.localvault.ai.ui.components.StorageCategoryBar
import com.localvault.ai.ui.components.TagPill
import com.localvault.ai.ui.theme.categoryColor

@Composable
fun ToolsScreen(
    state: ToolsUiState,
    onAnalyzeStorage: () -> Unit,
    onScanDuplicates: () -> Unit,
    onTrashDuplicates: (List<String>) -> Unit,
    onRestoreTrash: (TrashEntry) -> Unit,
    onDeleteTrashForever: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    onRunIndex: () -> Unit,
    onClearIndex: () -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Storage", "Duplicates", "Trash", "AI Index")

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "Storage & AI Tools",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
                TabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(title, maxLines = 1) }
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> StorageAnalyzerTab(state, onAnalyzeStorage, onOpenFile)
            1 -> DuplicatesTab(state, onScanDuplicates, onTrashDuplicates, onOpenFile)
            2 -> TrashTab(state, onRestoreTrash, onDeleteTrashForever, onEmptyTrash)
            3 -> SearchIndexTab(state, onRunIndex, onClearIndex)
        }
    }
}

@Composable
private fun StorageAnalyzerTab(
    state: ToolsUiState,
    onRefresh: () -> Unit,
    onOpenFile: (FileEntry) -> Unit
) {
    val breakdown = state.storageBreakdown
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Storage Overview", style = MaterialTheme.typography.titleMedium)
                            if (breakdown != null) {
                                Text(
                                    "${formatBytes(breakdown.freeBytes)} free of ${formatBytes(breakdown.totalBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = onRefresh, enabled = !state.isAnalyzingStorage) {
                            if (state.isAnalyzingStorage) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
                            }
                        }
                    }

                    if (breakdown != null && breakdown.byCategory.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        StorageCategoryBar(
                            stats = breakdown.byCategory,
                            totalBytes = breakdown.scannedBytes
                        )
                        Spacer(Modifier.height(14.dp))
                        breakdown.byCategory.forEach { stat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(categoryColor(stat.category))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stat.category.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${stat.fileCount} files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Text(
                                    formatBytes(stat.totalBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else if (!state.isAnalyzingStorage) {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRefresh) {
                            Icon(Icons.Rounded.PieChart, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Analyze Storage")
                        }
                    }
                }
            }
        }

        if (breakdown != null && breakdown.largestFiles.isNotEmpty()) {
            item {
                Text("Largest Files", style = MaterialTheme.typography.titleMedium)
            }
            items(breakdown.largestFiles.take(10), key = { it.path }) { file ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFile(file) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileIconBadge(file, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(file.parentPath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(file.formattedSize, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicatesTab(
    state: ToolsUiState,
    onScan: () -> Unit,
    onTrashDuplicates: (List<String>) -> Unit,
    onOpenFile: (FileEntry) -> Unit
) {
    val totalWasted = state.duplicateGroups.sumOf { it.totalWastedBytes }
    val allExtraCopies = state.duplicateGroups.flatMap { it.files.drop(1) }.map { it.path }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Exact SHA-256 Duplicate Finder", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Uses 3-phase verification: exact size → 64 KB hash → full SHA-256 so unique files are never falsely flagged.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onScan, enabled = !state.isScanningDuplicates) {
                            if (state.isScanningDuplicates) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.FileCopy, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isScanningDuplicates) "Scanning…" else "Scan Now")
                        }
                        if (allExtraCopies.isNotEmpty()) {
                            OutlinedButton(onClick = { onTrashDuplicates(allExtraCopies) }) {
                                Text("Trash ${allExtraCopies.size} (${formatBytes(totalWasted)})")
                            }
                        }
                    }
                }
            }
        }

        if (state.duplicateGroups.isEmpty() && !state.isScanningDuplicates) {
            item {
                EmptyStateView(
                    icon = Icons.Rounded.FileCopy,
                    title = "No duplicate groups loaded",
                    subtitle = "Tap Scan Now to detect identical files and safely reclaim storage."
                )
            }
        }

        items(state.duplicateGroups, key = { it.hash }) { group ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${group.files.size} identical copies · ${formatBytes(group.sizeBytes)} each",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TagPill("${formatBytes(group.totalWastedBytes)} extra", tint = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(8.dp))
                    group.files.forEachIndexed { idx, file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenFile(file) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileIconBadge(file, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.parentPath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (idx == 0) {
                                TagPill("Newest", tint = MaterialTheme.colorScheme.tertiary)
                            } else {
                                IconButton(onClick = { onTrashDuplicates(listOf(file.path)) }) {
                                    Icon(Icons.Rounded.DeleteOutline, "Trash copy", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashTab(
    state: ToolsUiState,
    onRestore: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (state.trashItems.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${state.trashItems.size} item(s) in Recycle Bin",
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(onClick = onEmptyTrash) {
                        Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            items(state.trashItems, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${formatBytes(item.sizeBytes)} · Deleted ${formatTimestamp(item.deletedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onRestore(item) }) {
                            Icon(Icons.Rounded.RestoreFromTrash, "Restore", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onDeleteForever(item) }) {
                            Icon(Icons.Rounded.DeleteForever, "Delete forever", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        } else {
            item {
                EmptyStateView(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Recycle Bin is empty",
                    subtitle = "Files you delete are held safely here until you restore them or empty Trash."
                )
            }
        }
    }
}

@Composable
private fun SearchIndexTab(
    state: ToolsUiState,
    onRunIndex: () -> Unit,
    onClearIndex: () -> Unit
) {
    val stats = state.indexStats
    val progress = state.indexingProgress

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Local SQLite FTS4 Search Index", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Extracts text offline from Markdown, TXT, CSV, code, DOCX, EPUB, ODT, and basic PDFs for instant RAG grounding.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatMini("Documents", stats.documentCount.toString())
                        StatMini("Text Indexed", "${stats.totalCharsIndexed / 1000}k chars")
                        StatMini("Auto-Tagged", stats.taggedCount.toString())
                    }
                    if (progress.isIndexing) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = {
                                if (progress.total > 0) progress.current.toFloat() / progress.total else 0f
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Indexing ${progress.current}/${progress.total}: ${progress.currentFile}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRunIndex, enabled = !progress.isIndexing) {
                            Icon(Icons.Rounded.Search, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (progress.isIndexing) "Indexing…" else "Index Now")
                        }
                        OutlinedButton(onClick = onClearIndex, enabled = !progress.isIndexing) {
                            Text("Clear Index")
                        }
                    }
                }
            }
        }

        if (state.indexedDocs.isNotEmpty()) {
            item { Text("Indexed Documents", style = MaterialTheme.typography.titleMedium) }
            items(state.indexedDocs, key = { it.path }) { doc ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (doc.summary.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                doc.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (doc.tags.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                doc.tags.take(4).forEach { TagPill(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
