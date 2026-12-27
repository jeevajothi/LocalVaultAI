package com.localvault.ai.data.index

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.localvault.ai.data.model.BookmarkEntry
import com.localvault.ai.data.model.ChatMessage
import com.localvault.ai.data.model.IndexStats
import com.localvault.ai.data.model.IndexedDocSummary
import com.localvault.ai.data.model.MessageRole
import com.localvault.ai.data.model.SearchResult
import com.localvault.ai.data.storage.FileClassifier
import com.localvault.ai.data.storage.FileRepository
import com.localvault.ai.data.storage.TextAndHashUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

class FileSearchDatabase(
    context: Context,
    private val fileRepository: FileRepository
) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE indexed_files (
                path TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                extension TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                last_modified INTEGER NOT NULL,
                char_count INTEGER NOT NULL,
                extracted_text TEXT NOT NULL,
                keywords TEXT NOT NULL,
                summary TEXT NOT NULL,
                tags TEXT NOT NULL,
                indexed_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE VIRTUAL TABLE files_fts USING fts4(
                path,
                name,
                extracted_text,
                keywords,
                tags
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                path TEXT UNIQUE NOT NULL,
                icon_key TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE chat_history (
                id TEXT PRIMARY KEY,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                engine_label TEXT NOT NULL,
                referenced_paths TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS files_fts")
        db.execSQL("DROP TABLE IF EXISTS indexed_files")
        db.execSQL("DROP TABLE IF EXISTS bookmarks")
        db.execSQL("DROP TABLE IF EXISTS chat_history")
        onCreate(db)
    }

    suspend fun indexDirectory(
        rootDir: File,
        onProgress: ((indexed: Int, total: Int, currentName: String) -> Unit)? = null
    ): IndexStats = withContext(Dispatchers.IO) {
        val candidates = fileRepository.collectAllFiles(rootDir, includeHidden = false, maxFiles = 2_500)
            .filter { file ->
                val ext = file.extension.lowercase()
                ext in FileClassifier.indexableExtensions && file.length() in 1L..(12L * 1024L * 1024L)
            }

        val db = writableDatabase
        val existingMeta = mutableMapOf<String, Pair<Long, Long>>()
        db.rawQuery("SELECT path, last_modified, size_bytes FROM indexed_files", null).use { cursor ->
            while (cursor.moveToNext()) {
                existingMeta[cursor.getString(0)] = cursor.getLong(1) to cursor.getLong(2)
            }
        }

        val livePaths = candidates.map { it.absolutePath }.toSet()
        val stalePaths = existingMeta.keys.filter { it !in livePaths && it.startsWith(rootDir.absolutePath) }
        if (stalePaths.isNotEmpty()) {
            db.beginTransaction()
            try {
                for (path in stalePaths) {
                    db.delete("indexed_files", "path = ?", arrayOf(path))
                    db.delete("files_fts", "path = ?", arrayOf(path))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        val now = System.currentTimeMillis()
        candidates.forEachIndexed { idx, file ->
            onProgress?.invoke(idx + 1, candidates.size, file.name)
            val prev = existingMeta[file.absolutePath]
            if (prev != null && prev.first == file.lastModified() && prev.second == file.length()) {
                return@forEachIndexed
            }
            val extracted = TextAndHashUtils.extractText(file, maxChars = 24_000)
            val keywords = TextAndHashUtils.extractKeywords("${file.nameWithoutExtension} $extracted", limit = 8)
            val summary = TextAndHashUtils.extractiveSummary(extracted, maxSentences = 3, maxChars = 360)
            val autoTags = buildList {
                add(FileClassifier.categoryFolderName(FileClassifier.categorize(file.extension)))
                keywords.take(2).forEach { kw -> add(kw) }
            }.distinct()

            val keywordsStr = keywords.joinToString(", ")
            val tagsStr = autoTags.joinToString(", ")

            db.beginTransaction()
            try {
                val cv = ContentValues().apply {
                    put("path", file.absolutePath)
                    put("name", file.name)
                    put("extension", file.extension.lowercase())
                    put("size_bytes", file.length())
                    put("last_modified", file.lastModified())
                    put("char_count", extracted.length)
                    put("extracted_text", extracted)
                    put("keywords", keywordsStr)
                    put("summary", summary)
                    put("tags", tagsStr)
                    put("indexed_at", now)
                }
                db.insertWithOnConflict("indexed_files", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                db.delete("files_fts", "path = ?", arrayOf(file.absolutePath))
                val ftsCv = ContentValues().apply {
                    put("path", file.absolutePath)
                    put("name", file.name)
                    put("extracted_text", extracted)
                    put("keywords", keywordsStr)
                    put("tags", tagsStr)
                }
                db.insert("files_fts", null, ftsCv)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        getIndexStats()
    }

    suspend fun search(query: String, limit: Int = 20): List<SearchResult> = withContext(Dispatchers.IO) {
        val terms = TextAndHashUtils.tokenize(query).take(8)
        if (terms.isEmpty()) return@withContext emptyList()
        val ftsQuery = terms.joinToString(" OR ") { term ->
            val sanitized = term.replace(Regex("[^\\p{L}\\p{N}_]"), "")
            "$sanitized*"
        }.trim()
        if (ftsQuery.isBlank() || ftsQuery == "*") return@withContext emptyList()

        val db = readableDatabase
        val results = mutableListOf<SearchResult>()
        val sql = """
            SELECT f.path, f.name, f.extracted_text, f.keywords, f.summary, f.tags
            FROM files_fts
            INNER JOIN indexed_files f ON files_fts.path = f.path
            WHERE files_fts MATCH ?
            LIMIT ?
        """.trimIndent()

        runCatching {
            db.rawQuery(sql, arrayOf(ftsQuery, (limit * 2).toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    val path = cursor.getString(0)
                    val file = File(path)
                    if (!file.exists()) continue
                    val name = cursor.getString(1)
                    val text = cursor.getString(2)
                    val keywords = cursor.getString(3)
                    val summary = cursor.getString(4)
                    val tags = cursor.getString(5).split(",").map { it.trim() }.filter { it.isNotEmpty() }

                    val nameLower = name.lowercase()
                    val textLower = text.lowercase()
                    val tagsLower = tags.joinToString(" ").lowercase()

                    var score = 0.0
                    var matchedInContent = false
                    var matchedInName = false
                    for (term in terms) {
                        val t = term.lowercase()
                        if (nameLower.contains(t)) {
                            score += 5.0
                            matchedInName = true
                        }
                        if (tagsLower.contains(t)) score += 3.0
                        if (keywords.lowercase().contains(t)) score += 2.5
                        val hits = countOccurrences(textLower, t, maxHits = 12)
                        if (hits > 0) {
                            score += 1.0 + kotlin.math.ln(1.0 + hits)
                            matchedInContent = true
                        }
                    }

                    val snippet = if (text.isNotBlank()) {
                        TextAndHashUtils.buildSnippet(text, terms)
                    } else summary

                    val matchedBy = when {
                        matchedInName && matchedInContent -> "Name & content"
                        matchedInName -> "Filename"
                        else -> "Content match"
                    }

                    results.add(
                        SearchResult(
                            entry = fileRepository.toFileEntry(file, tags, summary.ifBlank { null }),
                            snippet = snippet,
                            score = score,
                            matchedBy = matchedBy
                        )
                    )
                }
            }
        }
        results.sortedByDescending { it.score }.take(limit)
    }

    suspend fun getTopContextDocuments(query: String, maxChars: Int = 4500, limit: Int = 4): List<IndexedDocSummary> =
        withContext(Dispatchers.IO) {
            val hits = search(query, limit = limit)
            val docs = if (hits.isNotEmpty()) {
                hits.mapNotNull { getDocumentByPath(it.entry.path) }
            } else {
                listIndexedDocuments(limit = limit)
            }
            var budget = maxChars
            val selected = mutableListOf<IndexedDocSummary>()
            for (doc in docs) {
                if (budget <= 200) break
                selected.add(doc)
                budget -= minOf(doc.charCount, 1200)
            }
            selected
        }

    fun getExtractedTextForPath(path: String, maxChars: Int = 3500): String {
        readableDatabase.rawQuery(
            "SELECT extracted_text FROM indexed_files WHERE path = ?",
            arrayOf(path)
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0).take(maxChars)
        }
        val file = File(path)
        return if (file.exists() && file.isFile) TextAndHashUtils.extractText(file, maxChars) else ""
    }

    fun getMetadataForPath(path: String): Pair<List<String>, String?>? {
        readableDatabase.rawQuery(
            "SELECT tags, summary FROM indexed_files WHERE path = ?",
            arrayOf(path)
        ).use { c ->
            if (c.moveToFirst()) {
                val tags = c.getString(0).split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val summary = c.getString(1).takeIf { it.isNotBlank() }
                return tags to summary
            }
        }
        return null
    }

    fun getDocumentByPath(path: String): IndexedDocSummary? {
        readableDatabase.rawQuery(
            """
            SELECT path, name, extension, size_bytes, last_modified, char_count, keywords, summary, tags
            FROM indexed_files WHERE path = ?
            """.trimIndent(),
            arrayOf(path)
        ).use { c ->
            if (!c.moveToFirst()) return null
            return IndexedDocSummary(
                path = c.getString(0),
                name = c.getString(1),
                extension = c.getString(2),
                sizeBytes = c.getLong(3),
                lastModified = c.getLong(4),
                charCount = c.getInt(5),
                keywords = c.getString(6).split(",").map { it.trim() }.filter { it.isNotEmpty() },
                summary = c.getString(7),
                tags = c.getString(8).split(",").map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
    }

    suspend fun listIndexedDocuments(limit: Int = 50): List<IndexedDocSummary> = withContext(Dispatchers.IO) {
        val list = mutableListOf<IndexedDocSummary>()
        readableDatabase.rawQuery(
            """
            SELECT path, name, extension, size_bytes, last_modified, char_count, keywords, summary, tags
            FROM indexed_files ORDER BY last_modified DESC LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    IndexedDocSummary(
                        path = c.getString(0),
                        name = c.getString(1),
                        extension = c.getString(2),
                        sizeBytes = c.getLong(3),
                        lastModified = c.getLong(4),
                        charCount = c.getInt(5),
                        keywords = c.getString(6).split(",").map { it.trim() }.filter { it.isNotEmpty() },
                        summary = c.getString(7),
                        tags = c.getString(8).split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    )
                )
            }
        }
        list
    }

    suspend fun updateTagsAndSummary(path: String, tags: List<String>, summary: String? = null) =
        withContext(Dispatchers.IO) {
            val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
            val cv = ContentValues().apply {
                put("tags", cleanTags)
                if (summary != null) put("summary", summary)
            }
            val updated = writableDatabase.update("indexed_files", cv, "path = ?", arrayOf(path))
            if (updated > 0) {
                val ftsCv = ContentValues().apply { put("tags", cleanTags) }
                writableDatabase.update("files_fts", ftsCv, "path = ?", arrayOf(path))
            }
        }

    suspend fun getIndexStats(): IndexStats = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(char_count), 0), COALESCE(MAX(indexed_at), 0) FROM indexed_files",
            null
        ).use { c ->
            if (!c.moveToFirst()) return@withContext IndexStats()
            val count = c.getInt(0)
            val totalChars = c.getLong(1)
            val last = c.getLong(2)
            val tagged = readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM indexed_files WHERE LENGTH(TRIM(tags)) > 0",
                null
            ).use { tc -> if (tc.moveToFirst()) tc.getInt(0) else 0 }
            IndexStats(count, totalChars, tagged, last)
        }
    }

    suspend fun clearIndex() = withContext(Dispatchers.IO) {
        writableDatabase.delete("indexed_files", null, null)
        writableDatabase.delete("files_fts", null, null)
    }

    // Bookmarks
    suspend fun getBookmarks(): List<BookmarkEntry> = withContext(Dispatchers.IO) {
        val list = mutableListOf<BookmarkEntry>()
        readableDatabase.rawQuery("SELECT id, name, path, icon_key FROM bookmarks ORDER BY name ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(BookmarkEntry(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)))
            }
        }
        list
    }

    suspend fun addBookmark(name: String, path: String, iconKey: String = "folder") = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("name", name)
            put("path", path)
            put("icon_key", iconKey)
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun removeBookmark(path: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("bookmarks", "path = ?", arrayOf(path))
    }

    // Chat history
    suspend fun saveChatMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        val refJson = JSONArray().apply {
            message.referencedFiles.forEach { put(it.path) }
        }.toString()
        val cv = ContentValues().apply {
            put("id", message.id)
            put("role", message.role.name)
            put("text", message.text)
            put("engine_label", message.engineLabel)
            put("referenced_paths", refJson)
            put("timestamp", message.timestamp)
        }
        writableDatabase.insertWithOnConflict("chat_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun loadChatHistory(limit: Int = 80): List<ChatMessage> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, text, engine_label, referenced_paths, timestamp FROM chat_history ORDER BY timestamp ASC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val paths = runCatching {
                    val arr = JSONArray(c.getString(4))
                    buildList {
                        for (i in 0 until arr.length()) add(arr.getString(i))
                    }
                }.getOrDefault(emptyList())
                val refEntries = paths.mapNotNull { p ->
                    val f = File(p)
                    if (f.exists()) fileRepository.toFileEntry(f) else null
                }
                val role = runCatching { MessageRole.valueOf(c.getString(1)) }.getOrDefault(MessageRole.ASSISTANT)
                list.add(
                    ChatMessage(
                        id = c.getString(0),
                        role = role,
                        text = c.getString(2),
                        referencedFiles = refEntries,
                        timestamp = c.getLong(5),
                        engineLabel = c.getString(3)
                    )
                )
            }
        }
        list
    }

    suspend fun clearChatHistory() = withContext(Dispatchers.IO) {
        writableDatabase.delete("chat_history", null, null)
    }

    private fun countOccurrences(haystack: String, needle: String, maxHits: Int): Int {
        if (needle.isEmpty()) return 0
        var count = 0
        var idx = 0
        while (count < maxHits) {
            val found = haystack.indexOf(needle, idx)
            if (found < 0) break
            count++
            idx = found + needle.length
        }
        return count
    }

    companion object {
        private const val DB_NAME = "localvault_index.db"
        private const val DB_VERSION = 1
    }
}
