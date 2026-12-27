package com.localvault.ai.data.llm

import com.localvault.ai.data.index.FileSearchDatabase
import com.localvault.ai.data.model.ActionType
import com.localvault.ai.data.model.FileEntry
import com.localvault.ai.data.model.ProposedAction
import com.localvault.ai.data.model.formatBytes
import com.localvault.ai.data.storage.FileRepository
import com.localvault.ai.data.storage.TextAndHashUtils
import java.io.File
import java.util.UUID

data class OfflineResponse(
    val text: String,
    val referencedFiles: List<FileEntry> = emptyList(),
    val proposedActions: List<ProposedAction> = emptyList()
)

class OfflineAssistantRouter(
    private val fileRepository: FileRepository,
    private val searchDatabase: FileSearchDatabase
) {

    suspend fun respond(
        query: String,
        currentDir: File,
        attachedFiles: List<FileEntry>
    ): OfflineResponse {
        val lower = query.lowercase().trim()

        // 1. Explicit attached files summarization / explanation / tagging
        if (attachedFiles.isNotEmpty()) {
            return handleAttachedFiles(query, lower, attachedFiles)
        }

        // 2. Duplicate detection intent
        if (lower.contains("duplicate") || lower.contains("exact copy") || lower.contains("same file")) {
            val groups = fileRepository.findDuplicates(fileRepository.getDefaultRootDirectory())
            if (groups.isEmpty()) {
                return OfflineResponse("No duplicate files were found in your scanned storage. Everything looks clean!")
            }
            val wasted = groups.sumOf { it.totalWastedBytes }
            val preview = groups.take(5).joinToString("\n") { group ->
                "• **${group.files.first().name}** (${group.files.size} copies, ${formatBytes(group.totalWastedBytes)} reclaimable)"
            }
            val dupesToTrash = groups.flatMap { it.files.drop(1) }
            val action = ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.TRASH,
                title = "Trash ${dupesToTrash.size} duplicate copy(ies)",
                description = "Keeps the newest copy in each group and moves older duplicates to Recycle Bin (${formatBytes(wasted)} saved).",
                sourcePaths = dupesToTrash.map { it.path }
            )
            return OfflineResponse(
                text = "Found **${groups.size} duplicate group(s)** wasting **${formatBytes(wasted)}**:\n\n$preview\n\nReview the confirmation card below to safely move older copies to Trash, or open **Tools → Duplicates** for full control.",
                referencedFiles = groups.flatMap { it.files }.take(6),
                proposedActions = listOf(action)
            )
        }

        // 3. Storage usage / largest files intent
        if (lower.contains("largest") || lower.contains("biggest") || lower.contains("storage") || lower.contains("free space") || lower.contains("space left")) {
            val root = fileRepository.getDefaultRootDirectory()
            val stats = fileRepository.analyzeStorage(root)
            val topLines = stats.largestFiles.take(5).mapIndexed { i, f ->
                "${i + 1}. **${f.name}** — ${formatBytes(f.sizeBytes)}"
            }.joinToString("\n")
            val catLines = stats.byCategory.take(4).joinToString(" · ") {
                "${it.category.label}: ${formatBytes(it.totalBytes)}"
            }
            return OfflineResponse(
                text = "Storage snapshot for **${root.name.ifBlank { "Internal Storage" }}**:\n" +
                    "• Free: **${formatBytes(stats.freeBytes)}** of ${formatBytes(stats.totalBytes)}\n" +
                    "• Scanned: ${stats.scannedFileCount} files (${formatBytes(stats.scannedBytes)})\n" +
                    "• Breakdown: $catLines\n\n" +
                    "**Largest files:**\n${topLines.ifBlank { "None found." }}",
                referencedFiles = stats.largestFiles.take(5)
            )
        }

        // 4. Organize folder by file type intent
        if (lower.contains("organize") || lower.contains("sort by type") || lower.contains("clean up") || lower.contains("tidy")) {
            val looseFiles = currentDir.listFiles()?.filter { it.isFile && !it.isHidden && !it.name.startsWith(".") }
                ?: emptyList()
            if (looseFiles.isEmpty()) {
                return OfflineResponse("There are no loose files in **${currentDir.name}** to organize right now. Navigate to a folder with unorganized files (like Downloads) and try again!")
            }
            val action = ProposedAction(
                id = UUID.randomUUID().toString(),
                type = ActionType.ORGANIZE_BY_TYPE,
                title = "Organize ${looseFiles.size} file(s) in ${currentDir.name}",
                description = "Groups files into subfolders (Documents, Images, Videos, Audio, Code, Archives, Installers).",
                sourcePaths = looseFiles.map { it.absolutePath },
                targetPath = currentDir.absolutePath
            )
            return OfflineResponse(
                text = "I found **${looseFiles.size} loose file(s)** inside **${currentDir.name}**. Confirm the action card below to sort them cleanly into category subfolders.",
                referencedFiles = looseFiles.take(6).map { fileRepository.toFileEntry(it) },
                proposedActions = listOf(action)
            )
        }

        // 5. Summarize / RAG search across indexed documents
        val searchHits = searchDatabase.search(query, limit = 5)
        if (searchHits.isEmpty()) {
            val indexedDocs = searchDatabase.listIndexedDocuments(limit = 4)
            if (indexedDocs.isEmpty()) {
                return OfflineResponse(
                    "Your local search index is empty. Tap **Tools → Index Now** (or add files to VaultWorkspace) so I can answer questions across your documents completely offline.\n\n" +
                        "You can also load a `.litertlm` model in **Settings** for full generative streaming!"
                )
            }
            if (lower.contains("summarize") || lower.contains("overview") || lower.contains("what files") || lower.contains("notes")) {
                val bulletSummary = indexedDocs.joinToString("\n\n") { doc ->
                    "• **${doc.name}** (${doc.tags.joinToString(", ")})\n  ${doc.summary.ifBlank { "No summary available." }}"
                }
                return OfflineResponse(
                    text = "Here is an offline overview of your recently indexed files:\n\n$bulletSummary\n\n*Tip: Load Qwen3-0.6B or Gemma 4 E2B in Settings for deeper generative synthesis.*",
                    referencedFiles = indexedDocs.mapNotNull { d ->
                        File(d.path).takeIf { it.exists() }?.let { fileRepository.toFileEntry(it, d.tags, d.summary) }
                    }
                )
            }
            return OfflineResponse(
                "I couldn't find matching indexed text for *\"$query\"*. Try broader keywords, attach a file directly with the **+** button, or ask me to *find duplicates*, *check storage*, or *organize this folder*."
            )
        }

        val sb = StringBuilder()
        sb.append("Found **${searchHits.size} relevant file(s)** locally:\n\n")
        for (hit in searchHits.take(4)) {
            val excerpt = hit.snippet.ifBlank { hit.entry.aiSummary.orEmpty() }
            sb.append("• **${hit.entry.name}** *(${hit.matchedBy})*\n")
            if (excerpt.isNotBlank()) {
                sb.append("  > ${excerpt.take(220)}\n")
            }
            sb.append("\n")
        }
        sb.append("*Offline RAG mode — load a local `.litertlm` model in Settings for full LLM answers grounded in these snippets.*")

        return OfflineResponse(
            text = sb.toString().trim(),
            referencedFiles = searchHits.map { it.entry }
        )
    }

    private fun handleAttachedFiles(
        query: String,
        lower: String,
        attachedFiles: List<FileEntry>
    ): OfflineResponse {
        val summaries = mutableListOf<String>()
        val actions = mutableListOf<ProposedAction>()

        for (fileEntry in attachedFiles.take(3)) {
            val file = File(fileEntry.path)
            if (!file.exists() || !file.isFile) continue
            val text = searchDatabase.getExtractedTextForPath(file.path, maxChars = 8_000)
            if (text.isBlank()) {
                summaries.add("• **${fileEntry.name}** (${formatBytes(fileEntry.sizeBytes)}, ${fileEntry.mimeType}): No plain text could be extracted offline.")
                continue
            }
            val keywords = TextAndHashUtils.extractKeywords(text, limit = 5)
            val summary = TextAndHashUtils.extractiveSummary(text, maxSentences = 3, maxChars = 380)

            summaries.add(
                "• **${fileEntry.name}**\n" +
                    "  ${summary.ifBlank { text.take(280) }}\n" +
                    "  *Keywords:* ${keywords.joinToString(", ")}"
            )

            if (lower.contains("tag") || lower.contains("label") || lower.contains("classify")) {
                actions.add(
                    ProposedAction(
                        id = UUID.randomUUID().toString(),
                        type = ActionType.TAG,
                        title = "Tag ${fileEntry.name}",
                        description = "Apply extracted tags: ${keywords.take(4).joinToString(", ")}",
                        sourcePaths = listOf(fileEntry.path),
                        tags = keywords.take(4)
                    )
                )
            }
            if (lower.contains("rename")) {
                val stem = keywords.take(3).joinToString("_") { kw ->
                    kw.replaceFirstChar { it.uppercase() }
                }
                if (stem.isNotBlank()) {
                    val extSuffix = if (fileEntry.extension.isNotBlank()) ".${fileEntry.extension}" else ""
                    actions.add(
                        ProposedAction(
                            id = UUID.randomUUID().toString(),
                            type = ActionType.RENAME,
                            title = "Rename ${fileEntry.name}",
                            description = "Suggested name based on document content: $stem$extSuffix",
                            sourcePaths = listOf(fileEntry.path),
                            newName = "$stem$extSuffix"
                        )
                    )
                }
            }
        }

        val header = if (lower.contains("summarize") || lower.contains("summary")) {
            "Offline extractive summary for **${attachedFiles.size} attached file(s)**:"
        } else {
            "Analyzed **${attachedFiles.size} attached file(s)** for *\"$query\"*:"
        }

        return OfflineResponse(
            text = "$header\n\n${summaries.joinToString("\n\n")}\n\n*Load a local `.litertlm` model in Settings for generative rewriting, Q&A, and deep analysis.*",
            referencedFiles = attachedFiles,
            proposedActions = actions
        )
    }
}
