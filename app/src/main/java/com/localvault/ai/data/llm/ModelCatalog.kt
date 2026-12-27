package com.localvault.ai.data.llm

import com.localvault.ai.data.model.LlmModelInfo
import java.io.File

object ModelCatalog {

    val curatedModels: List<LlmModelInfo> = listOf(
        LlmModelInfo(
            id = "qwen3-0.6b",
            displayName = "Qwen3 0.6B (Fast)",
            filename = "Qwen3-0.6B.litertlm",
            sizeBytes = 640L * 1024L * 1024L,
            quantization = "INT4 · LiteRT-LM",
            ramEstimate = "~1.1 GB RAM",
            description = "Ultra-compact model ideal for quick file Q&A, renaming suggestions, tagging, and mid-range Android devices.",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
        ),
        LlmModelInfo(
            id = "gemma-4-e2b-it",
            displayName = "Gemma 4 E2B Instruct",
            filename = "gemma-4-E2B-it.litertlm",
            sizeBytes = 2_600L * 1024L * 1024L,
            quantization = "INT4 · LiteRT-LM",
            ramEstimate = "~3.2 GB RAM",
            description = "High-quality local reasoning & summarization model from Google AI Edge for multi-document analysis on flagship phones.",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
        )
    )

    fun resolveInstalledModels(modelsDir: File): List<LlmModelInfo> {
        val localFiles = modelsDir.listFiles { f ->
            f.isFile && (f.extension.equals("litertlm", ignoreCase = true) || f.extension.equals("task", ignoreCase = true))
        } ?: emptyArray()

        val byName = localFiles.associateBy { it.name.lowercase() }
        val knownFilenames = curatedModels.map { it.filename.lowercase() }.toSet()

        val curatedResolved = curatedModels.map { model ->
            val match = byName[model.filename.lowercase()]
            if (match != null && match.length() > 1_024_000L) {
                model.copy(
                    isInstalled = true,
                    localPath = match.absolutePath,
                    sizeBytes = match.length()
                )
            } else {
                model.copy(isInstalled = false, localPath = null)
            }
        }

        val customModels = localFiles
            .filter { it.name.lowercase() !in knownFilenames && it.length() > 0L }
            .map { file ->
                LlmModelInfo(
                    id = "custom-${file.name}",
                    displayName = file.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                    filename = file.name,
                    sizeBytes = file.length(),
                    quantization = "Local Import · ${file.extension.uppercase()}",
                    ramEstimate = "Depends on model",
                    description = "Custom on-device model imported from device storage.",
                    downloadUrl = "",
                    isInstalled = true,
                    localPath = file.absolutePath
                )
            }

        return curatedResolved + customModels
    }
}
