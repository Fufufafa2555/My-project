package com.saya.akan.lawan.domain

import java.util.UUID

enum class FileCategory {
  FOLDER,
  APK,
  ARCHIVE,
  DEX,
  NATIVE_LIB,
  CODE,
  SMALI,
  XML_ARSC,
  JSON,
  TEXT,
  IMAGE,
  AUDIO,
  VIDEO,
  PDF,
  DOC_WORD,
  DOC_EXCEL,
  DOC_PPT,
  CERT,
  BINARY,
}

enum class SortField(val label: String) {
  NAME("Name"),
  SIZE("Size"),
  DATE("Date"),
}

enum class SortOrder {
  ASC,
  DESC,
}

enum class FileViewMode {
  LIST,
  GRID,
}

enum class StorageSource {
  LOCAL_WORKSPACE,
  SAF_TREE,
}

data class FileNode(
  val id: String,
  val name: String,
  val pathOrUri: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val lastModifiedMillis: Long,
  val mimeType: String,
  val extension: String,
  val category: FileCategory,
  val source: StorageSource,
  val treeRootUri: String? = null,
  val canRead: Boolean = true,
  val canWrite: Boolean = true,
)

data class FileProperties(
  val name: String,
  val pathOrUri: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val formattedSize: String,
  val lastModifiedMillis: Long,
  val mimeType: String,
  val extension: String,
  val permissionsSummary: String,
  val sha256: String?,
  val childCount: Int? = null,
)

data class DirectoryTab(
  val tabId: String = UUID.randomUUID().toString(),
  val title: String,
  val currentPathOrUri: String,
  val source: StorageSource,
  val treeRootUri: String? = null,
  val breadcrumbs: List<BreadcrumbItem> = emptyList(),
)

data class BreadcrumbItem(
  val label: String,
  val pathOrUri: String,
  val source: StorageSource,
  val treeRootUri: String? = null,
)

enum class ClipboardOpType {
  COPY,
  MOVE,
}

data class FileClipboard(
  val operation: ClipboardOpType,
  val items: List<FileNode>,
)

enum class PaneSide {
  LEFT,
  RIGHT,
}

data class SafMountInfo(
  val treeUri: String,
  val rootDocUri: String,
  val displayName: String,
  val isWritable: Boolean,
)

data class StorageStatsInfo(
  val label: String,
  val pathOrUri: String,
  val totalBytes: Long,
  val usedBytes: Long,
  val availableBytes: Long,
  val volumeUuid: String? = null,
  val isRemovable: Boolean = false,
  val hasSafGrant: Boolean = false,
) {
  val usedPercent: Int
    get() = if (totalBytes <= 0L) 0 else ((usedBytes * 100.0) / totalBytes).toInt().coerceIn(0, 100)
}

fun categorizeExtension(ext: String, isDirectory: Boolean, mime: String = ""): FileCategory {
  if (isDirectory) return FileCategory.FOLDER
  return when (ext.lowercase()) {
    "apk", "apks", "xapk" -> FileCategory.APK
    "zip", "jar", "aar", "tar", "gz", "tgz", "bz2", "7z", "rar" -> FileCategory.ARCHIVE
    "dex" -> FileCategory.DEX
    "so" -> FileCategory.NATIVE_LIB
    "smali" -> FileCategory.SMALI
    "xml", "arsc", "axml" -> FileCategory.XML_ARSC
    "json", "json5" -> FileCategory.JSON
    "kt", "kts", "java", "js", "ts", "html", "htm", "css", "c", "cpp", "h", "hpp", "py", "sh", "gradle" -> FileCategory.CODE
    "txt", "md", "log", "prop", "properties", "ini", "cfg", "yaml", "yml", "mf", "sf" -> FileCategory.TEXT
    "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "heic", "heif", "avif", "tif", "tiff", "ico", "wbmp", "dng", "raw", "arw", "cr2", "nef" -> FileCategory.IMAGE
    "mp3", "wav", "ogg", "flac", "aac", "m4a", "opus", "wma", "amr", "mid", "midi", "aiff", "alac", "3ga", "oga", "caf" -> FileCategory.AUDIO
    "mp4", "mkv", "webm", "avi", "mov", "3gp", "flv", "wmv", "ts", "m4v", "mpeg", "mpg", "vob", "ogv" -> FileCategory.VIDEO
    "pdf" -> FileCategory.PDF
    "doc", "docx", "rtf", "odt" -> FileCategory.DOC_WORD
    "xls", "xlsx", "csv", "ods" -> FileCategory.DOC_EXCEL
    "ppt", "pptx", "odp" -> FileCategory.DOC_PPT
    "rsa", "dsa", "ec", "pem", "crt", "cer", "jks", "bks", "p12", "pfx", "keystore" -> FileCategory.CERT
    else -> when {
      mime == "application/pdf" -> FileCategory.PDF
      mime.contains("wordprocessingml") || mime == "application/msword" -> FileCategory.DOC_WORD
      mime.contains("spreadsheetml") || mime == "application/vnd.ms-excel" || mime == "text/csv" -> FileCategory.DOC_EXCEL
      mime.contains("presentationml") || mime == "application/vnd.ms-powerpoint" -> FileCategory.DOC_PPT
      mime.startsWith("text/") -> FileCategory.TEXT
      mime.startsWith("image/") -> FileCategory.IMAGE
      mime.startsWith("audio/") -> FileCategory.AUDIO
      mime.startsWith("video/") -> FileCategory.VIDEO
      else -> FileCategory.BINARY
    }
  }
}
