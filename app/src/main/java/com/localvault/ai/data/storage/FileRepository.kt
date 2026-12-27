package com.localvault.ai.data.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.localvault.ai.data.model.ConflictPolicy
import com.localvault.ai.data.model.DuplicateGroup
import com.localvault.ai.data.model.FileCategory
import com.localvault.ai.data.model.FileEntry
import com.localvault.ai.data.model.FileProperties
import com.localvault.ai.data.model.SortOption
import com.localvault.ai.data.model.SortOrder
import com.localvault.ai.data.model.StorageBreakdown
import com.localvault.ai.data.model.StorageCategoryStat
import com.localvault.ai.data.model.TrashEntry
import com.localvault.ai.data.model.ZipItemEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FileRepository(private val context: Context) {

    val workspaceRoot: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "VaultWorkspace").apply { mkdirs() }

    val modelsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }

    val trashDir: File
        get() = File(context.filesDir, ".localvault_trash").apply { mkdirs() }

    private val trashManifestFile: File
        get() = File(trashDir, "manifest.json")

    fun hasFullStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun getDefaultRootDirectory(): File {
        return if (hasFullStorageAccess()) {
            Environment.getExternalStorageDirectory()
        } else {
            workspaceRoot
        }
    }

    fun getQuickAccessLocations(): List<Pair<String, File>> {
        val list = mutableListOf<Pair<String, File>>()
        if (hasFullStorageAccess()) {
            val ext = Environment.getExternalStorageDirectory()
            list.add("Internal" to ext)
            val candidates = listOf(
                "Downloads" to Environment.DIRECTORY_DOWNLOADS,
                "Documents" to Environment.DIRECTORY_DOCUMENTS,
                "Pictures" to Environment.DIRECTORY_PICTURES,
                "DCIM" to Environment.DIRECTORY_DCIM,
                "Movies" to Environment.DIRECTORY_MOVIES,
                "Music" to Environment.DIRECTORY_MUSIC
            )
            for ((label, type) in candidates) {
                val dir = Environment.getExternalStoragePublicDirectory(type)
                if (dir.exists()) list.add(label to dir)
            }
        }
        list.add("Vault" to workspaceRoot)
        list.add("Models" to modelsDir)
        return list
    }

    fun toFileEntry(file: File, tags: List<String> = emptyList(), summary: String? = null): FileEntry {
        val ext = if (file.isDirectory) "" else file.extension.lowercase()
        val childrenCount = if (file.isDirectory) file.list()?.size ?: 0 else 0
        return FileEntry(
            path = file.absolutePath,
            name = file.name,
            extension = ext,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            lastModified = file.lastModified(),
            isDirectory = file.isDirectory,
            isHidden = file.isHidden || file.name.startsWith("."),
            category = if (file.isDirectory) FileCategory.ALL else FileClassifier.categorize(ext),
            mimeType = if (file.isDirectory) "inode/directory" else FileClassifier.guessMimeType(ext),
            parentPath = file.parentFile?.absolutePath ?: file.absolutePath,
            childCount = childrenCount,
            canRead = file.canRead(),
            canWrite = file.canWrite(),
            aiTags = tags,
            aiSummary = summary
        )
    }

    suspend fun listDirectory(
        directory: File,
        showHidden: Boolean,
        sortOption: SortOption,
        sortOrder: SortOrder,
        categoryFilter: FileCategory = FileCategory.ALL,
        nameFilter: String = "",
        metadataProvider: ((String) -> Pair<List<String>, String?>)? = null
    ): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!directory.exists() || !directory.isDirectory) {
                throw IllegalArgumentException("Folder not accessible: ${directory.absolutePath}")
            }
            val raw = directory.listFiles() ?: emptyArray()
            val query = nameFilter.trim().lowercase()

            val mapped = raw.asSequence()
                .filter { showHidden || (!it.isHidden && !it.name.startsWith(".")) }
                .map { f ->
                    val meta = metadataProvider?.invoke(f.absolutePath)
                    toFileEntry(f, meta?.first ?: emptyList(), meta?.second)
                }
                .filter { entry ->
                    if (categoryFilter == FileCategory.ALL) true
                    else entry.isDirectory || entry.category == categoryFilter
                }
                .filter { entry ->
                    query.isEmpty() || entry.name.lowercase().contains(query) ||
                        entry.aiTags.any { it.lowercase().contains(query) }
                }
                .toList()

            val comparator = when (sortOption) {
                SortOption.NAME -> compareBy<FileEntry> { it.name.lowercase() }
                SortOption.DATE -> compareBy<FileEntry> { it.lastModified }
                SortOption.SIZE -> compareBy<FileEntry> { if (it.isDirectory) -1L else it.sizeBytes }
                SortOption.TYPE -> compareBy<FileEntry> { it.extension }.thenBy { it.name.lowercase() }
            }

            val finalComparator = compareByDescending<FileEntry> { it.isDirectory }.then(
                if (sortOrder == SortOrder.ASC) comparator else comparator.reversed()
            )
            mapped.sortedWith(finalComparator)
        }
    }

    suspend fun createFolder(parentDir: File, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = name.trim()
            require(clean.isNotEmpty() && !clean.contains(File.separator)) { "Invalid folder name" }
            val target = File(parentDir, clean)
            if (target.exists()) throw IllegalStateException("A file or folder named '$clean' already exists.")
            if (!target.mkdirs()) throw IllegalStateException("Could not create folder '$clean'.")
            target
        }
    }

    suspend fun createTextFile(parentDir: File, name: String, initialContent: String = ""): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = name.trim()
                require(clean.isNotEmpty() && !clean.contains(File.separator)) { "Invalid file name" }
                val target = File(parentDir, clean)
                if (target.exists()) throw IllegalStateException("'$clean' already exists.")
                target.writeText(initialContent, Charsets.UTF_8)
                target
            }
        }

    suspend fun rename(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim()
            require(clean.isNotEmpty() && !clean.contains(File.separator)) { "Invalid name" }
            val source = File(path)
            if (!source.exists()) throw IllegalArgumentException("File not found")
            val target = File(source.parentFile, clean)
            if (target.exists() && target.absolutePath != source.absolutePath) {
                throw IllegalStateException("'$clean' already exists in this folder.")
            }
            if (!source.renameTo(target)) {
                throw IllegalStateException("Rename failed for '${source.name}'.")
            }
            target
        }
    }

    suspend fun copyOrMove(
        sourcePaths: List<String>,
        destinationDir: File,
        isMove: Boolean,
        conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            var affected = 0
            for (srcPath in sourcePaths) {
                val src = File(srcPath)
                if (!src.exists()) continue
                if (src.isDirectory && destinationDir.canonicalPath.startsWith(src.canonicalPath)) {
                    throw IllegalArgumentException("Cannot move or copy '${src.name}' into itself.")
                }
                var target = File(destinationDir, src.name)
                if (target.exists()) {
                    when (conflictPolicy) {
                        ConflictPolicy.SKIP -> continue
                        ConflictPolicy.KEEP_BOTH -> target = FileClassifier.resolveUniqueTarget(destinationDir, src.name)
                        ConflictPolicy.REPLACE -> {
                            if (target.canonicalPath == src.canonicalPath) continue
                            if (target.isDirectory) target.deleteRecursively() else target.delete()
                        }
                    }
                }
                if (isMove) {
                    val renamed = src.renameTo(target)
                    if (!renamed) {
                        if (src.isDirectory) {
                            src.copyRecursively(target, overwrite = true)
                            src.deleteRecursively()
                        } else {
                            src.copyTo(target, overwrite = true)
                            src.delete()
                        }
                    }
                } else {
                    if (src.isDirectory) {
                        src.copyRecursively(target, overwrite = true)
                    } else {
                        src.copyTo(target, overwrite = true)
                    }
                }
                affected++
            }
            affected
        }
    }

    suspend fun moveToTrash(paths: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = loadTrashManifest().toMutableList()
            var moved = 0
            for (path in paths) {
                val src = File(path)
                if (!src.exists()) continue
                val id = UUID.randomUUID().toString()
                val dest = File(trashDir, "${id}_${src.name}")
                val size = if (src.isDirectory) computeFolderStats(src).second else src.length()
                val ok = src.renameTo(dest) || runCatching {
                    if (src.isDirectory) {
                        src.copyRecursively(dest, overwrite = true)
                        src.deleteRecursively()
                    } else {
                        src.copyTo(dest, overwrite = true)
                        src.delete()
                    }
                }.getOrDefault(false)
                if (ok) {
                    entries.add(
                        TrashEntry(
                            id = id,
                            name = src.name,
                            originalPath = src.absolutePath,
                            trashPath = dest.absolutePath,
                            sizeBytes = size,
                            deletedAt = System.currentTimeMillis(),
                            isDirectory = dest.isDirectory
                        )
                    )
                    moved++
                }
            }
            saveTrashManifest(entries)
            moved
        }
    }

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        loadTrashManifest().filter { File(it.trashPath).exists() }.sortedByDescending { it.deletedAt }
    }

    suspend fun restoreFromTrash(entry: TrashEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trashed = File(entry.trashPath)
            if (!trashed.exists()) throw IllegalStateException("Trashed item missing.")
            val original = File(entry.originalPath)
            val parent = original.parentFile ?: workspaceRoot
            parent.mkdirs()
            val target = FileClassifier.resolveUniqueTarget(parent, original.name)
            val restored = trashed.renameTo(target) || run {
                if (trashed.isDirectory) {
                    trashed.copyRecursively(target, overwrite = true)
                    trashed.deleteRecursively()
                } else {
                    trashed.copyTo(target, overwrite = true)
                    trashed.delete()
                }
            }
            if (!restored) throw IllegalStateException("Could not restore '${entry.name}'.")
            val updated = loadTrashManifest().filterNot { it.id == entry.id }
            saveTrashManifest(updated)
            target
        }
    }

    suspend fun deletePermanently(paths: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (path in paths) {
                val f = File(path)
                if (!f.exists()) continue
                val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (ok) count++
            }
            count
        }
    }

    suspend fun deleteTrashItemPermanently(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(entry.trashPath)
            if (f.exists()) {
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }
            saveTrashManifest(loadTrashManifest().filterNot { it.id == entry.id })
        }
    }

    suspend fun emptyTrash(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val items = loadTrashManifest()
            var count = 0
            for (item in items) {
                val f = File(item.trashPath)
                if (f.exists()) {
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                    count++
                }
            }
            saveTrashManifest(emptyList())
            count
        }
    }

    suspend fun readTextFile(path: String, maxChars: Int = 200_000): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (!file.exists() || !file.isFile) throw IllegalArgumentException("File not found")
            TextAndHashUtils.readTextBounded(file, maxChars)
        }
    }

    suspend fun writeTextFile(path: String, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(path).writeText(content, Charsets.UTF_8)
        }
    }

    suspend fun compressToZip(sourcePaths: List<String>, outputZip: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = if (outputZip.exists()) {
                FileClassifier.resolveUniqueTarget(outputZip.parentFile ?: workspaceRoot, outputZip.name)
            } else {
                outputZip
            }
            ZipOutputStream(BufferedOutputStream(FileOutputStream(target))).use { zos ->
                for (path in sourcePaths) {
                    val file = File(path)
                    if (!file.exists()) continue
                    if (file.isDirectory) {
                        addFolderToZip(file, file.name, zos)
                    } else {
                        addFileToZip(file, file.name, zos)
                    }
                }
            }
            target
        }
    }

    private fun addFolderToZip(folder: File, baseName: String, zos: ZipOutputStream) {
        val children = folder.listFiles() ?: return
        if (children.isEmpty()) {
            zos.putNextEntry(ZipEntry("$baseName/"))
            zos.closeEntry()
            return
        }
        for (child in children) {
            val entryName = "$baseName/${child.name}"
            if (child.isDirectory) {
                addFolderToZip(child, entryName, zos)
            } else {
                addFileToZip(child, entryName, zos)
            }
        }
    }

    private fun addFileToZip(file: File, entryName: String, zos: ZipOutputStream) {
        zos.putNextEntry(ZipEntry(entryName))
        BufferedInputStream(FileInputStream(file)).use { input ->
            input.copyTo(zos, bufferSize = 16 * 1024)
        }
        zos.closeEntry()
    }

    suspend fun inspectZip(zipPath: String): Result<List<ZipItemEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = mutableListOf<ZipItemEntry>()
            ZipFile(zipPath).use { zip ->
                val e = zip.entries()
                while (e.hasMoreElements() && entries.size < 300) {
                    val item = e.nextElement()
                    entries.add(
                        ZipItemEntry(
                            name = item.name,
                            sizeBytes = item.size.coerceAtLeast(0),
                            compressedBytes = item.compressedSize.coerceAtLeast(0),
                            isDirectory = item.isDirectory
                        )
                    )
                }
            }
            entries.sortedWith(compareByDescending<ZipItemEntry> { it.isDirectory }.thenBy { it.name })
        }
    }

    suspend fun extractZip(zipPath: String, destinationDir: File): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            destinationDir.mkdirs()
            var extracted = 0
            ZipInputStream(BufferedInputStream(FileInputStream(zipPath))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!FileClassifier.isSafeZipEntryPath(destinationDir, entry.name)) {
                        throw SecurityException("Blocked unsafe zip entry path: ${entry.name}")
                    }
                    val target = File(destinationDir, entry.name)
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(target)).use { out ->
                            zis.copyTo(out, bufferSize = 16 * 1024)
                        }
                        extracted++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            extracted
        }
    }

    suspend fun getFileProperties(path: String): Result<FileProperties> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (!file.exists()) throw IllegalArgumentException("File not found")
            val entry = toFileEntry(file)
            val perms = buildString {
                append(if (file.isDirectory) 'd' else '-')
                append(if (file.canRead()) 'r' else '-')
                append(if (file.canWrite()) 'w' else '-')
                append(if (file.canExecute()) 'x' else '-')
            }
            val sha = if (file.isFile && file.length() <= 250L * 1024L * 1024L) {
                runCatching { TextAndHashUtils.computeSha256(file) }.getOrNull()
            } else null
            val (folderFiles, folderBytes) = if (file.isDirectory) computeFolderStats(file) else (0 to 0L)
            FileProperties(
                entry = entry,
                sha256 = sha,
                permissions = perms,
                absolutePath = file.absolutePath,
                folderFileCount = folderFiles,
                folderTotalBytes = folderBytes
            )
        }
    }

    suspend fun collectAllFiles(
        rootDir: File,
        includeHidden: Boolean = false,
        maxFiles: Int = 5_000,
        maxDepth: Int = 8
    ): List<File> = withContext(Dispatchers.IO) {
        val result = mutableListOf<File>()
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || result.size >= maxFiles) return
            val name = dir.name
            if (!includeHidden && name.startsWith(".") && dir != rootDir) return
            if (dir.absolutePath.contains("/Android/data") || dir.absolutePath.contains("/Android/obb")) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (result.size >= maxFiles) return
                if (!includeHidden && child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    result.add(child)
                }
            }
        }
        walk(rootDir, 0)
        result
    }

    suspend fun analyzeStorage(rootDir: File): StorageBreakdown = withContext(Dispatchers.IO) {
        val statFs = runCatching { StatFs(rootDir.absolutePath) }.getOrNull()
        val total = statFs?.totalBytes ?: 0L
        val free = statFs?.availableBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)

        val files = collectAllFiles(rootDir, includeHidden = false, maxFiles = 6_000)
        val entries = files.map { toFileEntry(it) }
        val byCat = entries
            .groupBy { it.category }
            .map { (cat, list) ->
                StorageCategoryStat(
                    category = cat,
                    fileCount = list.size,
                    totalBytes = list.sumOf { it.sizeBytes }
                )
            }
            .sortedByDescending { it.totalBytes }

        val largest = entries.sortedByDescending { it.sizeBytes }.take(15)
        val ninetyDaysAgo = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
        val stale = entries
            .filter { it.lastModified in 1 until ninetyDaysAgo && it.sizeBytes >= 256L * 1024L }
            .sortedByDescending { it.sizeBytes }
            .take(20)

        StorageBreakdown(
            totalBytes = total,
            usedBytes = used,
            freeBytes = free,
            scannedBytes = entries.sumOf { it.sizeBytes },
            scannedFileCount = entries.size,
            byCategory = byCat,
            largestFiles = largest,
            staleFiles = stale
        )
    }

    suspend fun findDuplicates(rootDir: File): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val files = collectAllFiles(rootDir, includeHidden = false, maxFiles = 5_000)
            .filter { it.length() > 0L }

        // Phase 1: exact file size grouping
        val bySize = files.groupBy { it.length() }.filterValues { it.size > 1 }
        val groups = mutableListOf<DuplicateGroup>()

        for ((size, sameSize) in bySize) {
            // Phase 2: partial hash on first 64 KB
            val byPartial = sameSize.groupBy { file ->
                runCatching { TextAndHashUtils.computeSha256(file, maxBytes = 65_536L) }.getOrDefault("")
            }.filter { (hash, list) -> hash.isNotEmpty() && list.size > 1 }

            for ((_, candidates) in byPartial) {
                // Phase 3: full SHA-256 verification
                val byFull = if (size <= 65_536L) {
                    mapOf(TextAndHashUtils.computeSha256(candidates.first()) to candidates)
                } else {
                    candidates.groupBy { file ->
                        runCatching { TextAndHashUtils.computeSha256(file) }.getOrDefault("")
                    }.filter { (hash, list) -> hash.isNotEmpty() && list.size > 1 }
                }
                for ((fullHash, dupFiles) in byFull) {
                    groups.add(
                        DuplicateGroup(
                            hash = fullHash,
                            sizeBytes = size,
                            files = dupFiles.map { toFileEntry(it) }.sortedByDescending { it.lastModified }
                        )
                    )
                }
            }
        }
        groups.sortedByDescending { it.totalWastedBytes }
    }

    suspend fun organizeDirectoryByType(dir: File): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile && !it.isHidden && !it.name.startsWith(".") }
                ?: return@runCatching 0
            var moved = 0
            for (file in files) {
                val category = FileClassifier.categorize(file.extension)
                val targetFolder = File(dir, FileClassifier.categoryFolderName(category))
                targetFolder.mkdirs()
                val target = FileClassifier.resolveUniqueTarget(targetFolder, file.name)
                if (file.renameTo(target)) moved++
            }
            moved
        }
    }

    suspend fun seedSampleWorkspaceIfEmpty(): Boolean = withContext(Dispatchers.IO) {
        val existing = workspaceRoot.listFiles() ?: emptyArray()
        if (existing.isNotEmpty()) return@withContext false

        val notesDir = File(workspaceRoot, "Notes").apply { mkdirs() }
        val projectsDir = File(workspaceRoot, "Projects").apply { mkdirs() }
        val downloadsDir = File(workspaceRoot, "Downloads").apply { mkdirs() }
        val financeDir = File(workspaceRoot, "Finance").apply { mkdirs() }

        File(notesDir, "Q1_Product_Roadmap.md").writeText(
            """
            # Q1 Product Roadmap — LocalVault AI

            ## Priorities
            1. Ship offline full-text indexing with instant BM25 snippet ranking across Markdown, PDF, DOCX, and source code.
            2. Integrate LiteRT-LM on-device inference (Qwen3-0.6B and Gemma 4 E2B) with optional GPU OpenCL acceleration.
            3. Add safe AI-assisted file actions with explicit user confirmation before moving, renaming, or trashing files.
            4. Build exact SHA-256 duplicate detection and stale file cleanup in the Storage Analyzer.

            ## Deadlines
            - Beta testing freeze: January 18, 2027
            - Security review (Zip-Slip & path traversal): January 25, 2027
            - Public v1.0 release: February 5, 2027

            ## Open Questions
            - Should batch auto-tagging run automatically when charging or on-demand?
            - Add support for AES-256 encrypted vaults in v1.2.
            """.trimIndent()
        )

        File(notesDir, "Meeting_Notes_Design_Sync.txt").writeText(
            """
            Design Sync Summary — December 22, 2026
            Attendees: Maya, Tariq, Jeeva, Lin

            Key Decisions:
            - Keep the bottom navigation minimal: Files, AI Assistant, Tools, Settings.
            - Show a translucent storage status badge and model readiness indicator in the AI header.
            - Every AI-proposed move, rename, or delete MUST render as a preview confirmation card. Never execute silently.
            - Provide a built-in Recycle Bin so accidental cleanups can be restored cleanly.

            Action Items:
            - Tariq: Benchmark Qwen3-0.6B token speed on Snapdragon 8 Gen 3 CPU vs GPU.
            - Maya: Refine category accent colors for dark mode contrast (WCAG AA).
            - Jeeva: Add SHA-256 verification inside File Properties sheet.
            """.trimIndent()
        )

        File(financeDir, "2026_Travel_Expenses.csv").writeText(
            """
            Date,Category,Vendor,Amount_AED,Notes
            2026-10-04,Flight,Emirates,2480.00,Round trip Dubai to London
            2026-10-05,Hotel,Premier Inn,1320.00,4 nights near Waterloo
            2026-10-06,Transit,TfL Oyster,145.50,Underground & rail passes
            2026-10-07,Meals,Dishoom,210.00,Team dinner
            2026-11-12,Conference,Droidcon Pass,980.00,Early bird ticket
            2026-11-13,Equipment,Anker Store,189.00,USB-C PD power bank for field testing
            """.trimIndent()
        )

        File(financeDir, "Hardware_Budget_2027.txt").writeText(
            """
            Hardware & Testing Device Budget (2027)
            - Pixel 9a test device (8 GB RAM, CPU/GPU validation): 1,850 AED
            - Mid-range Android 14 device (6 GB RAM, low-memory LLM fallback): 920 AED
            - USB-C NVMe backup enclosure (2 TB): 410 AED
            - Total approved budget: 3,180 AED

            Note: All LLM inference must fit comfortably within 2.5 GB active RAM on 6-8 GB devices.
            """.trimIndent()
        )

        File(projectsDir, "cleanup_script.py").writeText(
            """
            \"\"\"Utility to report oversized temporary files locally.\"\"\"
            from pathlib import Path

            def find_large_files(root: str, min_mb: int = 50):
                threshold = min_mb * 1024 * 1024
                results = []
                for path in Path(root).rglob("*"):
                    if path.is_file() and path.stat().st_size >= threshold:
                        results.append((path.name, round(path.stat().st_size / (1024 * 1024), 1)))
                return sorted(results, key=lambda item: item[1], reverse=True)

            if __name__ == "__main__":
                for name, size_mb in find_large_files("."):
                    print(f"{name}: {size_mb} MB")
            """.trimIndent()
        )

        File(projectsDir, "app_config.json").writeText(
            """
            {
              "appName": "LocalVault AI",
              "offlineOnly": true,
              "defaultBackend": "CPU",
              "recommendedModels": [
                "Qwen3-0.6B.litertlm",
                "gemma-4-E2B-it.litertlm"
              ],
              "indexer": {
                "maxFileChars": 24000,
                "enableDocxExtraction": true,
                "enablePdfTextScan": true
              }
            }
            """.trimIndent()
        )

        val duplicateContent = """
            Project Alpha Checklist
            - Verify offline encryption keys
            - Confirm backup archive integrity with SHA-256
            - Review permissions manifest before Play Store submission
        """.trimIndent()
        File(downloadsDir, "Project_Alpha_Checklist.txt").writeText(duplicateContent)
        File(notesDir, "Project_Alpha_Checklist_copy.txt").writeText(duplicateContent)

        val archiveTarget = File(downloadsDir, "sample_backup.zip")
        compressToZip(
            listOf(
                File(notesDir, "Meeting_Notes_Design_Sync.txt").absolutePath,
                File(projectsDir, "app_config.json").absolutePath
            ),
            archiveTarget
        )

        true
    }

    private fun computeFolderStats(folder: File): Pair<Int, Long> {
        var files = 0
        var bytes = 0L
        fun walk(dir: File, depth: Int) {
            if (depth > 8) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.isDirectory) walk(child, depth + 1)
                else {
                    files++
                    bytes += child.length()
                }
            }
        }
        walk(folder, 0)
        return files to bytes
    }

    private fun loadTrashManifest(): List<TrashEntry> {
        if (!trashManifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(trashManifestFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        TrashEntry(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            originalPath = obj.getString("originalPath"),
                            trashPath = obj.getString("trashPath"),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            deletedAt = obj.optLong("deletedAt", 0L),
                            isDirectory = obj.optBoolean("isDirectory", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveTrashManifest(entries: List<TrashEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("name", e.name)
                    put("originalPath", e.originalPath)
                    put("trashPath", e.trashPath)
                    put("sizeBytes", e.sizeBytes)
                    put("deletedAt", e.deletedAt)
                    put("isDirectory", e.isDirectory)
                }
            )
        }
        trashManifestFile.writeText(arr.toString(), Charsets.UTF_8)
    }
}
