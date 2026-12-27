package com.localvault.ai

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.localvault.ai.ui.MainViewModel
import com.localvault.ai.ui.NavTab
import com.localvault.ai.ui.screens.AssistantScreen
import com.localvault.ai.ui.screens.FileDetailDialog
import com.localvault.ai.ui.screens.FilesScreen
import com.localvault.ai.ui.screens.ModelsSettingsScreen
import com.localvault.ai.ui.screens.ToolsScreen
import com.localvault.ai.ui.theme.LocalVaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val activeTab by vm.activeTab.collectAsStateWithLifecycle()
            val filesState by vm.filesState.collectAsStateWithLifecycle()
            val toolsState by vm.toolsState.collectAsStateWithLifecycle()
            val assistantState by vm.assistantState.collectAsStateWithLifecycle()
            val llmState by vm.llmState.collectAsStateWithLifecycle()
            val models by vm.models.collectAsStateWithLifecycle()
            val downloadProgress by vm.downloadProgress.collectAsStateWithLifecycle()
            val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()

            val snackbarHostState = remember { SnackbarHostState() }
            val context = LocalContext.current

            val manageStorageLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                vm.onStoragePermissionChanged()
            }

            val legacyPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                vm.onStoragePermissionChanged()
            }

            val modelImportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) {
                    val name = resolveDisplayName(uri) ?: "imported_model.litertlm"
                    vm.importModel(uri, name)
                }
            }

            LaunchedEffect(snackbarMsg) {
                val msg = snackbarMsg ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg)
                vm.clearSnackbar()
            }

            BackHandler(enabled = filesState.selectedPaths.isNotEmpty() || activeTab != NavTab.FILES) {
                when {
                    filesState.selectedPaths.isNotEmpty() -> vm.clearSelection()
                    activeTab != NavTab.FILES -> vm.selectTab(NavTab.FILES)
                }
            }

            val requestStoragePermission: () -> Unit = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    runCatching { manageStorageLauncher.launch(intent) }
                        .onFailure {
                            manageStorageLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                } else {
                    legacyPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            }

            LocalVaultTheme(darkThemeOverride = settings.darkThemeOverride) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            NavTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    NavTab.FILES -> Icons.Rounded.Folder
                                    NavTab.ASSISTANT -> Icons.Rounded.AutoAwesome
                                    NavTab.TOOLS -> Icons.Rounded.Build
                                    NavTab.SETTINGS -> Icons.Rounded.Settings
                                }
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = { vm.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    when (activeTab) {
                        NavTab.FILES -> FilesScreen(
                            state = filesState,
                            onNavigate = vm::navigateTo,
                            onNavigateUp = { vm.navigateUp() },
                            onRequestStoragePermission = requestStoragePermission,
                            onOpenSampleVault = vm::openWorkspaceSampleFolder,
                            onSearchQueryChange = vm::setSearchQuery,
                            onToggleContentSearch = vm::toggleContentSearchMode,
                            onCategorySelect = vm::setCategoryFilter,
                            onToggleViewMode = vm::toggleViewMode,
                            onSortSelect = vm::setSort,
                            onToggleSelection = vm::toggleSelection,
                            onSelectAll = vm::selectAllVisible,
                            onClearSelection = vm::clearSelection,
                            onOpenEntry = vm::openFileDetail,
                            onCreateFolder = vm::createFolder,
                            onCreateFile = vm::createTextFile,
                            onRename = vm::renameEntry,
                            onStageClipboard = vm::stageClipboard,
                            onPaste = { vm.pasteClipboard() },
                            onClearClipboard = vm::clearClipboard,
                            onTrashSelected = { vm.moveSelectedToTrash() },
                            onCompressSelected = { name ->
                                vm.compressPaths(filesState.selectedPaths.toList(), name)
                            },
                            onOrganizeFolder = vm::organizeCurrentFolderByType,
                            onToggleBookmark = vm::toggleBookmarkCurrentFolder,
                            onAskAiWithSelected = {
                                val chosen = filesState.entries.filter { it.path in filesState.selectedPaths }
                                vm.attachFilesToAssistant(chosen)
                                vm.clearSelection()
                                vm.selectTab(NavTab.ASSISTANT)
                            },
                            modifier = Modifier.padding(innerPadding)
                        )

                        NavTab.ASSISTANT -> AssistantScreen(
                            state = assistantState,
                            llmState = llmState,
                            currentFolderFiles = filesState.entries,
                            onSendPrompt = vm::sendPrompt,
                            onStopGeneration = vm::stopGeneration,
                            onClearChat = vm::clearConversation,
                            onOpenModelsTab = { vm.selectTab(NavTab.SETTINGS) },
                            onAttachFiles = vm::attachFilesToAssistant,
                            onRemoveAttachment = vm::removeAttachedFile,
                            onOpenFile = vm::openFileDetail,
                            onApplyAction = vm::applyProposedAction,
                            onDismissAction = vm::dismissProposedAction,
                            modifier = Modifier.padding(innerPadding)
                        )

                        NavTab.TOOLS -> ToolsScreen(
                            state = toolsState,
                            onAnalyzeStorage = vm::analyzeStorage,
                            onScanDuplicates = vm::scanDuplicates,
                            onTrashDuplicates = vm::trashDuplicateCopies,
                            onRestoreTrash = vm::restoreTrashItem,
                            onDeleteTrashForever = vm::deleteTrashItemForever,
                            onEmptyTrash = vm::emptyTrash,
                            onRunIndex = { vm.runIndexScan() },
                            onClearIndex = vm::clearSearchIndex,
                            onOpenFile = vm::openFileDetail,
                            modifier = Modifier.padding(innerPadding)
                        )

                        NavTab.SETTINGS -> ModelsSettingsScreen(
                            settings = settings,
                            llmState = llmState,
                            models = models,
                            downloadProgress = downloadProgress,
                            bookmarks = filesState.bookmarks,
                            onLoadModel = vm::loadModel,
                            onUnloadModel = vm::unloadModel,
                            onDownloadModel = vm::downloadModel,
                            onCancelDownload = vm::cancelDownload,
                            onDeleteModel = vm::deleteModel,
                            onImportModelClick = {
                                modelImportLauncher.launch(arrayOf("*/*"))
                            },
                            onUpdateSettings = vm::updateSettings,
                            onRemoveBookmark = vm::removeBookmark,
                            modifier = Modifier.padding(innerPadding)
                        )
                    }

                    filesState.activeDetail?.let { detail ->
                        FileDetailDialog(
                            detail = detail,
                            onDismiss = vm::closeFileDetail,
                            onTextChanged = vm::updateDetailText,
                            onSave = vm::saveDetailText,
                            onExtractZip = vm::extractArchive,
                            onShare = vm::shareFile,
                            onOpenExternal = vm::openExternal,
                            onTrash = { entry ->
                                vm.closeFileDetail()
                                vm.moveSelectedToTrash(listOf(entry.path))
                            },
                            onAskAi = vm::askAiAboutFile,
                            onCopyHash = { vm.showMessage("Copied SHA-256 checksum") }
                        )
                    }
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }
}
