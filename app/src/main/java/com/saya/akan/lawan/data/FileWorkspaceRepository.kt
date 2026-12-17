package com.saya.akan.lawan.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.core.SampleWorkspaceSeeder
import com.saya.akan.lawan.domain.BreadcrumbItem
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.FileProperties
import com.saya.akan.lawan.domain.SafMountInfo
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.StorageStatsInfo
import com.saya.akan.lawan.domain.categorizeExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

data class TransferExecutionResult(
  val succeededCount: Int,
  val blockedDocIdHint: String? = null,
  val blockedVolumePath: String? = null,
  val errorMessage: String? = null,
)

class FileWorkspaceRepository(private val context: Context) {
  private val db = MkDatabase.getInstance(context)
  private val bookmarkDao = db.bookmarkDao()
  private val historyDao = db.directoryHistoryDao()
  private val recentFileDao = db.recentFileDao()
  private val workspaceDao = db.buildWorkspaceDao()

  val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
  val directoryHistory: Flow<List<DirectoryHistoryEntity>> = historyDao.observeRecent()
  val recentFiles: Flow<List<RecentFileEntity>> = recentFileDao.observeRecent()
  val buildWorkspaces: Flow<List<BuildWorkspaceEntity>> = workspaceDao.observeAll()

  suspend fun ensureWorkspaceInitialized(): File = withContext(Dispatchers.IO) {
    SampleWorkspaceSeeder.ensureSeeded(context)
  }

  fun getWorkspaceRootPath(): String = SampleWorkspaceSeeder.getWorkspaceRoot(context).absolutePath

  fun getInternalStorageZeroPath(): String {
    val emulatedZero = File("/storage/emulated/0")
    if (emulatedZero.exists()) return emulatedZero.absolutePath
    return runCatching {
      Environment.getExternalStorageDirectory()?.absolutePath
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
  }

  fun findPersistedSafForVolumeId(volumeId: String): SafMountInfo? {
    val cleanId = volumeId.trimEnd(':')
    return getPersistedSafMounts().firstOrNull { mount ->
      val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(mount.treeUri)) }.getOrDefault("")
      val mountVol = docId.substringBefore(':').trimEnd(':')
      mountVol.equals(cleanId, ignoreCase = true)
    }
  }

  private fun parseVolumeAndRelPath(localPath: String): Pair<String, String>? {
    val normalized = localPath.trimEnd('/')
    val internalZero = getInternalStorageZeroPath().trimEnd('/')
    if (normalized == internalZero || normalized.startsWith("$internalZero/") ||
      normalized == "/storage/emulated/0" || normalized.startsWith("/storage/emulated/0/")
    ) {
      val base = if (normalized.startsWith("/storage/emulated/0")) "/storage/emulated/0" else internalZero
      val rel = normalized.removePrefix(base).trim('/')
      return "primary" to rel
    }
    if (normalized.startsWith("/storage/")) {
      val withoutPrefix = normalized.removePrefix("/storage/")
      val seg = withoutPrefix.substringBefore('/')
      if (seg.isNotBlank() && seg != "emulated" && seg != "self") {
        val rel = withoutPrefix.substringAfter('/', "").trim('/')
        return seg to rel
      }
    }
    return null
  }

  private fun findSafBridgeForLocalPath(localPath: String): Pair<SafMountInfo, String>? {
    val (volId, relPath) = parseVolumeAndRelPath(localPath) ?: return null
    val mount = findPersistedSafForVolumeId(volId) ?: return null
    return mount to relPath
  }

  fun detectUnbridgedSafHint(localPath: String): String? {
    val (volId, _) = parseVolumeAndRelPath(localPath) ?: return null
    val dir = File(localPath)
    if (dir.exists() && dir.canRead()) return null
    if (findPersistedSafForVolumeId(volId) != null) return null
    return "$volId:"
  }

  private fun resolveSafChildUri(
    treeUri: Uri,
    startDocId: String,
    relPath: String,
    createMissingDirs: Boolean,
  ): String? {
    var currentDocId = startDocId
    var currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId).toString()
    if (relPath.isBlank()) return currentDocUri

    val parts = relPath.split('/').filter { it.isNotBlank() }
    for (part in parts) {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
      var foundDocId: String? = null
      val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )
      context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
        val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (c.moveToNext()) {
          val name = c.getString(nameIdx)
          val mime = c.getString(mimeIdx)
          if (name == part && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
            foundDocId = c.getString(idIdx)
            break
          }
        }
      }
      if (foundDocId == null && createMissingDirs) {
        val createdUri = runCatching {
          DocumentsContract.createDocument(
            context.contentResolver,
            Uri.parse(currentDocUri),
            DocumentsContract.Document.MIME_TYPE_DIR,
            part,
          )
        }.getOrNull() ?: return null
        foundDocId = DocumentsContract.getDocumentId(createdUri)
      }
      if (foundDocId == null) return null
      currentDocId = foundDocId!!
      currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId).toString()
    }
    return currentDocUri
  }

  private fun resolveSafDocForLocalFile(
    mount: SafMountInfo,
    relPath: String,
  ): String? {
    val treeUri = Uri.parse(mount.treeUri)
    val startDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parts = relPath.split('/').filter { it.isNotBlank() }
    if (parts.isEmpty()) return mount.rootDocUri
    val parentRel = parts.dropLast(1).joinToString("/")
    val fileName = parts.last()
    val parentDocUri = resolveSafChildUri(treeUri, startDocId, parentRel, createMissingDirs = false) ?: return null
    val parentDocId = DocumentsContract.getDocumentId(Uri.parse(parentDocUri))
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
    )
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
      val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      while (c.moveToNext()) {
        if (c.getString(nameIdx) == fileName) {
          return DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(idIdx)).toString()
        }
      }
    }
    return null
  }

  suspend fun listDirectory(
    pathOrUri: String,
    source: StorageSource,
    treeRootUri: String? = null,
  ): List<FileNode> = withContext(Dispatchers.IO) {
    if (source == StorageSource.LOCAL_WORKSPACE) {
      val dir = File(pathOrUri)
      val directFiles = if (dir.exists() && dir.isDirectory) dir.listFiles() else null
      if (directFiles != null) {
        return@withContext directFiles.map { fileToNode(it) }
      }
      // Scoped storage blocked direct File.listFiles() -> auto-bridge through persisted SAF if mounted
      val bridge = findSafBridgeForLocalPath(pathOrUri)
      if (bridge != null) {
        val (mount, relPath) = bridge
        val treeUri = Uri.parse(mount.treeUri)
        val safDocUri = resolveSafChildUri(treeUri, DocumentsContract.getTreeDocumentId(treeUri), relPath, false)
        if (safDocUri != null) {
          return@withContext listSafDirectory(safDocUri, mount.treeUri)
        }
      }
      emptyList()
    } else {
      listSafDirectory(pathOrUri, treeRootUri ?: pathOrUri)
    }
  }

  private fun listSafDirectory(docUriString: String, treeRootUriString: String): List<FileNode> {
    val treeUri = Uri.parse(treeRootUriString)
    val parentDocId = runCatching { DocumentsContract.getDocumentId(Uri.parse(docUriString)) }
      .getOrElse { DocumentsContract.getTreeDocumentId(treeUri) }
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val nodes = mutableListOf<FileNode>()
    val projection = arrayOf(
      DocumentsContract.Document.COLUMN_DOCUMENT_ID,
      DocumentsContract.Document.COLUMN_DISPLAY_NAME,
      DocumentsContract.Document.COLUMN_MIME_TYPE,
      DocumentsContract.Document.COLUMN_SIZE,
      DocumentsContract.Document.COLUMN_LAST_MODIFIED,
      DocumentsContract.Document.COLUMN_FLAGS,
    )
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
      val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
      val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
      val flagsCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_FLAGS)

      while (cursor.moveToNext()) {
        val docId = cursor.getString(idCol)
        val name = cursor.getString(nameCol) ?: docId
        val mime = cursor.getString(mimeCol) ?: ""
        val size = if (cursor.isNull(sizeCol)) 0L else cursor.getLong(sizeCol)
        val modified = if (cursor.isNull(modCol)) 0L else cursor.getLong(modCol)
        val flags = if (cursor.isNull(flagsCol)) 0 else cursor.getInt(flagsCol)
        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
        val ext = if (isDir) "" else name.substringAfterLast('.', "")
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()

        nodes.add(
          FileNode(
            id = docUri,
            name = name,
            pathOrUri = docUri,
            isDirectory = isDir,
            sizeBytes = size,
            lastModifiedMillis = modified,
            mimeType = mime,
            extension = ext,
            category = categorizeExtension(ext, isDir, mime),
            source = StorageSource.SAF_TREE,
            treeRootUri = treeUri.toString(),
            canRead = true,
            canWrite = (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0 ||
              (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0 ||
              isDir,
          )
        )
      }
    }
    return nodes
  }

  suspend fun searchRecursive(
    rootPathOrUri: String,
    source: StorageSource,
    treeRootUri: String?,
    query: String,
    maxResults: Int = 150,
  ): List<FileNode> = withContext(Dispatchers.IO) {
    if (query.isBlank()) return@withContext emptyList()
    val results = mutableListOf<FileNode>()
    val q = query.trim().lowercase()
    val queue = ArrayDeque<Pair<String, Int>>()
    queue.add(rootPathOrUri to 0)

    while (queue.isNotEmpty() && results.size < maxResults) {
      val (dirPath, depth) = queue.removeFirst()
      if (depth > 6) continue
      val children = runCatching { listDirectory(dirPath, source, treeRootUri) }.getOrDefault(emptyList())
      for (child in children) {
        if (child.name.lowercase().contains(q)) {
          results.add(child)
          if (results.size >= maxResults) break
        }
        if (child.isDirectory) {
          queue.add(child.pathOrUri to (depth + 1))
        }
      }
    }
    results
  }

  suspend fun createFolder(
    parentPathOrUri: String,
    source: StorageSource,
    treeRootUri: String?,
    folderName: String,
  ): Boolean = withContext(Dispatchers.IO) {
    val clean = FormattingUtils.sanitizeFilename(folderName)
    if (clean.isBlank()) return@withContext false
    if (source == StorageSource.LOCAL_WORKSPACE) {
      val target = File(parentPathOrUri, clean)
      if (target.mkdirs() || target.exists()) return@withContext true
      // Auto Storage Bridge: create folder via mounted SAF if local write is blocked
      val bridge = findSafBridgeForLocalPath(parentPathOrUri)
      if (bridge != null) {
        val (mount, relPath) = bridge
        val treeUri = Uri.parse(mount.treeUri)
        val parentSafUri = resolveSafChildUri(treeUri, DocumentsContract.getTreeDocumentId(treeUri), relPath, true)
        if (parentSafUri != null) {
          return@withContext runCatching {
            DocumentsContract.createDocument(
              context.contentResolver,
              Uri.parse(parentSafUri),
              DocumentsContract.Document.MIME_TYPE_DIR,
              clean,
            ) != null
          }.getOrDefault(false)
        }
      }
      if (tryRootMkdir(target.absolutePath)) return@withContext true
      false
    } else {
      val parentUri = Uri.parse(parentPathOrUri)
      runCatching {
        DocumentsContract.createDocument(
          context.contentResolver,
          parentUri,
          DocumentsContract.Document.MIME_TYPE_DIR,
          clean,
        ) != null
      }.getOrDefault(false)
    }
  }

  suspend fun createFile(
    parentPathOrUri: String,
    source: StorageSource,
    treeRootUri: String?,
    fileName: String,
    initialContent: ByteArray = ByteArray(0),
  ): FileNode? = withContext(Dispatchers.IO) {
    val clean = FormattingUtils.sanitizeFilename(fileName)
    if (clean.isBlank()) return@withContext null
    if (source == StorageSource.LOCAL_WORKSPACE) {
      val target = File(parentPathOrUri, clean)
      val wroteLocal = runCatching {
        target.parentFile?.mkdirs()
        if (!target.exists()) {
          target.writeBytes(initialContent)
        }
        target.exists()
      }.getOrDefault(false)
      if (wroteLocal) return@withContext fileToNode(target)

      // Auto SAF Bridge
      val bridge = findSafBridgeForLocalPath(parentPathOrUri)
      if (bridge != null) {
        val (mount, relPath) = bridge
        val treeUri = Uri.parse(mount.treeUri)
        val parentSafUri = resolveSafChildUri(treeUri, DocumentsContract.getTreeDocumentId(treeUri), relPath, true)
        if (parentSafUri != null) {
          return@withContext createSafFile(parentSafUri, mount.treeUri, clean, initialContent)
        }
      }
      null
    } else {
      createSafFile(parentPathOrUri, treeRootUri, clean, initialContent)
    }
  }

  private fun safeMimeForExtension(ext: String): String {
    if (ext.isBlank()) return "application/octet-stream"
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
      ?: "application/octet-stream"
  }

  private fun createSafFile(
    parentSafUri: String,
    treeRootUri: String?,
    cleanName: String,
    initialContent: ByteArray,
  ): FileNode? {
    val ext = cleanName.substringAfterLast('.', "")
    val mime = safeMimeForExtension(ext)
    val uniqueName = resolveUniqueSafFileName(parentSafUri, treeRootUri, cleanName)
    val parentUri = Uri.parse(parentSafUri)
    val createdUri = runCatching {
      DocumentsContract.createDocument(context.contentResolver, parentUri, mime, uniqueName)
    }.getOrNull() ?: return null
    if (initialContent.isNotEmpty()) {
      context.contentResolver.openOutputStream(createdUri, "w")?.use { it.write(initialContent); it.flush() }
    }
    return FileNode(
      id = createdUri.toString(),
      name = uniqueName,
      pathOrUri = createdUri.toString(),
      isDirectory = false,
      sizeBytes = initialContent.size.toLong(),
      lastModifiedMillis = System.currentTimeMillis(),
      mimeType = mime,
      extension = ext,
      category = categorizeExtension(ext, false, mime),
      source = StorageSource.SAF_TREE,
      treeRootUri = treeRootUri,
    )
  }

  private fun resolveUniqueSafFileName(
    parentSafUri: String,
    treeRootUri: String?,
    desiredName: String,
  ): String {
    val existing = runCatching {
      listSafDirectory(parentSafUri, treeRootUri ?: parentSafUri).map { it.name }.toSet()
    }.getOrDefault(emptySet())
    if (desiredName !in existing) return desiredName
    val base = desiredName.substringBeforeLast('.', desiredName)
    val ext = desiredName.substringAfterLast('.', "")
    var i = 1
    while (true) {
      val candidate = if (ext.isBlank()) "${base}_$i" else "${base}_$i.$ext"
      if (candidate !in existing) return candidate
      i++
    }
  }

  suspend fun renameNode(node: FileNode, newName: String): Boolean = withContext(Dispatchers.IO) {
    val clean = FormattingUtils.sanitizeFilename(newName)
    if (clean.isBlank()) return@withContext false
    if (node.source == StorageSource.LOCAL_WORKSPACE) {
      val src = File(node.pathOrUri)
      val dest = File(src.parentFile, clean)
      if (src.renameTo(dest)) return@withContext true
      val bridge = findSafBridgeForLocalPath(node.pathOrUri)
      if (bridge != null) {
        val (mount, relPath) = bridge
        val docUri = resolveSafDocForLocalFile(mount, relPath)
        if (docUri != null) {
          return@withContext runCatching {
            DocumentsContract.renameDocument(context.contentResolver, Uri.parse(docUri), clean) != null
          }.getOrDefault(false)
        }
      }
      false
    } else {
      runCatching {
        DocumentsContract.renameDocument(context.contentResolver, Uri.parse(node.pathOrUri), clean) != null
      }.getOrDefault(false)
    }
  }

  suspend fun deleteNodes(nodes: List<FileNode>): Int = withContext(Dispatchers.IO) {
    var deleted = 0
    for (node in nodes) {
      val ok = runCatching {
        if (node.source == StorageSource.LOCAL_WORKSPACE) {
          val f = File(node.pathOrUri)
          if (f.deleteRecursively() && !f.exists()) {
            true
          } else {
            val bridge = findSafBridgeForLocalPath(node.pathOrUri)
            val safUri = bridge?.let { (mount, relPath) -> resolveSafDocForLocalFile(mount, relPath) }
            if (safUri != null) {
              DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(safUri))
            } else {
              tryRootDelete(node.pathOrUri)
            }
          }
        } else {
          DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(node.pathOrUri))
        }
      }.getOrDefault(false)
      if (ok) deleted++
    }
    deleted
  }

  suspend fun copyOrMoveNodes(
    nodes: List<FileNode>,
    targetDirPathOrUri: String,
    targetSource: StorageSource,
    targetTreeRootUri: String?,
    isMove: Boolean,
  ): Int = copyOrMoveNodesDetailed(nodes, targetDirPathOrUri, targetSource, targetTreeRootUri, isMove).succeededCount

  suspend fun copyOrMoveNodesDetailed(
    nodes: List<FileNode>,
    targetDirPathOrUri: String,
    targetSource: StorageSource,
    targetTreeRootUri: String?,
    isMove: Boolean,
  ): TransferExecutionResult = withContext(Dispatchers.IO) {
    // Auto-resolve local target path under /storage/... into persisted SAF if direct File isn't writable
    var effectiveTarget = targetDirPathOrUri
    var effectiveTargetSource = targetSource
    var effectiveTargetTree = targetTreeRootUri

    if (effectiveTargetSource == StorageSource.LOCAL_WORKSPACE) {
      val targetDir = File(effectiveTarget)
      val canWriteDirectly = runCatching {
        if (!targetDir.exists()) targetDir.mkdirs()
        targetDir.exists() && targetDir.canWrite() && probeDirectoryWritable(targetDir)
      }.getOrDefault(false)

      if (!canWriteDirectly) {
        val bridge = findSafBridgeForLocalPath(effectiveTarget)
        if (bridge != null) {
          val (mount, relPath) = bridge
          val treeUri = Uri.parse(mount.treeUri)
          val safUri = resolveSafChildUri(treeUri, DocumentsContract.getTreeDocumentId(treeUri), relPath, createMissingDirs = true)
          if (safUri != null) {
            effectiveTarget = safUri
            effectiveTargetSource = StorageSource.SAF_TREE
            effectiveTargetTree = mount.treeUri
          }
        }
      }
    }

    var count = 0
    var lastError: String? = null
    var blockedHintDocId: String? = null
    var blockedPath: String? = null

    for (node in nodes) {
      val opResult = runCatching {
        if (node.source == StorageSource.LOCAL_WORKSPACE && effectiveTargetSource == StorageSource.LOCAL_WORKSPACE) {
          val src = File(node.pathOrUri)
          val destDir = File(effectiveTarget)
          if (!src.exists()) {
            lastError = "Sumber tidak ditemukan: ${src.name}"
            return@runCatching false
          }
          if (!destDir.exists()) destDir.mkdirs()

          val srcCanon = runCatching { src.canonicalPath }.getOrDefault(src.absolutePath)
          val destDirCanon = runCatching { destDir.canonicalPath }.getOrDefault(destDir.absolutePath)
          if (src.isDirectory && (destDirCanon == srcCanon || destDirCanon.startsWith("$srcCanon${File.separator}"))) {
            lastError = "Tidak dapat menyalin/memindah folder ke dalam dirinya sendiri"
            return@runCatching false
          }

          val srcParentCanon = runCatching { src.parentFile?.canonicalPath }.getOrNull()
          if (isMove && srcParentCanon == destDirCanon) {
            return@runCatching true
          }

          val dest = uniqueLocalTarget(File(destDir, src.name))
          var done = false
          if (isMove) {
            done = runCatching { src.renameTo(dest) }.getOrDefault(false)
            if (!done) {
              val copied = copyLocalFileOrDirectory(src, dest)
              if (copied && dest.exists()) {
                done = runCatching { src.deleteRecursively() }.getOrDefault(false) || tryRootDelete(src.absolutePath)
              }
            }
          } else {
            done = copyLocalFileOrDirectory(src, dest)
          }

          // Non-root fallback for public directories via MediaStore when direct File I/O is blocked
          if (!done && !src.isDirectory) {
            done = runCatching {
              src.inputStream().use { input ->
                tryCopyViaMediaStorePublicDir(input, dest.name, destDir.absolutePath)
              }
            }.getOrDefault(false)
            if (done && isMove) {
              runCatching { src.delete() }
            }
          }
          // Root fallback ONLY if real device actually has `su`
          if (!done) {
            done = tryRootCopyOrMove(src.absolutePath, dest.absolutePath, isMove)
          }
          if (!done && lastError == null) {
            lastError = "Gagal menulis ke ${destDir.absolutePath}. Pastikan izin penyimpanan penuh aktif."
          }
          done
        } else if (!node.isDirectory) {
          val ok = if (effectiveTargetSource == StorageSource.LOCAL_WORKSPACE) {
            val destDir = File(effectiveTarget).apply { if (!exists()) mkdirs() }
            val localWritten = runCatching {
              val destFile = uniqueLocalTarget(File(destDir, node.name))
              openNodeInputStream(node).use { input ->
                FileOutputStream(destFile).use { out ->
                  input.copyTo(out, bufferSize = 64 * 1024)
                  out.fd.sync()
                }
              }
              true
            }.getOrDefault(false)
            if (localWritten) {
              true
            } else {
              runCatching {
                openNodeInputStream(node).use { input ->
                  tryCopyViaMediaStorePublicDir(input, node.name, destDir.absolutePath)
                }
              }.getOrDefault(false)
            }
          } else {
            streamCopyToSaf(
              srcNode = node,
              targetParentSafUri = effectiveTarget,
              targetTreeRootUri = effectiveTargetTree,
            )
          }
          if (ok && isMove) {
            deleteNodes(listOf(node))
          }
          ok
        } else {
          val ok = copyDirectoryCrossStorage(node, effectiveTarget, effectiveTargetSource, effectiveTargetTree)
          if (ok && isMove) {
            deleteNodes(listOf(node))
          }
          ok
        }
      }

      val succeeded = opResult.getOrElse { err ->
        lastError = err.message
        false
      }
      if (succeeded) {
        count++
      } else if (blockedHintDocId == null && effectiveTargetSource == StorageSource.LOCAL_WORKSPACE) {
        val volPair = parseVolumeAndRelPath(effectiveTarget)
        if (volPair != null) {
          blockedHintDocId = "${volPair.first}:"
          blockedPath = effectiveTarget
        }
      }
    }

    TransferExecutionResult(
      succeededCount = count,
      blockedDocIdHint = blockedHintDocId,
      blockedVolumePath = blockedPath,
      errorMessage = lastError,
    )
  }

  private fun copyLocalFileOrDirectory(src: File, dest: File): Boolean {
    return runCatching {
      if (src.isDirectory) {
        if (!dest.exists() && !dest.mkdirs()) return false
        val children = src.listFiles().orEmpty()
        for (child in children) {
          val childDest = File(dest, child.name)
          if (!copyLocalFileOrDirectory(child, childDest)) {
            return false
          }
        }
        true
      } else {
        dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
        FileInputStream(src).use { input ->
          FileOutputStream(dest).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              output.write(buf, 0, read)
            }
            output.flush()
            runCatching { output.fd.sync() }
          }
        }
        dest.exists()
      }
    }.getOrDefault(false)
  }

  private fun probeDirectoryWritable(dir: File): Boolean {
    return runCatching {
      val probe = File(dir, ".km_probe_${System.nanoTime()}")
      if (probe.createNewFile()) {
        probe.delete()
        true
      } else {
        false
      }
    }.getOrDefault(false)
  }

  private fun openNodeInputStream(node: FileNode): InputStream {
    if (node.source == StorageSource.LOCAL_WORKSPACE || node.pathOrUri.startsWith("/")) {
      val f = File(node.pathOrUri)
      if (f.exists() && f.canRead()) {
        return FileInputStream(f)
      }
      val bridge = findSafBridgeForLocalPath(node.pathOrUri)
      val safUri = bridge?.let { (mount, relPath) -> resolveSafDocForLocalFile(mount, relPath) }
      if (safUri != null) {
        return context.contentResolver.openInputStream(Uri.parse(safUri))
          ?: throw IllegalStateException("Tidak dapat membuka aliran SAF untuk ${node.name}")
      }
      throw IllegalStateException("File tidak dapat dibaca: ${node.name}")
    } else {
      return context.contentResolver.openInputStream(Uri.parse(node.pathOrUri))
        ?: throw IllegalStateException("Tidak dapat membuka aliran untuk ${node.name}")
    }
  }

  private fun streamCopyToSaf(
    srcNode: FileNode,
    targetParentSafUri: String,
    targetTreeRootUri: String?,
  ): Boolean {
    val ext = srcNode.name.substringAfterLast('.', "")
    val mime = safeMimeForExtension(ext)
    val uniqueName = resolveUniqueSafFileName(targetParentSafUri, targetTreeRootUri, srcNode.name)
    val createdUri = DocumentsContract.createDocument(
      context.contentResolver,
      Uri.parse(targetParentSafUri),
      mime,
      uniqueName,
    ) ?: return false

    return try {
      openNodeInputStream(srcNode).use { input ->
        context.contentResolver.openOutputStream(createdUri, "w")?.use { output ->
          input.copyTo(output, bufferSize = 64 * 1024)
          output.flush()
        } ?: error("Output stream SAF bernilai null")
      }
      true
    } catch (t: Throwable) {
      runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
      throw t
    }
  }

  private fun tryCopyViaMediaStorePublicDir(
    inputStream: InputStream,
    fileName: String,
    destDirPath: String,
  ): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val (_, relPath) = parseVolumeAndRelPath(destDirPath) ?: return false
    val allowedTopDirs = setOf("Download", "Downloads", "Pictures", "DCIM", "Movies", "Music", "Documents")
    val topSeg = relPath.substringBefore('/')
    if (topSeg !in allowedTopDirs) return false

    return runCatching {
      val ext = fileName.substringAfterLast('.', "")
      val mime = safeMimeForExtension(ext)
      val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
      val uri = context.contentResolver.insert(collection, values) ?: return false
      try {
        inputStream.use { input ->
          context.contentResolver.openOutputStream(uri)?.use { out ->
            input.copyTo(out, bufferSize = 64 * 1024)
            out.flush()
          } ?: error("MediaStore output null")
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        true
      } catch (t: Throwable) {
        runCatching { context.contentResolver.delete(uri, null, null) }
        false
      }
    }.getOrDefault(false)
  }

  private fun hasSuBinary(): Boolean {
    val paths = arrayOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")
    return paths.any { runCatching { File(it).exists() }.getOrDefault(false) }
  }

  private fun tryRootCopyOrMove(srcPath: String, destPath: String, isMove: Boolean): Boolean {
    if (!hasSuBinary()) return false
    val op = if (isMove) "mv" else "cp -r"
    val escapedSrc = srcPath.replace("\"", "\\\"")
    val escapedDest = destPath.replace("\"", "\\\"")
    return runCatching {
      val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "$op \"$escapedSrc\" \"$escapedDest\""))
      proc.waitFor() == 0
    }.getOrDefault(false)
  }

  private fun tryRootMkdir(path: String): Boolean {
    if (!hasSuBinary()) return false
    val escaped = path.replace("\"", "\\\"")
    return runCatching {
      val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "mkdir -p \"$escaped\""))
      proc.waitFor() == 0
    }.getOrDefault(false)
  }

  private fun tryRootDelete(path: String): Boolean {
    if (!hasSuBinary()) return false
    val escaped = path.replace("\"", "\\\"")
    return runCatching {
      val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "rm -rf \"$escaped\""))
      proc.waitFor() == 0
    }.getOrDefault(false)
  }

  private suspend fun copyDirectoryCrossStorage(
    srcDir: FileNode,
    destParent: String,
    destSource: StorageSource,
    destTreeRoot: String?,
  ): Boolean {
    if (!createFolder(destParent, destSource, destTreeRoot, srcDir.name)) return false
    val newDestDir = if (destSource == StorageSource.LOCAL_WORKSPACE) {
      File(destParent, srcDir.name).absolutePath
    } else {
      listDirectory(destParent, destSource, destTreeRoot)
        .firstOrNull { it.isDirectory && it.name == srcDir.name }?.pathOrUri ?: return false
    }
    val children = listDirectory(srcDir.pathOrUri, srcDir.source, srcDir.treeRootUri)
    for (child in children) {
      if (child.isDirectory) {
        copyDirectoryCrossStorage(child, newDestDir, destSource, destTreeRoot)
      } else {
        if (destSource == StorageSource.SAF_TREE) {
          streamCopyToSaf(child, newDestDir, destTreeRoot)
        } else {
          val destFile = uniqueLocalTarget(File(newDestDir, child.name))
          openNodeInputStream(child).use { input ->
            FileOutputStream(destFile).use { output ->
              input.copyTo(output, bufferSize = 64 * 1024)
            }
          }
        }
      }
    }
    return true
  }

  suspend fun getFileProperties(node: FileNode): FileProperties = withContext(Dispatchers.IO) {
    var actualSize = node.sizeBytes
    var childCount: Int? = null
    var sha256: String? = null
    val perms = buildString {
      append(if (node.canRead) "r" else "-")
      append(if (node.canWrite) "w" else "-")
      if (node.source == StorageSource.LOCAL_WORKSPACE) {
        val f = File(node.pathOrUri)
        append(if (f.canExecute()) "x" else "-")
      } else {
        append("-")
      }
    }

    if (node.isDirectory) {
      childCount = listDirectory(node.pathOrUri, node.source, node.treeRootUri).size
    } else {
      if (node.source == StorageSource.LOCAL_WORKSPACE) {
        val f = File(node.pathOrUri)
        actualSize = f.length()
        if (actualSize <= 32L * 1024L * 1024L) {
          sha256 = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
              val buf = ByteArray(8192)
              while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
              }
            }
            md.digest().joinToString("") { "%02x".format(it) }
          }.getOrNull()
        }
      } else if (actualSize in 1L..(32L * 1024L * 1024L)) {
        sha256 = runCatching {
          val md = MessageDigest.getInstance("SHA-256")
          context.contentResolver.openInputStream(Uri.parse(node.pathOrUri))?.use { input ->
            val buf = ByteArray(8192)
            while (true) {
              val n = input.read(buf)
              if (n <= 0) break
              md.update(buf, 0, n)
            }
          }
          md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
      }
    }

    FileProperties(
      name = node.name,
      pathOrUri = node.pathOrUri,
      isDirectory = node.isDirectory,
      sizeBytes = actualSize,
      formattedSize = FormattingUtils.formatBytes(actualSize),
      lastModifiedMillis = node.lastModifiedMillis,
      mimeType = node.mimeType.ifBlank { "application/octet-stream" },
      extension = node.extension,
      permissionsSummary = perms,
      sha256 = sha256,
      childCount = childCount,
    )
  }

  suspend fun readBytes(pathOrUri: String, source: StorageSource): ByteArray = withContext(Dispatchers.IO) {
    if (source == StorageSource.LOCAL_WORKSPACE || pathOrUri.startsWith("/")) {
      val f = File(pathOrUri)
      if (f.canRead()) {
        f.readBytes()
      } else {
        val bridge = findSafBridgeForLocalPath(pathOrUri)
        val safUri = bridge?.let { (mount, relPath) -> resolveSafDocForLocalFile(mount, relPath) }
        if (safUri != null) {
          context.contentResolver.openInputStream(Uri.parse(safUri))?.use { it.readBytes() }
            ?: throw IllegalStateException("Cannot open SAF input stream for $pathOrUri")
        } else {
          f.readBytes()
        }
      }
    } else {
      context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { it.readBytes() }
        ?: throw IllegalStateException("Cannot open input stream for $pathOrUri")
    }
  }

  suspend fun writeBytes(pathOrUri: String, source: StorageSource, bytes: ByteArray) = withContext(Dispatchers.IO) {
    if (source == StorageSource.LOCAL_WORKSPACE || pathOrUri.startsWith("/")) {
      val target = File(pathOrUri)
      val wroteLocal = runCatching {
        val tmp = File(target.parentFile, ".tmp_${target.name}")
        FileOutputStream(tmp).use {
          it.write(bytes)
          it.fd.sync()
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
      }.getOrDefault(false)
      if (!wroteLocal) {
        val bridge = findSafBridgeForLocalPath(pathOrUri)
        val safUri = bridge?.let { (mount, relPath) -> resolveSafDocForLocalFile(mount, relPath) }
        if (safUri != null) {
          context.contentResolver.openOutputStream(Uri.parse(safUri), "wt")?.use {
            it.write(bytes)
            it.flush()
          } ?: throw IllegalStateException("Cannot write via SAF to $pathOrUri")
        } else {
          throw IllegalStateException("Cannot write to $pathOrUri")
        }
      }
    } else {
      context.contentResolver.openOutputStream(Uri.parse(pathOrUri), "wt")?.use {
        it.write(bytes)
        it.flush()
      } ?: throw IllegalStateException("Cannot write to $pathOrUri")
    }
  }

  suspend fun materializeToLocalFile(pathOrUri: String, displayNameHint: String = "temp.bin"): File =
    withContext(Dispatchers.IO) {
      if (pathOrUri.startsWith("/") && File(pathOrUri).canRead()) {
        return@withContext File(pathOrUri)
      }
      val cacheDir = File(context.cacheDir, "saf_bridge").apply { mkdirs() }
      val safeName = FormattingUtils.sanitizeFilename(displayNameHint).ifBlank { "document.bin" }
      val outFile = File(cacheDir, "${pathOrUri.hashCode()}_$safeName")
      val input = if (pathOrUri.startsWith("/")) {
        val bridge = findSafBridgeForLocalPath(pathOrUri)
        val safUri = bridge?.let { (mount, relPath) -> resolveSafDocForLocalFile(mount, relPath) }
        safUri?.let { context.contentResolver.openInputStream(Uri.parse(it)) }
      } else {
        context.contentResolver.openInputStream(Uri.parse(pathOrUri))
      }
      input?.use { src ->
        FileOutputStream(outFile).use { output -> src.copyTo(output) }
      } ?: throw IllegalStateException("Unable to read SAF document")
      outFile
    }

  suspend fun exportFileToUri(sourceFile: File, destUri: Uri) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(destUri, "wt")?.use { out ->
      sourceFile.inputStream().use { it.copyTo(out) }
      out.flush()
    } ?: throw IllegalStateException("Cannot write to destination URI")
  }

  fun takePersistableSafPermission(treeUri: Uri) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
  }

  fun releaseSafPermission(treeUri: Uri) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { context.contentResolver.releasePersistableUriPermission(treeUri, flags) }
  }

  fun getPersistedSafMounts(): List<SafMountInfo> {
    return runCatching {
      context.contentResolver.persistedUriPermissions
        .filter { DocumentsContract.isTreeUri(it.uri) }
        .map { perm ->
          val docId = DocumentsContract.getTreeDocumentId(perm.uri)
          val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(perm.uri, docId).toString()
          val rawName = docId.substringAfterLast(':').substringAfterLast('/').ifBlank {
            val vol = docId.substringBefore(':')
            if (vol.equals("primary", true)) "Internal (0)" else vol.ifBlank { "Folder SAF" }
          }
          SafMountInfo(
            treeUri = perm.uri.toString(),
            rootDocUri = rootDocUri,
            displayName = rawName,
            isWritable = perm.isWritePermission,
          )
        }
    }.getOrDefault(emptyList())
  }

  fun getLocalStorageVolumes(): List<StorageStatsInfo> {
    val list = mutableListOf<StorageStatsInfo>()
    val seenPaths = mutableSetOf<String>()
    val internalZero = getInternalStorageZeroPath()
    runCatching {
      val ext = File(internalZero)
      if (ext.exists()) {
        val stat = StatFs(ext.absolutePath)
        val total = stat.totalBytes
        val avail = stat.availableBytes
        seenPaths.add(ext.absolutePath.trimEnd('/'))
        list.add(
          StorageStatsInfo(
            label = "Penyimpanan Internal (0)",
            pathOrUri = ext.absolutePath,
            totalBytes = total,
            usedBytes = (total - avail).coerceAtLeast(0L),
            availableBytes = avail,
            volumeUuid = "primary",
            isRemovable = false,
            hasSafGrant = ext.canWrite(),
          )
        )
      }
    }

    // Discover secondary/removable External Storage (SD Card / USB OTG) via StorageManager & /storage scan
    runCatching {
      val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
      val vols = sm?.storageVolumes.orEmpty()
      for (vol in vols) {
        if (vol.isPrimary) continue
        val uuid = vol.uuid ?: continue
        val volDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          vol.directory
        } else {
          File("/storage/$uuid")
        }
        val path = volDir?.absolutePath ?: "/storage/$uuid"
        if (!seenPaths.add(path.trimEnd('/'))) continue
        val stat = if (volDir != null && volDir.exists()) runCatching { StatFs(volDir.absolutePath) }.getOrNull() else null
        val total = stat?.totalBytes ?: 0L
        val avail = stat?.availableBytes ?: 0L
        val desc = runCatching { vol.getDescription(context) }.getOrNull()?.ifBlank { uuid } ?: uuid
        list.add(
          StorageStatsInfo(
            label = "Eksternal ($desc)",
            pathOrUri = path,
            totalBytes = total,
            usedBytes = (total - avail).coerceAtLeast(0L),
            availableBytes = avail,
            volumeUuid = uuid,
            isRemovable = vol.isRemovable,
            hasSafGrant = volDir?.canWrite() == true,
          )
        )
      }
    }

    runCatching {
      val storageRoot = File("/storage")
      storageRoot.listFiles()?.forEach { candidate ->
        val name = candidate.name
        if (candidate.isDirectory && name != "emulated" && name != "self") {
          val path = candidate.absolutePath.trimEnd('/')
          if (seenPaths.add(path)) {
            val stat = runCatching { StatFs(candidate.absolutePath) }.getOrNull()
            val total = stat?.totalBytes ?: 0L
            val avail = stat?.availableBytes ?: 0L
            list.add(
              StorageStatsInfo(
                label = "Penyimpanan Eksternal ($name)",
                pathOrUri = candidate.absolutePath,
                totalBytes = total,
                usedBytes = (total - avail).coerceAtLeast(0L),
                availableBytes = avail,
                volumeUuid = name,
                isRemovable = true,
                hasSafGrant = candidate.canWrite(),
              )
            )
          }
        }
      }
    }

    runCatching {
      val ws = SampleWorkspaceSeeder.getWorkspaceRoot(context)
      val stat = StatFs(ws.absolutePath)
      val total = stat.totalBytes
      val avail = stat.availableBytes
      list.add(
        StorageStatsInfo(
          label = "Workspace Lokal (KM)",
          pathOrUri = ws.absolutePath,
          totalBytes = total,
          usedBytes = (total - avail).coerceAtLeast(0L),
          availableBytes = avail,
          volumeUuid = null,
          isRemovable = false,
          hasSafGrant = true,
        )
      )
    }
    return list
  }

  fun buildLocalBreadcrumbs(path: String): List<BreadcrumbItem> {
    val wsRoot = getWorkspaceRootPath()
    val zeroRoot = getInternalStorageZeroPath().trimEnd('/')
    val cleanPath = path.trimEnd('/')

    if (cleanPath == zeroRoot || cleanPath.startsWith("$zeroRoot/")) {
      val items = mutableListOf(BreadcrumbItem("0", zeroRoot, StorageSource.LOCAL_WORKSPACE))
      val rel = cleanPath.removePrefix(zeroRoot).trim('/')
      if (rel.isNotEmpty()) {
        var cur = zeroRoot
        for (part in rel.split('/')) {
          cur = "$cur/$part"
          items.add(BreadcrumbItem(part, cur, StorageSource.LOCAL_WORKSPACE))
        }
      }
      return items
    }

    if (cleanPath.startsWith("/storage/") && !cleanPath.startsWith("/storage/emulated")) {
      val afterStorage = cleanPath.removePrefix("/storage/")
      val volName = afterStorage.substringBefore('/')
      val volRoot = "/storage/$volName"
      val items = mutableListOf(BreadcrumbItem(volName, volRoot, StorageSource.LOCAL_WORKSPACE))
      val rel = afterStorage.substringAfter('/', "").trim('/')
      if (rel.isNotEmpty()) {
        var cur = volRoot
        for (part in rel.split('/')) {
          cur = "$cur/$part"
          items.add(BreadcrumbItem(part, cur, StorageSource.LOCAL_WORKSPACE))
        }
      }
      return items
    }

    if (!path.startsWith(wsRoot)) {
      return listOf(BreadcrumbItem(File(path).name.ifBlank { "/" }, path, StorageSource.LOCAL_WORKSPACE))
    }
    val items = mutableListOf(BreadcrumbItem("Workspace", wsRoot, StorageSource.LOCAL_WORKSPACE))
    val rel = path.removePrefix(wsRoot).trim('/')
    if (rel.isNotEmpty()) {
      var cur = wsRoot
      for (part in rel.split('/')) {
        cur = "$cur/$part"
        items.add(BreadcrumbItem(part, cur, StorageSource.LOCAL_WORKSPACE))
      }
    }
    return items
  }

  // Room persistence helpers
  suspend fun addBookmark(label: String, pathOrUri: String, source: StorageSource, treeRootUri: String?) {
    bookmarkDao.insert(
      BookmarkEntity(
        label = label,
        pathOrUri = pathOrUri,
        sourceName = source.name,
        treeRootUri = treeRootUri,
      )
    )
  }

  suspend fun removeBookmark(id: Long) = bookmarkDao.deleteById(id)

  suspend fun recordDirectoryVisit(label: String, pathOrUri: String, source: StorageSource, treeRootUri: String?) {
    historyDao.deleteByPath(pathOrUri)
    historyDao.insert(
      DirectoryHistoryEntity(
        label = label,
        pathOrUri = pathOrUri,
        sourceName = source.name,
        treeRootUri = treeRootUri,
      )
    )
  }

  suspend fun clearDirectoryHistory() = historyDao.clearAll()

  suspend fun recordRecentFile(node: FileNode, tool: String) {
    recentFileDao.upsert(
      RecentFileEntity(
        pathOrUri = node.pathOrUri,
        name = node.name,
        extension = node.extension,
        sourceName = node.source.name,
        treeRootUri = node.treeRootUri,
        sizeBytes = node.sizeBytes,
        openedInTool = tool,
      )
    )
  }

  suspend fun clearRecentFiles() = recentFileDao.clearAll()

  suspend fun upsertBuildWorkspace(entity: BuildWorkspaceEntity) = workspaceDao.upsert(entity)
  suspend fun deleteBuildWorkspace(id: String) = workspaceDao.deleteById(id)

  private fun fileToNode(file: File): FileNode {
    val isDir = file.isDirectory
    val ext = if (isDir) "" else file.extension
    val mime = if (isDir) {
      DocumentsContract.Document.MIME_TYPE_DIR
    } else {
      MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "application/octet-stream"
    }
    return FileNode(
      id = file.absolutePath,
      name = file.name,
      pathOrUri = file.absolutePath,
      isDirectory = isDir,
      sizeBytes = if (isDir) 0L else file.length(),
      lastModifiedMillis = file.lastModified(),
      mimeType = mime,
      extension = ext,
      category = categorizeExtension(ext, isDir, mime),
      source = StorageSource.LOCAL_WORKSPACE,
      canRead = file.canRead(),
      canWrite = file.canWrite(),
    )
  }

  private fun uniqueLocalTarget(candidate: File): File {
    if (!candidate.exists()) return candidate
    val base = candidate.nameWithoutExtension
    val ext = candidate.extension
    var i = 1
    while (true) {
      val name = if (ext.isBlank()) "${base}_$i" else "${base}_$i.$ext"
      val next = File(candidate.parentFile, name)
      if (!next.exists()) return next
      i++
    }
  }
}
