package com.localvault.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.localvault.ai.data.model.AppSettings
import com.localvault.ai.data.model.BookmarkEntry
import com.localvault.ai.data.model.LlmBackend
import com.localvault.ai.data.model.LlmModelInfo
import com.localvault.ai.data.model.LlmRuntimeState
import com.localvault.ai.data.model.LlmStatus
import com.localvault.ai.data.model.ModelDownloadProgress
import com.localvault.ai.data.model.formatBytes
import com.localvault.ai.ui.components.TagPill

@Composable
fun ModelsSettingsScreen(
    settings: AppSettings,
    llmState: LlmRuntimeState,
    models: List<LlmModelInfo>,
    downloadProgress: ModelDownloadProgress?,
    bookmarks: List<BookmarkEntry>,
    onLoadModel: (LlmModelInfo, LlmBackend) -> Unit,
    onUnloadModel: () -> Unit,
    onDownloadModel: (LlmModelInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (LlmModelInfo) -> Unit,
    onImportModelClick: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Local LLM & Settings", style = MaterialTheme.typography.titleLarge)
        }

        // Privacy Banner
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "100% On-Device & Private",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Files, search indexes, and LiteRT-LM inference never leave your device. Network is only used if you tap Download on a model below.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Backend & Active Engine Status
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Memory, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("LiteRT-LM Runtime", style = MaterialTheme.typography.titleMedium)
                        }
                        val badgeLabel = when (llmState.status) {
                            LlmStatus.READY -> "Loaded"
                            LlmStatus.LOADING -> "Loading"
                            LlmStatus.ERROR -> "Error"
                            LlmStatus.UNLOADED -> "Standby"
                        }
                        TagPill(badgeLabel, tint = when (llmState.status) {
                            LlmStatus.READY -> MaterialTheme.colorScheme.tertiary
                            LlmStatus.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        })
                    }
                    if (!llmState.error.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            llmState.error,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Acceleration Backend", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LlmBackend.entries.forEach { b ->
                            FilterChip(
                                selected = settings.preferredBackend == b,
                                onClick = {
                                    onUpdateSettings { it.copy(preferredBackend = b) }
                                    val active = llmState.activeModel
                                    if (llmState.status == LlmStatus.READY && active != null) {
                                        onLoadModel(active, b)
                                    }
                                },
                                label = { Text(b.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onImportModelClick, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import local .litertlm / .task model")
                    }
                }
            }
        }

        // Model Catalog
        item {
            Text("On-Device Models", style = MaterialTheme.typography.titleMedium)
        }
        items(models, key = { it.id }) { model ->
            val isActive = llmState.activeModel?.id == model.id && llmState.status == LlmStatus.READY
            val isLoadingThis = llmState.activeModel?.id == model.id && llmState.status == LlmStatus.LOADING
            val activeDownload = downloadProgress?.takeIf { it.modelId == model.id }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(model.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${formatBytes(model.sizeBytes)} · ${model.quantization} · ${model.ramEstimate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isActive) {
                            TagPill("Active", tint = MaterialTheme.colorScheme.tertiary)
                        } else if (model.isInstalled) {
                            TagPill("Installed", tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        model.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (activeDownload != null && !activeDownload.isComplete) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { activeDownload.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeDownload.error ?: "${formatBytes(activeDownload.downloadedBytes)} / ${formatBytes(activeDownload.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (activeDownload.error != null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onCancelDownload) { Text("Cancel") }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            isActive -> {
                                OutlinedButton(onClick = onUnloadModel) {
                                    Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Unload")
                                }
                            }
                            isLoadingThis -> {
                                Button(onClick = {}, enabled = false) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Loading…")
                                }
                            }
                            model.isInstalled -> {
                                Button(onClick = { onLoadModel(model, settings.preferredBackend) }) {
                                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Load Model")
                                }
                                IconButton(onClick = { onDeleteModel(model) }) {
                                    Icon(Icons.Rounded.DeleteOutline, "Delete model", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { onDownloadModel(model) },
                                    enabled = activeDownload == null || activeDownload.error != null
                                ) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (activeDownload?.error != null) "Retry Download" else "Download")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Generation Parameters
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Generation Tuning", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    SliderSetting(
                        label = "Temperature",
                        valueLabel = "%.2f".format(settings.temperature),
                        value = settings.temperature,
                        range = 0.0f..1.2f,
                        onChange = { v -> onUpdateSettings { it.copy(temperature = v) } }
                    )
                    SliderSetting(
                        label = "Top-P",
                        valueLabel = "%.2f".format(settings.topP),
                        value = settings.topP,
                        range = 0.2f..1.0f,
                        onChange = { v -> onUpdateSettings { it.copy(topP = v) } }
                    )
                    SliderSetting(
                        label = "Top-K",
                        valueLabel = settings.topK.toString(),
                        value = settings.topK.toFloat(),
                        range = 5f..60f,
                        onChange = { v -> onUpdateSettings { it.copy(topK = v.toInt()) } }
                    )
                    SliderSetting(
                        label = "RAG Context Budget",
                        valueLabel = "${settings.maxContextChars} chars",
                        value = settings.maxContextChars.toFloat(),
                        range = 1500f..10000f,
                        onChange = { v -> onUpdateSettings { it.copy(maxContextChars = (v / 500).toInt() * 500) } }
                    )
                }
            }
        }

        // File Manager Preferences
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("File Manager Preferences", style = MaterialTheme.typography.titleMedium)
                    SwitchRow(
                        title = "Show hidden files (dotfiles)",
                        checked = settings.showHiddenFiles,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(showHiddenFiles = checked) } }
                    )
                    SwitchRow(
                        title = "Auto-index Vault on launch",
                        checked = settings.autoIndexOnOpen,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(autoIndexOnOpen = checked) } }
                    )
                    Text("Appearance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.darkThemeOverride == null,
                            onClick = { onUpdateSettings { it.copy(darkThemeOverride = null) } },
                            label = { Text("System") }
                        )
                        FilterChip(
                            selected = settings.darkThemeOverride == true,
                            onClick = { onUpdateSettings { it.copy(darkThemeOverride = true) } },
                            label = { Text("Dark") }
                        )
                        FilterChip(
                            selected = settings.darkThemeOverride == false,
                            onClick = { onUpdateSettings { it.copy(darkThemeOverride = false) } },
                            label = { Text("Light") }
                        )
                    }
                }
            }
        }

        // Bookmarks Manager
        if (bookmarks.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Pinned Bookmarks", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        bookmarks.forEach { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(bm.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(bm.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onRemoveBookmark(bm.path) }) {
                                    Icon(Icons.Rounded.BookmarkRemove, "Remove bookmark")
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
private fun SliderSetting(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
