package com.localvault.ai.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localvault.ai.LocalVaultApp
import com.localvault.ai.data.llm.ActionParser
import com.localvault.ai.data.model.ActionType
import com.localvault.ai.data.model.AppSettings
import com.localvault.ai.data.model.BookmarkEntry
import com.localvault.ai.data.model.ChatMessage
import com.localvault.ai.data.model.ConflictPolicy
import com.localvault.ai.data.model.DuplicateGroup
import com.localvault.ai.data.model.FileCategory
import com.localvault.ai.data.model.FileEntry
import com.localvault.ai.data.model.FileProperties
import com.localvault.ai.data.model.IndexStats
import com.localvault.ai.data.model.IndexedDocSummary
import com.localvault.ai.data.model.LlmBackend
import com.localvault.ai.data.model.LlmModelInfo
import com.localvault.ai.data.model.LlmRuntimeState
import com.localvault.ai.data.model.LlmStatus
import com.localvault.ai.data.model.MessageRole
import com.localvault.ai.data.model.ModelDownloadProgress
import com.localvault.ai.data.model.ProposedAction
import com.localvault.ai.data.model.SearchResult
import com.localvault.ai.data.model.SortOption
import com.localvault.ai.data.model.SortOrder
import com.localvault.ai.data.model.StorageBreakdown
import com.localvault.ai.data.model.TrashEntry
import com.localvault.ai.data.model.ViewMode
import com.localvault.ai.data.model.ZipItemEntry
import com.localvault.ai.data.storage.FileClassifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class NavTab(val label: String) {
    FILES("Files"),
    ASSISTANT("AI"),
    TOOLS("Tools"),
    SETTINGS("Settings")
}

data class ClipboardState(
    val paths: List<String>,
    val isMove: Boolean
)

data class IndexingProgress(
    val isIndexing: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val currentFile: String = ""
)

data class FileDetailState(
    val entry: FileEntry,
    val textContent: String? = null,
    val isLoading: Boolean = false,
    val zipEntries: List<ZipItemEntry> = emptyList(),
    val properties: FileProperties? = null,
    val isDirty: Boolean = false
)

data class FilesUiState(
    val currentPath: String = "",
    val entries: List<FileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val categoryFilter: FileCategory = FileCategory.ALL,
    val searchQuery: String = "",
    val isContentSearchMode: Boolean = false,
    val contentSearchResults: List<SearchResult> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOption: SortOption = SortOption.NAME,
    val sortOrder: SortOrder = SortOrder.ASC,
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: ClipboardState? = null,
    val quickLocations: List<Pair<String, String>> = emptyList(),
    val bookmarks: List<BookmarkEntry> = emptyList(),
    val hasFullStorageAccess: Boolean = false,
    val activeDetail: FileDetailState? = null
)

data class ToolsUiState(
    val storageBreakdown: StorageBreakdown? = null,
    val isAnalyzingStorage: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val isScanningDuplicates: Boolean = false,
    val trashItems: List<TrashEntry> = emptyList(),
    val indexStats: IndexStats = IndexStats(),
    val indexedDocs: List<IndexedDocSummary> = emptyList(),
    val indexingProgress: IndexingProgress = IndexingProgress()
)

data class AssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val attachedFiles: List<FileEntry> = emptyList(),
    val isProcessing: Boolean = false
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val vaultApp = app as LocalVaultApp
    private val fileRepo = vaultApp.fileRepository
    private val searchDb = vaultApp.searchDatabase
    private val prefsStore = vaultApp.preferencesStore
    private val llmManager = vaultApp.llmManager
    private val offlineRouter = vaultApp.offlineRouter

    val settings: StateFlow<AppSettings> = prefsStore.settings
    val llmState: StateFlow<LlmRuntimeState> = llmManager.runtimeState
    val models: StateFlow<List<LlmModelInfo>> = llmManager.models
    val downloadProgress: StateFlow<ModelDownloadProgress?> = llmManager.downloadProgress

    private val _activeTab = MutableStateFlow(NavTab.FILES)
    val activeTab: StateFlow<NavTab> = _activeTab.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _filesState = MutableStateFlow(FilesUiState())
    val filesState: StateFlow<FilesUiState> = _filesState.asStateFlow()

    private val _toolsState = MutableStateFlow(ToolsUiState())
    val toolsState: StateFlow<ToolsUiState> = _toolsState.asStateFlow()

    private val _assistantState = MutableStateFlow(AssistantUiState())
    val assistantState: StateFlow<AssistantUiState> = _assistantState.asStateFlow()

    private var searchJob: Job? = null

    init {
        val currentPrefs = prefsStore.settings.value
        _filesState.update {
            it.copy(
                viewMode = currentPrefs.defaultViewMode,
                sortOption = currentPrefs.defaultSortOption,
                sortOrder = currentPrefs.defaultSortOrder
            )
        }
        bootstrap()
    }

    private fun bootstrap() {
        viewModelScope.launch {
            fileRepo.seedSampleWorkspaceIfEmpty()
            val hasAccess = fileRepo.hasFullStorageAccess()
            val initialDir = fileRepo.getDefaultRootDirectory()
            val quick = fileRepo.getQuickAccessLocations().map { it.first to it.second.absolutePath }
            val bookmarks = searchDb.getBookmarks()
            val history = searchDb.loadChatHistory()
            val initialMessages = if (history.isNotEmpty()) {
                history
            } else {
                listOf(
                    ChatMessage(
                        id = "welcome",
                        role = MessageRole.ASSISTANT,
                        text = "Welcome to **LocalVault AI** — your 100% offline file assistant.\n\n" +
                            "Ask questions about your documents, request summaries, find exact duplicates, or organize folders. " +
                            "Works instantly with local BM25 RAG search, and upgrades to full generative streaming when you load a `.litertlm` model in **Settings**.",
                        engineLabel = "Ready"
                    )
                )
            }
            _assistantState.update { it.copy(messages = initialMessages) }
            _filesState.update {
                it.copy(
                    currentPath = initialDir.absolutePath,
                    hasFullStorageAccess = hasAccess,
                    quickLocations = quick,
                    bookmarks = bookmarks
                )
            }
            refreshDirectory()
            refreshTrash()
            refreshIndexStats()
            if (prefsStore.settings.value.autoIndexOnOpen) {
                runIndexScan(fileRepo.workspaceRoot)
            }
        }
    }

    fun selectTab(tab: NavTab) {
        _activeTab.value = tab
        if (tab == NavTab.TOOLS) {
            if (_toolsState.value.storageBreakdown == null) analyzeStorage()
            refreshTrash()
            refreshIndexStats()
        } else if (tab == NavTab.SETTINGS) {
            llmManager.refreshModels()
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun onStoragePermissionChanged() {
        val hasAccess = fileRepo.hasFullStorageAccess()
        val quick = fileRepo.getQuickAccessLocations().map { it.first to it.second.absolutePath }
        val current = _filesState.value.currentPath
        val nextDir = if (hasAccess && current == fileRepo.workspaceRoot.absolutePath) {
            fileRepo.getDefaultRootDirectory().absolutePath
        } else current
        _filesState.update {
            it.copy(
                hasFullStorageAccess = hasAccess,
                quickLocations = quick,
                currentPath = nextDir
            )
        }
        refreshDirectory()
    }

    fun openWorkspaceSampleFolder() {
        viewModelScope.launch {
            fileRepo.seedSampleWorkspaceIfEmpty()
            navigateTo(fileRepo.workspaceRoot.absolutePath)
            runIndexScan(fileRepo.workspaceRoot)
        }
    }

    fun navigateTo(path: String) {
        _filesState.update {
            it.copy(
                currentPath = path,
                selectedPaths = emptySet(),
                categoryFilter = FileCategory.ALL
            )
        }
        refreshDirectory()
    }

    fun navigateUp(): Boolean {
        val current = File(_filesState.value.currentPath)
        val parent = current.parentFile ?: return false
        if (!parent.canRead()) return false
        navigateTo(parent.absolutePath)
        return true
    }

    fun refreshDirectory() {
        val state = _filesState.value
        val dir = File(state.currentPath.ifBlank { fileRepo.getDefaultRootDirectory().absolutePath })
        viewModelScope.launch {
            _filesState.update { it.copy(isLoading = true) }
            val result = fileRepo.listDirectory(
                directory = dir,
                showHidden = settings.value.showHiddenFiles,
                sortOption = state.sortOption,
                sortOrder = state.sortOrder,
                categoryFilter = state.categoryFilter,
                nameFilter = if (state.isContentSearchMode) "" else state.searchQuery,
                metadataProvider = { path -> searchDb.getMetadataForPath(path) ?: (emptyList<String>() to null) }
            )
            result.onSuccess { list ->
                _filesState.update { it.copy(entries = list, isLoading = false) }
            }.onFailure { err ->
                _filesState.update { it.copy(isLoading = false) }
                showMessage(err.message ?: "Unable to open folder.")
            }
        }
    }

    fun setCategoryFilter(category: FileCategory) {
        _filesState.update { it.copy(categoryFilter = category) }
        refreshDirectory()
    }

    fun setSearchQuery(query: String) {
        _filesState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(180)
            if (_filesState.value.isContentSearchMode) {
                val hits = if (query.isBlank()) emptyList() else searchDb.search(query, limit = 30)
                _filesState.update { it.copy(contentSearchResults = hits) }
            } else {
                refreshDirectory()
            }
        }
    }

    fun toggleContentSearchMode(enabled: Boolean) {
        _filesState.update {
            it.copy(
                isContentSearchMode = enabled,
                contentSearchResults = emptyList()
            )
        }
        if (enabled && _filesState.value.searchQuery.isNotBlank()) {
            setSearchQuery(_filesState.value.searchQuery)
        } else {
            refreshDirectory()
        }
    }

    fun toggleViewMode() {
        val next = if (_filesState.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        _filesState.update { it.copy(viewMode = next) }
        prefsStore.update { it.copy(defaultViewMode = next) }
    }

    fun setSort(option: SortOption) {
        val current = _filesState.value
        val nextOrder = if (current.sortOption == option) {
            if (current.sortOrder == SortOrder.ASC) SortOrder.DESC else SortOrder.ASC
        } else SortOrder.ASC
        _filesState.update { it.copy(sortOption = option, sortOrder = nextOrder) }
        prefsStore.update { it.copy(defaultSortOption = option, defaultSortOrder = nextOrder) }
        refreshDirectory()
    }

    fun toggleSelection(path: String) {
        _filesState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(selectedPaths = updated)
        }
    }

    fun selectAllVisible() {
        _filesState.update { state ->
            state.copy(selectedPaths = state.entries.map { it.path }.toSet())
        }
    }

    fun clearSelection() {
        _filesState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            fileRepo.createFolder(File(_filesState.value.currentPath), name)
                .onSuccess {
                    showMessage("Created folder '${it.name}'")
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Could not create folder") }
        }
    }

    fun createTextFile(name: String) {
        viewModelScope.launch {
            fileRepo.createTextFile(File(_filesState.value.currentPath), name)
                .onSuccess { file ->
                    showMessage("Created '${file.name}'")
                    refreshDirectory()
                    openFileDetail(fileRepo.toFileEntry(file))
                }
                .onFailure { showMessage(it.message ?: "Could not create file") }
        }
    }

    fun renameEntry(path: String, newName: String) {
        viewModelScope.launch {
            fileRepo.rename(path, newName)
                .onSuccess {
                    showMessage("Renamed to '${it.name}'")
                    clearSelection()
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Rename failed") }
        }
    }

    fun stageClipboard(paths: List<String>, isMove: Boolean) {
        if (paths.isEmpty()) return
        _filesState.update {
            it.copy(
                clipboard = ClipboardState(paths, isMove),
                selectedPaths = emptySet()
            )
        }
        val verb = if (isMove) "Cut" else "Copied"
        showMessage("$verb ${paths.size} item(s). Navigate to destination and tap Paste.")
    }

    fun clearClipboard() {
        _filesState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboard(policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH) {
        val clip = _filesState.value.clipboard ?: return
        val destDir = File(_filesState.value.currentPath)
        viewModelScope.launch {
            fileRepo.copyOrMove(clip.paths, destDir, clip.isMove, policy)
                .onSuccess { count ->
                    showMessage("${if (clip.isMove) "Moved" else "Copied"} $count item(s)")
                    _filesState.update { it.copy(clipboard = null) }
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Operation failed") }
        }
    }

    fun moveSelectedToTrash(paths: List<String> = _filesState.value.selectedPaths.toList()) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            fileRepo.moveToTrash(paths)
                .onSuccess { count ->
                    showMessage("Moved $count item(s) to Recycle Bin")
                    clearSelection()
                    refreshDirectory()
                    refreshTrash()
                }
                .onFailure { showMessage(it.message ?: "Could not delete items") }
        }
    }

    fun compressPaths(paths: List<String>, archiveName: String) {
        if (paths.isEmpty()) return
        val cleanName = if (archiveName.endsWith(".zip", true)) archiveName else "$archiveName.zip"
        val dest = File(_filesState.value.currentPath, cleanName)
        viewModelScope.launch {
            fileRepo.compressToZip(paths, dest)
                .onSuccess { out ->
                    showMessage("Created archive '${out.name}'")
                    clearSelection()
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Compression failed") }
        }
    }

    fun extractArchive(zipPath: String) {
        val zipFile = File(zipPath)
        val destFolder = File(zipFile.parentFile ?: fileRepo.workspaceRoot, zipFile.nameWithoutExtension)
        viewModelScope.launch {
            fileRepo.extractZip(zipPath, destFolder)
                .onSuccess { count ->
                    showMessage("Extracted $count file(s) to '${destFolder.name}'")
                    closeFileDetail()
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Extraction failed") }
        }
    }

    fun organizeCurrentFolderByType() {
        val dir = File(_filesState.value.currentPath)
        viewModelScope.launch {
            fileRepo.organizeDirectoryByType(dir)
                .onSuccess { count ->
                    showMessage(
                        if (count > 0) "Organized $count file(s) into category subfolders"
                        else "No loose files to organize in this folder"
                    )
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Organize failed") }
        }
    }

    fun toggleBookmarkCurrentFolder() {
        val path = _filesState.value.currentPath
        val name = File(path).name.ifBlank { "Internal Storage" }
        viewModelScope.launch {
            val exists = _filesState.value.bookmarks.any { it.path == path }
            if (exists) {
                searchDb.removeBookmark(path)
                showMessage("Removed bookmark '$name'")
            } else {
                searchDb.addBookmark(name, path)
                showMessage("Bookmarked '$name'")
            }
            _filesState.update { it.copy(bookmarks = searchDb.getBookmarks()) }
        }
    }

    fun removeBookmark(path: String) {
        viewModelScope.launch {
            searchDb.removeBookmark(path)
            _filesState.update { it.copy(bookmarks = searchDb.getBookmarks()) }
        }
    }

    fun shareFile(entry: FileEntry) {
        runCatching {
            val file = File(entry.path)
            val uri: Uri = FileProvider.getUriForFile(
                getApplication(),
                "${getApplication<Application>().packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = entry.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share ${entry.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(chooser)
        }.onFailure { showMessage("Unable to share file: ${it.message}") }
    }

    fun openExternal(entry: FileEntry) {
        runCatching {
            val file = File(entry.path)
            val uri: Uri = FileProvider.getUriForFile(
                getApplication(),
                "${getApplication<Application>().packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, entry.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        }.onFailure { showMessage("No app found to open '${entry.name}'") }
    }

    // File detail / editor / properties
    fun openFileDetail(entry: FileEntry) {
        if (entry.isDirectory) {
            navigateTo(entry.path)
            return
        }
        _filesState.update {
            it.copy(activeDetail = FileDetailState(entry = entry, isLoading = true))
        }
        viewModelScope.launch {
            val props = fileRepo.getFileProperties(entry.path).getOrNull()
            val text = if (FileClassifier.isTextEditable(entry.extension) && entry.sizeBytes <= 512_000L) {
                fileRepo.readTextFile(entry.path).getOrNull()
            } else null
            val zipEntries = if (FileClassifier.isZip(entry.extension)) {
                fileRepo.inspectZip(entry.path).getOrDefault(emptyList())
            } else emptyList()

            _filesState.update { state ->
                val current = state.activeDetail ?: return@update state
                if (current.entry.path != entry.path) return@update state
                state.copy(
                    activeDetail = current.copy(
                        isLoading = false,
                        properties = props,
                        textContent = text,
                        zipEntries = zipEntries
                    )
                )
            }
        }
    }

    fun updateDetailText(newText: String) {
        _filesState.update { state ->
            val current = state.activeDetail ?: return@update state
            state.copy(activeDetail = current.copy(textContent = newText, isDirty = true))
        }
    }

    fun saveDetailText() {
        val detail = _filesState.value.activeDetail ?: return
        val content = detail.textContent ?: return
        viewModelScope.launch {
            fileRepo.writeTextFile(detail.entry.path, content)
                .onSuccess {
                    _filesState.update { state ->
                        state.copy(activeDetail = state.activeDetail?.copy(isDirty = false))
                    }
                    showMessage("Saved '${detail.entry.name}'")
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Save failed") }
        }
    }

    fun closeFileDetail() {
        _filesState.update { it.copy(activeDetail = null) }
    }

    // Tools
    fun analyzeStorage() {
        viewModelScope.launch {
            _toolsState.update { it.copy(isAnalyzingStorage = true) }
            val result = fileRepo.analyzeStorage(fileRepo.getDefaultRootDirectory())
            _toolsState.update { it.copy(storageBreakdown = result, isAnalyzingStorage = false) }
        }
    }

    fun scanDuplicates() {
        viewModelScope.launch {
            _toolsState.update { it.copy(isScanningDuplicates = true) }
            val groups = fileRepo.findDuplicates(fileRepo.getDefaultRootDirectory())
            _toolsState.update { it.copy(duplicateGroups = groups, isScanningDuplicates = false) }
            showMessage(
                if (groups.isEmpty()) "No duplicates found"
                else "Found ${groups.size} duplicate group(s)"
            )
        }
    }

    fun trashDuplicateCopies(paths: List<String>) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            fileRepo.moveToTrash(paths)
                .onSuccess { count ->
                    showMessage("Moved $count duplicate(s) to Recycle Bin")
                    scanDuplicates()
                    refreshTrash()
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Cleanup failed") }
        }
    }

    fun refreshTrash() {
        viewModelScope.launch {
            val items = fileRepo.listTrash()
            _toolsState.update { it.copy(trashItems = items) }
        }
    }

    fun restoreTrashItem(entry: TrashEntry) {
        viewModelScope.launch {
            fileRepo.restoreFromTrash(entry)
                .onSuccess {
                    showMessage("Restored '${it.name}'")
                    refreshTrash()
                    refreshDirectory()
                }
                .onFailure { showMessage(it.message ?: "Restore failed") }
        }
    }

    fun deleteTrashItemForever(entry: TrashEntry) {
        viewModelScope.launch {
            fileRepo.deleteTrashItemPermanently(entry)
                .onSuccess {
                    showMessage("Permanently deleted '${entry.name}'")
                    refreshTrash()
                }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            fileRepo.emptyTrash()
                .onSuccess { count ->
                    showMessage("Emptied $count item(s) from Recycle Bin")
                    refreshTrash()
                }
        }
    }

    fun runIndexScan(rootDir: File = fileRepo.getDefaultRootDirectory()) {
        if (_toolsState.value.indexingProgress.isIndexing) return
        viewModelScope.launch {
            _toolsState.update { it.copy(indexingProgress = IndexingProgress(isIndexing = true)) }
            val stats = searchDb.indexDirectory(rootDir) { current, total, name ->
                _toolsState.update {
                    it.copy(indexingProgress = IndexingProgress(true, current, total, name))
                }
            }
            val docs = searchDb.listIndexedDocuments(limit = 40)
            _toolsState.update {
                it.copy(
                    indexStats = stats,
                    indexedDocs = docs,
                    indexingProgress = IndexingProgress(isIndexing = false)
                )
            }
            refreshDirectory()
        }
    }

    fun refreshIndexStats() {
        viewModelScope.launch {
            val stats = searchDb.getIndexStats()
            val docs = searchDb.listIndexedDocuments(limit = 40)
            _toolsState.update { it.copy(indexStats = stats, indexedDocs = docs) }
        }
    }

    fun clearSearchIndex() {
        viewModelScope.launch {
            searchDb.clearIndex()
            refreshIndexStats()
            showMessage("Search index cleared")
        }
    }

    // AI Assistant
    fun attachFilesToAssistant(entries: List<FileEntry>) {
        _assistantState.update { state ->
            val merged = (state.attachedFiles + entries).distinctBy { it.path }.take(5)
            state.copy(attachedFiles = merged)
        }
    }

    fun removeAttachedFile(path: String) {
        _assistantState.update { state ->
            state.copy(attachedFiles = state.attachedFiles.filterNot { it.path == path })
        }
    }

    fun askAiAboutFile(entry: FileEntry, prompt: String) {
        closeFileDetail()
        attachFilesToAssistant(listOf(entry))
        _activeTab.value = NavTab.ASSISTANT
        sendPrompt(prompt)
    }

    fun sendPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _assistantState.value.isProcessing) return

        val attached = _assistantState.value.attachedFiles
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            text = prompt,
            referencedFiles = attached,
            engineLabel = "You"
        )
        _assistantState.update {
            it.copy(
                messages = it.messages + userMsg,
                attachedFiles = emptyList(),
                isProcessing = true
            )
        }

        viewModelScope.launch {
            searchDb.saveChatMessage(userMsg)
            val currentRuntime = llmState.value
            val currentDir = File(_filesState.value.currentPath.ifBlank { fileRepo.workspaceRoot.absolutePath })

            if (currentRuntime.status == LlmStatus.READY) {
                runGenerativeLlmTurn(prompt, attached, currentDir, currentRuntime)
            } else {
                val reply = offlineRouter.respond(prompt, currentDir, attached)
                val assistantMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = MessageRole.ASSISTANT,
                    text = reply.text,
                    referencedFiles = reply.referencedFiles,
                    proposedActions = reply.proposedActions,
                    engineLabel = "Local RAG"
                )
                searchDb.saveChatMessage(assistantMsg)
                _assistantState.update {
                    it.copy(messages = it.messages + assistantMsg, isProcessing = false)
                }
            }
        }
    }

    private suspend fun runGenerativeLlmTurn(
        prompt: String,
        attached: List<FileEntry>,
        currentDir: File,
        runtime: LlmRuntimeState
    ) {
        val maxContext = settings.value.maxContextChars
        val contextBuilder = StringBuilder()
        val refFiles = mutableListOf<FileEntry>()

        if (attached.isNotEmpty()) {
            contextBuilder.append("Attached files:\n")
            attached.forEach { f ->
                refFiles.add(f)
                val excerpt = searchDb.getExtractedTextForPath(f.path, maxChars = maxContext / maxOf(attached.size, 1))
                contextBuilder.append("--- FILE: ${f.name} (path: ${f.path}) ---\n$excerpt\n\n")
            }
        } else {
            val hits = searchDb.getTopContextDocuments(prompt, maxChars = maxContext, limit = 4)
            if (hits.isNotEmpty()) {
                contextBuilder.append("Relevant indexed files:\n")
                hits.forEach { doc ->
                    File(doc.path).takeIf { it.exists() }?.let { refFiles.add(fileRepo.toFileEntry(it, doc.tags, doc.summary)) }
                    val excerpt = searchDb.getExtractedTextForPath(doc.path, maxChars = 1100)
                    contextBuilder.append("--- FILE: ${doc.name} (path: ${doc.path}) ---\n$excerpt\n\n")
                }
            }
        }

        val groundedPrompt = """
Current folder: ${currentDir.absolutePath}
$contextBuilder
User request: $prompt
""".trimIndent()

        val msgId = UUID.randomUUID().toString()
        val label = "${runtime.activeModel?.displayName ?: "Local LLM"} · ${runtime.backend.name}"
        val placeholder = ChatMessage(
            id = msgId,
            role = MessageRole.ASSISTANT,
            text = "",
            referencedFiles = refFiles,
            isStreaming = true,
            engineLabel = label
        )
        _assistantState.update { it.copy(messages = it.messages + placeholder) }

        llmManager.generateStreaming(
            prompt = groundedPrompt,
            onChunk = { accumulated ->
                _assistantState.update { state ->
                    state.copy(
                        messages = state.messages.map { m ->
                            if (m.id == msgId) m.copy(text = accumulated, isStreaming = true) else m
                        }
                    )
                }
            },
            onComplete = { full ->
                val parsed = ActionParser.parse(full)
                val finalMsg = placeholder.copy(
                    text = parsed.cleanText,
                    proposedActions = parsed.actions,
                    isStreaming = false
                )
                viewModelScope.launch { searchDb.saveChatMessage(finalMsg) }
                _assistantState.update { state ->
                    state.copy(
                        isProcessing = false,
                        messages = state.messages.map { m -> if (m.id == msgId) finalMsg else m }
                    )
                }
            },
            onError = { err ->
                _assistantState.update { state ->
                    state.copy(
                        isProcessing = false,
                        messages = state.messages.map { m ->
                            if (m.id == msgId) m.copy(text = "Generation error: $err", isStreaming = false) else m
                        }
                    )
                }
            }
        )
    }

    fun stopGeneration() {
        llmManager.stopGeneration()
    }

    fun applyProposedAction(messageId: String, action: ProposedAction) {
        viewModelScope.launch {
            val result = when (action.type) {
                ActionType.CREATE_FOLDER -> {
                    val target = action.targetPath?.let { File(it) } ?: File(_filesState.value.currentPath)
                    val folderName = action.newName ?: "New Folder"
                    fileRepo.createFolder(target, folderName).map { "Created folder '${it.name}'" }
                }
                ActionType.RENAME -> {
                    val src = action.sourcePaths.firstOrNull()
                    val newName = action.newName
                    if (src != null && newName != null) {
                        fileRepo.rename(src, newName).map { "Renamed to '${it.name}'" }
                    } else Result.failure(IllegalArgumentException("Missing source or name"))
                }
                ActionType.MOVE -> {
                    val target = action.targetPath?.let { File(it) } ?: File(_filesState.value.currentPath)
                    fileRepo.copyOrMove(action.sourcePaths, target, isMove = true, ConflictPolicy.KEEP_BOTH)
                        .map { "Moved $it file(s)" }
                }
                ActionType.TRASH -> {
                    fileRepo.moveToTrash(action.sourcePaths).map { "Moved $it item(s) to Recycle Bin" }
                }
                ActionType.TAG -> {
                    runCatching {
                        action.sourcePaths.forEach { p -> searchDb.updateTagsAndSummary(p, action.tags) }
                        "Tagged ${action.sourcePaths.size} file(s)"
                    }
                }
                ActionType.ORGANIZE_BY_TYPE -> {
                    val dir = action.targetPath?.let { File(it) } ?: File(_filesState.value.currentPath)
                    fileRepo.organizeDirectoryByType(dir).map { "Organized $it file(s)" }
                }
            }
            result.onSuccess { msg ->
                showMessage(msg)
                markActionState(messageId, action.id, applied = true)
                refreshDirectory()
                refreshTrash()
                refreshIndexStats()
            }.onFailure { err ->
                showMessage(err.message ?: "Action failed")
            }
        }
    }

    fun dismissProposedAction(messageId: String, actionId: String) {
        markActionState(messageId, actionId, applied = false, dismissed = true)
    }

    private fun markActionState(messageId: String, actionId: String, applied: Boolean, dismissed: Boolean = false) {
        _assistantState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id != messageId) msg
                    else msg.copy(
                        proposedActions = msg.proposedActions.map { act ->
                            if (act.id == actionId) act.copy(isApplied = applied, isDismissed = dismissed) else act
                        }
                    )
                }
            )
        }
    }

    fun clearConversation() {
        viewModelScope.launch {
            searchDb.clearChatHistory()
            llmManager.resetConversation(settings.value)
            _assistantState.update {
                AssistantUiState(
                    messages = listOf(
                        ChatMessage(
                            id = UUID.randomUUID().toString(),
                            role = MessageRole.ASSISTANT,
                            text = "Started a fresh conversation. What would you like to do with your files?",
                            engineLabel = if (llmState.value.status == LlmStatus.READY) "Local LLM" else "Local RAG"
                        )
                    )
                )
            }
        }
    }

    // Model & Settings management
    fun loadModel(model: LlmModelInfo, backend: LlmBackend = settings.value.preferredBackend) {
        llmManager.loadModel(model, backend, settings.value)
    }

    fun unloadModel() {
        llmManager.unloadModel()
    }

    fun downloadModel(model: LlmModelInfo) {
        llmManager.downloadModel(model)
    }

    fun cancelDownload() {
        llmManager.cancelDownload()
    }

    fun importModel(uri: Uri, displayName: String) {
        viewModelScope.launch {
            llmManager.importModelFromUri(uri, displayName)
                .onSuccess { showMessage("Imported '${it.displayName}'") }
                .onFailure { showMessage(it.message ?: "Model import failed") }
        }
    }

    fun deleteModel(model: LlmModelInfo) {
        viewModelScope.launch {
            llmManager.deleteModel(model)
                .onSuccess { showMessage("Deleted '${model.displayName}'") }
                .onFailure { showMessage(it.message ?: "Could not delete model") }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        prefsStore.update(transform)
        refreshDirectory()
    }
}
