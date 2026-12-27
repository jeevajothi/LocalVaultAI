package com.localvault.ai.data.storage

import com.localvault.ai.data.model.FileCategory
import java.io.File
import java.util.Locale

object FileClassifier {

    private val docExtensions = setOf(
        "pdf", "doc", "docx", "odt", "rtf", "txt", "md", "markdown",
        "csv", "tsv", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "epub"
    )
    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "raw", "dng", "tiff"
    )
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "3gp", "flv", "m4v", "ts"
    )
    private val audioExtensions = setOf(
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "mid"
    )
    private val codeExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "c", "cpp", "h", "hpp",
        "cs", "go", "rs", "rb", "php", "swift", "dart", "sql", "json", "xml",
        "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "gradle", "sh",
        "bash", "zsh", "html", "htm", "css", "scss", "log", "env"
    )
    private val archiveExtensions = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "zst"
    )
    private val apkExtensions = setOf("apk", "apks", "xapk", "aab")

    val textReadableExtensions: Set<String> = codeExtensions + setOf(
        "txt", "md", "markdown", "csv", "tsv", "srt", "vtt", "tex", "rst"
    )

    val indexableExtensions: Set<String> = textReadableExtensions + setOf("docx", "epub", "odt", "pdf")

    fun categorize(extension: String): FileCategory {
        val ext = extension.lowercase(Locale.ROOT)
        return when {
            ext in docExtensions -> FileCategory.DOCUMENTS
            ext in imageExtensions -> FileCategory.IMAGES
            ext in videoExtensions -> FileCategory.VIDEO
            ext in audioExtensions -> FileCategory.AUDIO
            ext in codeExtensions -> FileCategory.CODE
            ext in archiveExtensions -> FileCategory.ARCHIVES
            ext in apkExtensions -> FileCategory.APKS
            else -> FileCategory.OTHER
        }
    }

    fun isTextEditable(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in textReadableExtensions

    fun isImage(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in imageExtensions && extension.lowercase(Locale.ROOT) != "svg"

    fun isZip(extension: String): Boolean {
        val ext = extension.lowercase(Locale.ROOT)
        return ext == "zip" || ext == "jar" || ext == "cbz" || ext == "epub"
    }

    fun guessMimeType(extension: String): String {
        return when (extension.lowercase(Locale.ROOT)) {
            "txt", "log", "md", "markdown", "ini", "cfg", "properties", "yaml", "yml", "toml" -> "text/plain"
            "html", "htm" -> "text/html"
            "css", "scss" -> "text/css"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "epub" -> "application/epub+zip"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "zip" -> "application/zip"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "apk" -> "application/vnd.android.package-archive"
            "kt", "java", "py", "js", "ts", "c", "cpp", "rs", "go", "sh", "sql" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    fun resolveUniqueTarget(directory: File, desiredName: String): File {
        var candidate = File(directory, desiredName)
        if (!candidate.exists()) return candidate
        val dotIndex = desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun isSafeZipEntryPath(destDir: File, entryName: String): Boolean {
        val destCanonical = destDir.canonicalPath
        val targetCanonical = File(destDir, entryName).canonicalPath
        return targetCanonical == destCanonical ||
            targetCanonical.startsWith(destCanonical + File.separator)
    }

    fun categoryFolderName(category: FileCategory): String {
        return when (category) {
            FileCategory.DOCUMENTS -> "Documents"
            FileCategory.IMAGES -> "Images"
            FileCategory.VIDEO -> "Videos"
            FileCategory.AUDIO -> "Audio"
            FileCategory.CODE -> "Code"
            FileCategory.ARCHIVES -> "Archives"
            FileCategory.APKS -> "Installers"
            FileCategory.OTHER, FileCategory.ALL -> "Other"
        }
    }
}
