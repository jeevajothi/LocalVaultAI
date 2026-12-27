package com.localvault.ai.data.llm

import android.content.Context
import android.net.Uri
import com.localvault.ai.data.model.AppSettings
import com.localvault.ai.data.model.LlmBackend
import com.localvault.ai.data.model.LlmModelInfo
import com.localvault.ai.data.model.LlmRuntimeState
import com.localvault.ai.data.model.LlmStatus
import com.localvault.ai.data.model.ModelDownloadProgress
import com.localvault.ai.data.storage.FileRepository
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Application-scoped manager owning the LiteRT-LM [Engine] and [Conversation].
 *
 * Follows Google AI Edge LiteRT-LM Kotlin API lifecycle mandates:
 * - Single-thread background executor owns creation, streaming, cancellation, and closing.
 * - Engine.initialize() never executes on the main thread.
 * - Engine is stored only after initialize() returns; never closed if initialize() threw.
 * - Active streaming is cancelled and drained before closing conversation and engine once.
 */
class LocalLlmManager(
    private val context: Context,
    private val fileRepository: FileRepository
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "litertlm-worker").apply { isDaemon = true }
    }
    private val llmScope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeBackend: LlmBackend? = null
    private var downloadJob: Job? = null

    private val _runtimeState = MutableStateFlow(LlmRuntimeState())
    val runtimeState: StateFlow<LlmRuntimeState> = _runtimeState.asStateFlow()

    private val _models = MutableStateFlow<List<LlmModelInfo>>(emptyList())
    val models: StateFlow<List<LlmModelInfo>> = _models.asStateFlow()

    private val _downloadProgress = MutableStateFlow<ModelDownloadProgress?>(null)
    val downloadProgress: StateFlow<ModelDownloadProgress?> = _downloadProgress.asStateFlow()

    init {
        refreshModels()
    }

    fun refreshModels() {
        _models.value = ModelCatalog.resolveInstalledModels(fileRepository.modelsDir)
    }

    fun loadModel(
        model: LlmModelInfo,
        backend: LlmBackend,
        settings: AppSettings
    ) {
        val path = model.localPath ?: return
        val modelFile = File(path)
        if (!modelFile.exists()) {
            _runtimeState.value = LlmRuntimeState(
                status = LlmStatus.ERROR,
                error = "Model file not found at $path"
            )
            return
        }

        llmScope.launch {
            lifecycleMutex.withLock {
                if (_runtimeState.value.status == LlmStatus.READY &&
                    _runtimeState.value.loadedPath == path &&
                    activeBackend == backend
                ) {
                    return@withLock
                }

                releaseLocked()
                _runtimeState.value = LlmRuntimeState(
                    status = LlmStatus.LOADING,
                    activeModel = model,
                    backend = backend
                )

                try {
                    val chosenBackend = when (backend) {
                        LlmBackend.GPU -> Backend.GPU()
                        LlmBackend.CPU -> Backend.CPU()
                    }
                    val config = EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = chosenBackend,
                        cacheDir = context.cacheDir.absolutePath
                    )
                    val initialized = Engine(config).also { it.initialize() }
                    engine = initialized
                    activeBackend = backend

                    conversation = initialized.createConversation(
                        ConversationConfig(
                            systemInstruction = Contents.of(SYSTEM_PROMPT),
                            samplerConfig = SamplerConfig(
                                topK = settings.topK.coerceIn(1, 100),
                                topP = settings.topP.toDouble().coerceIn(0.1, 1.0),
                                temperature = settings.temperature.toDouble().coerceIn(0.0, 1.5)
                            )
                        )
                    )

                    _runtimeState.value = LlmRuntimeState(
                        status = LlmStatus.READY,
                        activeModel = model,
                        backend = backend,
                        loadedPath = path
                    )
                } catch (e: Throwable) {
                    // Do not close an Engine whose initialize() threw.
                    runCatching { conversation?.close() }
                    conversation = null
                    engine = null
                    activeBackend = null
                    _runtimeState.value = LlmRuntimeState(
                        status = LlmStatus.ERROR,
                        activeModel = model,
                        backend = backend,
                        error = e.message ?: "Failed to initialize LiteRT-LM model (${e::class.simpleName})"
                    )
                }
            }
        }
    }

    fun unloadModel() {
        llmScope.launch {
            lifecycleMutex.withLock {
                releaseLocked()
            }
        }
    }

    fun resetConversation(settings: AppSettings) {
        llmScope.launch {
            lifecycleMutex.withLock {
                val activeEngine = engine ?: return@withLock
                while (_runtimeState.value.isGenerating) {
                    runCatching { conversation?.cancelProcess() }
                    delay(80)
                }
                runCatching { conversation?.close() }
                conversation = runCatching {
                    activeEngine.createConversation(
                        ConversationConfig(
                            systemInstruction = Contents.of(SYSTEM_PROMPT),
                            samplerConfig = SamplerConfig(
                                topK = settings.topK.coerceIn(1, 100),
                                topP = settings.topP.toDouble().coerceIn(0.1, 1.0),
                                temperature = settings.temperature.toDouble().coerceIn(0.0, 1.5)
                            )
                        )
                    )
                }.getOrNull()
            }
        }
    }

    fun stopGeneration() {
        llmScope.launch {
            runCatching { conversation?.cancelProcess() }
        }
    }

    fun generateStreaming(
        prompt: String,
        onChunk: (accumulated: String) -> Unit,
        onComplete: (fullText: String) -> Unit,
        onError: (String) -> Unit
    ) {
        llmScope.launch {
            val activeConversation = conversation
            if (_runtimeState.value.status != LlmStatus.READY || activeConversation == null) {
                onError("No local LLM model is currently loaded.")
                return@launch
            }
            if (_runtimeState.value.isGenerating) return@launch

            _runtimeState.update { it.copy(isGenerating = true, error = null) }
            val accumulated = StringBuilder()
            try {
                activeConversation.sendMessageAsync(prompt).collect { chunk ->
                    accumulated.append(chunk.toString())
                    onChunk(accumulated.toString())
                }
                onComplete(accumulated.toString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e.message ?: "Generation stopped unexpectedly.")
            } finally {
                _runtimeState.update { it.copy(isGenerating = false) }
            }
        }
    }

    fun downloadModel(model: LlmModelInfo) {
        if (model.downloadUrl.isBlank() || downloadJob?.isActive == true) return
        downloadJob = downloadScope.launch {
            val partFile = File(fileRepository.modelsDir, "${model.filename}.part")
            val finalFile = File(fileRepository.modelsDir, model.filename)
            _downloadProgress.value = ModelDownloadProgress(
                modelId = model.id,
                downloadedBytes = partFile.takeIf { it.exists() }?.length() ?: 0L,
                totalBytes = model.sizeBytes
            )
            try {
                var existingBytes = if (partFile.exists()) partFile.length() else 0L
                val url = URL(model.downloadUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                conn.connect()
                val code = conn.responseCode
                if (code !in 200..299 && code != 206) {
                    throw IllegalStateException("Server returned HTTP $code")
                }
                val append = (code == 206 && existingBytes > 0L)
                if (!append) existingBytes = 0L
                val contentLen = conn.contentLengthLong
                val totalExpected = if (contentLen > 0) existingBytes + contentLen else model.sizeBytes

                var downloaded = existingBytes
                var lastUiUpdate = 0L
                conn.inputStream.use { input ->
                    BufferedOutputStream(FileOutputStream(partFile, append), 64 * 1024).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate > 150L) {
                                _downloadProgress.value = ModelDownloadProgress(
                                    modelId = model.id,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalExpected
                                )
                                lastUiUpdate = now
                            }
                        }
                        output.flush()
                    }
                }
                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                _downloadProgress.value = ModelDownloadProgress(
                    modelId = model.id,
                    downloadedBytes = finalFile.length(),
                    totalBytes = finalFile.length(),
                    isComplete = true
                )
                refreshModels()
            } catch (e: CancellationException) {
                _downloadProgress.value = null
            } catch (e: Throwable) {
                _downloadProgress.value = ModelDownloadProgress(
                    modelId = model.id,
                    downloadedBytes = partFile.takeIf { it.exists() }?.length() ?: 0L,
                    totalBytes = model.sizeBytes,
                    error = e.message ?: "Download failed"
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _downloadProgress.value = null
    }

    suspend fun importModelFromUri(uri: Uri, displayName: String): Result<LlmModelInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    .let { if (it.endsWith(".litertlm", true) || it.endsWith(".task", true)) it else "$it.litertlm" }
                val dest = File(fileRepository.modelsDir, safeName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BufferedOutputStream(FileOutputStream(dest), 64 * 1024).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Could not open selected file.")
                refreshModels()
                _models.value.first { it.filename == safeName }
            }
        }

    suspend fun deleteModel(model: LlmModelInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (_runtimeState.value.activeModel?.id == model.id) {
                lifecycleMutex.withLock { releaseLocked() }
            }
            model.localPath?.let { path -> File(path).delete() }
            File(fileRepository.modelsDir, "${model.filename}.part").delete()
            refreshModels()
        }
    }

    private suspend fun releaseLocked() {
        _runtimeState.update { it.copy(status = LlmStatus.UNLOADED) }
        while (_runtimeState.value.isGenerating) {
            runCatching { conversation?.cancelProcess() }
            delay(80)
        }
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        activeBackend = null
        _runtimeState.value = LlmRuntimeState(status = LlmStatus.UNLOADED)
    }

    fun close() {
        downloadJob?.cancel()
        downloadScope.cancel()
        llmScope.launch {
            lifecycleMutex.withLock { releaseLocked() }
            executor.shutdown()
        }.invokeOnCompletion { llmScope.cancel() }
    }

    companion object {
        private const val SYSTEM_PROMPT = """You are LocalVault AI, an offline, privacy-first file manager assistant running directly on the user's Android device.
Help the user search, summarize, analyze, tag, rename, and organize their local files concisely using ONLY the grounded file context provided in the prompt.
Whenever you recommend concrete file operations (create folder, rename, move, tag, trash, organize_by_type), optionally append a single JSON block wrapped in ```localvault_action ... ``` containing an array of action objects with keys: type, title, description, sourcePaths (array), targetPath (optional), newName (optional), tags (optional array). Never claim an action was already executed because the user must confirm first."""
    }
}
