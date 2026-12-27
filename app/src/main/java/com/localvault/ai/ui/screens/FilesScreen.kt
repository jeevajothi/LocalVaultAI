package com.localvault.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localvault.ai.data.model.FileCategory
import com.localvault.ai.data.model.FileEntry
import com.localvault.ai.data.model.SortOption
import com.localvault.ai.data.model.SortOrder
import com.localvault.ai.data.model.ViewMode
import com.localvault.ai.ui.FilesUiState
import com.localvault.ai.ui.components.EmptyStateView
import com.localvault.ai.ui.components.FileIconBadge
import com.localvault.ai.ui.components.TagPill
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    state: FilesUiState,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onOpenSampleVault: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleContentSearch: (Boolean) -> Unit,
    onCategorySelect: (FileCategory) -> Unit,
    onToggleViewMode: () -> Unit,
    onSortSelect: (SortOption) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onOpenEntry: (FileEntry) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onStageClipboard: (List<String>, Boolean) -> Unit,
    onPaste: () -> Unit,
    onClearClipboard: () -> Unit,
    onTrashSelected: () -> Unit,
    onCompressSelected: (String) -> Unit,
    onOrganizeFolder: () -> Unit,
    onToggleBookmark: () -> Unit,
    onAskAiWithSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSearchBar by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf<FileEntry?>(null) }
    var showZipDialog by remember { mutableStateOf(false) }

    val isBookmarked = state.bookmarks.any { it.path == state.currentPath }
    val inSelectionMode = state.selectedPaths.isNotEmpty()

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Top bar or contextual selection bar
            if (inSelectionMode) {
                SelectionActionBar(
                    count = state.selectedPaths.size,
                    onClear = onClearSelection,
                    onSelectAll = onSelectAll,
                    onCopy = { onStageClipboard(state.selectedPaths.toList(), false) },
                    onCut = { onStageClipboard(state.selectedPaths.toList(), true) },
                    onZip = { showZipDialog = true },
                    onRename = {
                        val first = state.entries.firstOrNull { it.path in state.selectedPaths }
                        if (first != null && state.selectedPaths.size == 1) showRenameDialog = first
                    },
                    onAskAi = onAskAiWithSelected,
                    onTrash = onTrashSelected
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "LocalVault AI",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (state.hasFullStorageAccess) "Full Storage · Offline" else "Vault Sandbox · Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showSearchBar = !showSearchBar }) {
                        Icon(
                            if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search"
                        )
                    }
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "Bookmark folder",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onToggleViewMode) {
                        Icon(
                            if (state.viewMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.Rounded.ViewList,
                            contentDescription = "Switch layout"
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOption.entries.forEach { opt ->
                                val arrow = if (state.sortOption == opt) {
                                    if (state.sortOrder == SortOrder.ASC) " ↑" else " ↓"
                                } else ""
                                DropdownMenuItem(
                                    text = { Text("${opt.label}$arrow") },
                                    onClick = {
                                        onSortSelect(opt)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Search Bar (Filename OR Full-Text FTS4 Content Search!)
            AnimatedVisibility(visible = showSearchBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                if (state.isContentSearchMode) "Search inside PDF, DOCX, notes & code…"
                                else "Filter files in this folder…"
                            )
                        },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !state.isContentSearchMode,
                            onClick = { onToggleContentSearch(false) },
                            label = { Text("Folder Filter") }
                        )
                        FilterChip(
                            selected = state.isContentSearchMode,
                            onClick = { onToggleContentSearch(true) },
                            label = { Text("Deep AI Content Search") },
                            leadingIcon = {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            // Clipboard banner when Copy/Cut is active
            AnimatedVisibility(visible = state.clipboard != null) {
                val clip = state.clipboard
                if (clip != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (clip.isMove) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${if (clip.isMove) "Moving" else "Copying"} ${clip.paths.size} item(s)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearClipboard) { Text("Cancel") }
                            Button(onClick = onPaste, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Paste")
                            }
                        }
                    }
                }
            }

            // Storage permission prompt banner
            if (!state.hasFullStorageAccess) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Enable All Files Access", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "Browse Downloads, Documents & media directly — or explore the sample Vault right now.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = onRequestStoragePermission) { Text("Grant") }
                    }
                }
            }

            // Quick access strip (Internal, Downloads, Vault, Bookmarks...)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.quickLocations) { (label, path) ->
                    val selected = state.currentPath == path
                    FilterChip(
                        selected = selected,
                        onClick = { onNavigate(path) },
                        label = { Text(label) }
                    )
                }
                items(state.bookmarks) { bm ->
                    FilterChip(
                        selected = state.currentPath == bm.path,
                        onClick = { onNavigate(bm.path) },
                        label = { Text(bm.name) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    )
                }
            }

            // Path breadcrumb bar
            BreadcrumbBar(
                currentPath = state.currentPath,
                onNavigate = onNavigate
            )

            // Category chips
            if (!state.isContentSearchMode) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(FileCategory.entries) { cat ->
                        FilterChip(
                            selected = state.categoryFilter == cat,
                            onClick = { onCategorySelect(cat) },
                            label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Main content list / grid / deep search results
            if (state.isContentSearchMode && state.searchQuery.isNotBlank()) {
                if (state.contentSearchResults.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Search,
                        title = "No indexed content matches",
                        subtitle = "Try broader terms or run Tools → Search Index to scan more documents."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(state.contentSearchResults, key = { it.entry.path }) { hit ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenEntry(hit.entry) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    FileIconBadge(hit.entry, size = 40.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = hit.entry.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            TagPill(hit.matchedBy, tint = MaterialTheme.colorScheme.primary)
                                        }
                                        if (hit.snippet.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = hit.snippet,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (state.entries.isEmpty() && !state.isLoading) {
                EmptyStateView(
                    icon = Icons.Rounded.FolderOff,
                    title = "This folder is empty",
                    subtitle = "Create a file or folder, or load the sample Vault documents to try local AI search.",
                    action = {
                        OutlinedButton(onClick = onOpenSampleVault) {
                            Text("Open Sample Vault")
                        }
                    }
                )
            } else if (state.viewMode == ViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(state.entries, key = { it.path }) { entry ->
                        val isSelected = entry.path in state.selectedPaths
                        FileListRow(
                            entry = entry,
                            isSelected = isSelected,
                            onClick = {
                                if (inSelectionMode) onToggleSelection(entry.path) else onOpenEntry(entry)
                            },
                            onLongClick = { onToggleSelection(entry.path) }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(state.entries, key = { it.path }) { entry ->
                        val isSelected = entry.path in state.selectedPaths
                        FileGridCard(
                            entry = entry,
                            isSelected = isSelected,
                            onClick = {
                                if (inSelectionMode) onToggleSelection(entry.path) else onOpenEntry(entry)
                            },
                            onLongClick = { onToggleSelection(entry.path) }
                        )
                    }
                }
            }
        }

        // Floating Action Button Menu
        if (!inSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                FloatingActionButton(
                    onClick = { showFabMenu = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create or organize")
                }
                DropdownMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("New Folder") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                        onClick = { showFabMenu = false; showNewFolderDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("New Text / Markdown File") },
                        leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                        onClick = { showFabMenu = false; showNewFileDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Auto-Organize Folder by Type") },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                        onClick = { showFabMenu = false; onOrganizeFolder() }
                    )
                }
            }
        }
    }

    // Dialogs
    if (showNewFolderDialog) {
        TextPromptDialog(
            title = "Create Folder",
            placeholder = "Folder name",
            confirmLabel = "Create",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = {
                onCreateFolder(it)
                showNewFolderDialog = false
            }
        )
    }
    if (showNewFileDialog) {
        TextPromptDialog(
            title = "Create File",
            initialValue = "note.md",
            placeholder = "filename.md / .txt / .json",
            confirmLabel = "Create",
            onDismiss = { showNewFileDialog = false },
            onConfirm = {
                onCreateFile(it)
                showNewFileDialog = false
            }
        )
    }
    showRenameDialog?.let { target ->
        TextPromptDialog(
            title = "Rename",
            initialValue = target.name,
            placeholder = "New name",
            confirmLabel = "Rename",
            onDismiss = { showRenameDialog = null },
            onConfirm = { newName ->
                onRename(target.path, newName)
                showRenameDialog = null
            }
        )
    }
    if (showZipDialog) {
        TextPromptDialog(
            title = "Compress to ZIP",
            initialValue = "archive.zip",
            placeholder = "archive.zip",
            confirmLabel = "Compress",
            onDismiss = { showZipDialog = false },
            onConfirm = { name ->
                onCompressSelected(name)
                showZipDialog = false
            }
        )
    }
}

@Composable
private fun SelectionActionBar(
    count: Int,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onZip: () -> Unit,
    onRename: () -> Unit,
    onAskAi: () -> Unit,
    onTrash: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
            }
            Text(
                "$count",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 6.dp)
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSelectAll) { Icon(Icons.Rounded.SelectAll, "Select all") }
            if (count == 1) {
                IconButton(onClick = onRename) { Icon(Icons.Rounded.DriveFileRenameOutline, "Rename") }
            }
            IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, "Copy") }
            IconButton(onClick = onCut) { Icon(Icons.Rounded.ContentCut, "Move") }
            IconButton(onClick = onZip) { Icon(Icons.Rounded.FolderZip, "Compress") }
            IconButton(onClick = onAskAi) { Icon(Icons.Rounded.AutoAwesome, "Ask AI") }
            IconButton(onClick = onTrash) {
                Icon(Icons.Rounded.DeleteOutline, "Trash", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    currentPath: String,
    onNavigate: (String) -> Unit
) {
    val segments = remember(currentPath) {
        val parts = currentPath.split(File.separator).filter { it.isNotEmpty() }
        val built = mutableListOf<Pair<String, String>>()
        val acc = StringBuilder()
        for (part in parts) {
            acc.append(File.separator).append(part)
            built.add(part to acc.toString())
        }
        built.takeLast(4)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (label, path) ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onNavigate(path) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            if (idx < segments.lastIndex) {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    entry: FileEntry,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    else MaterialTheme.colorScheme.surface
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            FileIconBadge(entry, size = 44.dp)
            if (isSelected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(9.dp))
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${entry.formattedSize} · ${entry.formattedDate}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (entry.aiTags.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    entry.aiTags.take(3).forEach { TagPill(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    entry: FileEntry,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    else MaterialTheme.colorScheme.surface
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            FileIconBadge(entry, size = 48.dp)
            if (isSelected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = entry.formattedSize,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TextPromptDialog(
    title: String,
    initialValue: String = "",
    placeholder: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
