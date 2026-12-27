package com.localvault.ai.data.model

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileCategory(val label: String) {
    ALL("All"),
    DOCUMENTS("Docs"),
    IMAGES("Images"),
    VIDEO("Video"),
    AUDIO("Audio"),
    CODE("Code"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    OTHER("Other")
}

enum class SortOption(val label: String) {
    NAME("Name"),
    DATE("Modified"),
    SIZE("Size"),
    TYPE("Type")
}

enum class SortOrder { ASC, DESC }

enum class ViewMode { LIST, GRID }

enum class ConflictPolicy(val label: String) {
    KEEP_BOTH("Keep Both"),
    REPLACE("Replace"),
    SKIP("Skip")
}

data class FileEntry(
    val path: String,
    val name: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean,
    val isHidden: Boolean,
    val category: FileCategory,
    val mimeType: String,
    val parentPath: String,
    val childCount: Int = 0,
    val canRead: Boolean = true,
    val canWrite: Boolean = true,
    val aiTags: List<String> = emptyList(),
    val aiSummary: String? = null
) {
    val formattedSize: String
        get() = if (isDirectory) {
            if (childCount == 1) "1 item" else "$childCount items"
        } else {
            formatBytes(sizeBytes)
        }

    val formattedDate: String
        get() = formatTimestamp(lastModified)
}

data class BookmarkEntry(
    val id: Long = 0,
    val name: String,
    val path: String,
    val iconKey: String = "folder"
)

data class ZipItemEntry(
    val name: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean
)

data class FileProperties(
    val entry: FileEntry,
    val sha256: String?,
    val permissions: String,
    val absolutePath: String,
    val folderFileCount: Int = 0,
    val folderTotalBytes: Long = 0
)

data class DuplicateGroup(
    val hash: String,
    val sizeBytes: Long,
    val files: List<FileEntry>
) {
    val totalWastedBytes: Long
        get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class StorageCategoryStat(
    val category: FileCategory,
    val fileCount: Int,
    val totalBytes: Long
)

data class StorageBreakdown(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val scannedBytes: Long,
    val scannedFileCount: Int,
    val byCategory: List<StorageCategoryStat>,
    val largestFiles: List<FileEntry>,
    val staleFiles: List<FileEntry>
)

data class TrashEntry(
    val id: String,
    val name: String,
    val originalPath: String,
    val trashPath: String,
    val sizeBytes: Long,
    val deletedAt: Long,
    val isDirectory: Boolean
)

data class SearchResult(
    val entry: FileEntry,
    val snippet: String,
    val score: Double,
    val matchedBy: String
)

data class IndexedDocSummary(
    val path: String,
    val name: String,
    val extension: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val charCount: Int,
    val keywords: List<String>,
    val summary: String,
    val tags: List<String>
)

data class IndexStats(
    val documentCount: Int = 0,
    val totalCharsIndexed: Long = 0,
    val taggedCount: Int = 0,
    val lastIndexedAt: Long = 0
)

enum class LlmBackend(val label: String) {
    CPU("CPU"),
    GPU("GPU (OpenCL)")
}

enum class LlmStatus {
    UNLOADED,
    LOADING,
    READY,
    ERROR
}

data class LlmModelInfo(
    val id: String,
    val displayName: String,
    val filename: String,
    val sizeBytes: Long,
    val quantization: String,
    val ramEstimate: String,
    val description: String,
    val downloadUrl: String,
    val isInstalled: Boolean = false,
    val localPath: String? = null
)

data class ModelDownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val isComplete: Boolean = false,
    val error: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class LlmRuntimeState(
    val status: LlmStatus = LlmStatus.UNLOADED,
    val activeModel: LlmModelInfo? = null,
    val backend: LlmBackend = LlmBackend.CPU,
    val isGenerating: Boolean = false,
    val error: String? = null,
    val loadedPath: String? = null
)

enum class MessageRole { USER, ASSISTANT, SYSTEM }

enum class ActionType(val label: String) {
    CREATE_FOLDER("Create Folder"),
    RENAME("Rename"),
    MOVE("Move Files"),
    TRASH("Move to Trash"),
    TAG("Tag Files"),
    ORGANIZE_BY_TYPE("Organize by Type")
}

data class ProposedAction(
    val id: String,
    val type: ActionType,
    val title: String,
    val description: String,
    val sourcePaths: List<String>,
    val targetPath: String? = null,
    val newName: String? = null,
    val tags: List<String> = emptyList(),
    val isApplied: Boolean = false,
    val isDismissed: Boolean = false
)

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val referencedFiles: List<FileEntry> = emptyList(),
    val proposedActions: List<ProposedAction> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val engineLabel: String = "Local RAG"
)

data class AppSettings(
    val showHiddenFiles: Boolean = false,
    val defaultViewMode: ViewMode = ViewMode.LIST,
    val defaultSortOption: SortOption = SortOption.NAME,
    val defaultSortOrder: SortOrder = SortOrder.ASC,
    val preferredBackend: LlmBackend = LlmBackend.CPU,
    val temperature: Float = 0.6f,
    val topP: Float = 0.9f,
    val topK: Int = 20,
    val maxContextChars: Int = 4500,
    val autoIndexOnOpen: Boolean = true,
    val darkThemeOverride: Boolean? = null
)

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    val df = if (value >= 100 || unitIndex == 0) DecimalFormat("0") else DecimalFormat("0.#")
    return "${df.format(value)} ${units[unitIndex]}"
}

fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return "Unknown"
    val formatter = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
    return formatter.format(Date(millis))
}
