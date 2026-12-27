package com.localvault.ai.data.storage

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

object TextAndHashUtils {

    private val stopWords = setOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "from", "are",
        "was", "were", "have", "has", "had", "not", "but", "can", "will", "would",
        "could", "should", "about", "into", "over", "after", "before", "between",
        "under", "there", "their", "them", "they", "what", "when", "where", "which",
        "while", "been", "being", "also", "more", "some", "such", "than", "then",
        "only", "very", "just", "like", "make", "made", "each", "other", "all",
        "any", "our", "out", "use", "used", "using", "how", "why", "who", "its",
        "it", "is", "in", "on", "at", "to", "of", "by", "as", "an", "or", "if",
        "be", "do", "no", "so", "up", "we", "me", "my", "he", "she", "it's", "don't"
    )

    fun computeSha256(file: File, maxBytes: Long = Long.MAX_VALUE): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            var remaining = maxBytes
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                remaining -= read
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun extractText(file: File, maxChars: Int = 24_000): String {
        val ext = file.extension.lowercase()
        return runCatching {
            when {
                ext == "docx" -> extractXmlTextFromZip(file, "word/document.xml", maxChars)
                ext == "odt" -> extractXmlTextFromZip(file, "content.xml", maxChars)
                ext == "epub" -> extractEpubText(file, maxChars)
                ext == "pdf" -> extractBasicPdfText(file, maxChars)
                FileClassifier.isTextEditable(ext) -> readTextBounded(file, maxChars)
                else -> ""
            }
        }.getOrDefault("")
    }

    fun readTextBounded(file: File, maxChars: Int): String {
        val maxBytes = minOf(file.length(), maxChars.toLong() * 3L)
        val bytes = ByteArray(maxBytes.toInt())
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < bytes.size) {
                val read = input.read(bytes, offset, bytes.size - offset)
                if (read <= 0) break
                offset += read
            }
            val text = String(bytes, 0, offset, Charsets.UTF_8)
            return if (text.length > maxChars) text.substring(0, maxChars) else text
        }
    }

    private fun extractXmlTextFromZip(file: File, entryName: String, maxChars: Int): String {
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name.equals(entryName, ignoreCase = true)) {
                    val raw = zip.bufferedReader(Charsets.UTF_8).readText()
                    val cleaned = raw
                        .replace(Regex("</w:p>|</text:p>|<w:br/>"), "\n")
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("&amp;"), "&")
                        .replace(Regex("&lt;"), "<")
                        .replace(Regex("&gt;"), ">")
                        .replace(Regex("&quot;"), "\"")
                        .replace(Regex("[ \\t]+"), " ")
                        .replace(Regex("\\n{3,}"), "\n\n")
                        .trim()
                    return cleaned.take(maxChars)
                }
                entry = zip.nextEntry
            }
        }
        return ""
    }

    private fun extractEpubText(file: File, maxChars: Int): String {
        val sb = StringBuilder()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null && sb.length < maxChars) {
                val lower = entry.name.lowercase()
                if (!entry.isDirectory && (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm"))) {
                    val raw = zip.bufferedReader(Charsets.UTF_8).readText()
                    val stripped = raw
                        .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (stripped.isNotBlank()) {
                        sb.append(stripped).append("\n")
                    }
                }
                entry = zip.nextEntry
            }
        }
        return sb.toString().take(maxChars).trim()
    }

    private fun extractBasicPdfText(file: File, maxChars: Int): String {
        // Lightweight offline extractor for uncompressed PDF text operators (Tj / TJ).
        val bytes = ByteArray(minOf(file.length(), 512_000L).toInt())
        FileInputStream(file).use { input ->
            input.read(bytes)
        }
        val content = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex("\\(([^()\\\\]{2,200})\\)\\s*Tj")
        val sb = StringBuilder()
        for (match in regex.findAll(content)) {
            val token = match.groupValues[1].trim()
            if (token.any { it.isLetterOrDigit() }) {
                sb.append(token).append(' ')
                if (sb.length >= maxChars) break
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim().take(maxChars)
    }

    fun tokenize(text: String): List<String> {
        return text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}_-]+"))
            .filter { it.length >= 2 && it !in stopWords }
    }

    fun extractKeywords(text: String, limit: Int = 8): List<String> {
        val counts = mutableMapOf<String, Int>()
        for (token in tokenize(text)) {
            if (token.length >= 3 && !token.all { it.isDigit() }) {
                counts[token] = (counts[token] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedByDescending { it.value * 10 + minOf(it.key.length, 10) }
            .take(limit)
            .map { it.key }
    }

    fun extractiveSummary(text: String, maxSentences: Int = 3, maxChars: Int = 420): String {
        val normalized = text.replace(Regex("\\r\\n"), "\n").trim()
        if (normalized.isEmpty()) return ""
        val sentences = normalized
            .split(Regex("(?<=[.!?])\\s+|\\n{2,}"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length in 24..320 }
        if (sentences.isEmpty()) {
            return normalized.replace(Regex("\\s+"), " ").take(maxChars)
        }
        if (sentences.size <= maxSentences) {
            return sentences.joinToString(" ").take(maxChars)
        }

        val freq = mutableMapOf<String, Int>()
        sentences.forEach { s ->
            tokenize(s).forEach { freq[it] = (freq[it] ?: 0) + 1 }
        }
        val ranked = sentences.mapIndexed { idx, sentence ->
            val tokens = tokenize(sentence)
            val score = if (tokens.isEmpty()) 0.0 else {
                tokens.sumOf { freq[it] ?: 0 }.toDouble() / tokens.size.toDouble() +
                    (if (idx == 0) 1.5 else 0.0)
            }
            Triple(idx, sentence, score)
        }
            .sortedByDescending { it.third }
            .take(maxSentences)
            .sortedBy { it.first }
            .map { it.second }

        return ranked.joinToString(" ").take(maxChars)
    }

    fun buildSnippet(text: String, queryTerms: List<String>, radius: Int = 90): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return ""
        val lower = clean.lowercase()
        val firstHit = queryTerms
            .mapNotNull { term -> lower.indexOf(term.lowercase()).takeIf { it >= 0 } }
            .minOrNull() ?: 0
        val start = (firstHit - radius / 2).coerceAtLeast(0)
        val end = (firstHit + radius * 2).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return "$prefix${clean.substring(start, end).trim()}$suffix"
    }
}
