package com.saya.akan.lawan.feature_apkanalyzer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.BuildWorkspaceEntity
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.ApkAnalysisResult
import com.saya.akan.lawan.domain.ArscTableInfo
import com.saya.akan.lawan.domain.BuildLogEntry
import com.saya.akan.lawan.domain.DexClassInfo
import com.saya.akan.lawan.domain.DexInfo
import com.saya.akan.lawan.domain.DexMethodInfo
import com.saya.akan.lawan.domain.ElfInfo
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.PendingResourceEdit
import com.saya.akan.lawan.domain.SmaliValidationResult
import com.saya.akan.lawan.feature_builder.ApkBuilderEngine
import com.saya.akan.lawan.feature_dex.DexParser
import com.saya.akan.lawan.feature_dex.ElfParser
import com.saya.akan.lawan.feature_resources.ArscParser
import com.saya.akan.lawan.feature_signer.ApkSignerEngine
import com.saya.akan.lawan.feature_signer.SigningCredentials
import com.saya.akan.lawan.feature_smali.SmaliValidator
import com.saya.akan.lawan.feature_zip.ArchiveEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class ApkStudioTab(val label: String) {
  OVERVIEW("Overview"),
  MANIFEST("Manifest"),
  DEX_SMALI("DEX & Smali"),
  ELF_SO("ELF .so"),
  RESOURCES("Resources"),
  BUILDER_SIGNER("Build & Sign"),
}

data class ApkStudioUiState(
  val activeTab: ApkStudioTab = ApkStudioTab.OVERVIEW,
  val sourceApkFile: File? = null,
  val workspaceDir: File? = null,
  val workspaceId: String = "",
  val analysis: ApkAnalysisResult? = null,
  val isLoading: Boolean = false,
  // DEX & Smali
  val selectedDexEntry: String = "classes.dex",
  val dexInfo: DexInfo? = null,
  val dexSearchQuery: String = "",
  val selectedDexClass: DexClassInfo? = null,
  val selectedDexMethod: DexMethodInfo? = null,
  val smaliEditorText: String = "",
  val smaliValidation: SmaliValidationResult? = null,
  // ELF .so
  val selectedElfEntry: String = "",
  val elfInfo: ElfInfo? = null,
  // Resources (.arsc + XML + drawables)
  val arscTable: ArscTableInfo? = null,
  val pendingArscEdits: Map<Int, PendingResourceEdit> = emptyMap(),
  val previewedResXmlPath: String? = null,
  val previewedResXmlContent: String? = null,
  val previewedImageBytes: ByteArray? = null,
  val previewedImagePath: String? = null,
  // Builder & Signer
  val pendingFileOverrides: Map<String, ByteArray> = emptyMap(),
  val buildLogs: List<BuildLogEntry> = emptyList(),
  val builtApkFile: File? = null,
  val activeCredentials: SigningCredentials? = null,
  val statusMessage: String? = null,
)

class ApkStudioViewModel(
  private val repository: FileWorkspaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ApkStudioUiState())
  val uiState: StateFlow<ApkStudioUiState> = _uiState.asStateFlow()

  val savedWorkspaces: StateFlow<List<BuildWorkspaceEntity>> = repository.buildWorkspaces
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  init {
    viewModelScope.launch {
      val root = repository.ensureWorkspaceInitialized()
      val sampleApk = File(root, "Samples/sample_demo.apk")
      if (sampleApk.exists() && _uiState.value.sourceApkFile == null) {
        loadApkFile(sampleApk, sampleApk.name)
      }
    }
  }

  fun selectTab(tab: ApkStudioTab) {
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun openApkNode(node: FileNode) {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        val local = repository.materializeToLocalFile(node.pathOrUri, node.name)
        loadApkFile(local, node.name)
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Failed to load APK: ${err.message}") }
      }
    }
  }

  fun loadApkFile(apkFile: File, displayName: String) {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, builtApkFile = null, buildLogs = emptyList()) }
      runCatching {
        val analysis = withContext(Dispatchers.IO) { ApkAnalyzerEngine.analyzeApkFile(apkFile) }
        val wsId = UUID.randomUUID().toString().take(8)
        val wsDir = File(repository.getWorkspaceRootPath(), "ApkWorkspaces/${apkFile.nameWithoutExtension}_$wsId").apply {
          mkdirs()
        }

        // Parse primary DEX if present
        val firstDex = analysis.dexFiles.firstOrNull()?.path ?: "classes.dex"
        val dexInfo = if (analysis.dexFiles.isNotEmpty()) {
          withContext(Dispatchers.IO) {
            runCatching {
              val bytes = ArchiveEngine.readEntryBytes(apkFile, firstDex)
              DexParser.parse(firstDex, bytes)
            }.getOrNull()
          }
        } else null

        // Parse first ELF .so if present
        val firstElf = analysis.nativeLibs.firstOrNull()?.path ?: ""
        val elfInfo = if (firstElf.isNotEmpty()) {
          withContext(Dispatchers.IO) {
            runCatching {
              val bytes = ArchiveEngine.readEntryBytes(apkFile, firstElf)
              ElfParser.parse(firstElf, bytes)
            }.getOrNull()
          }
        } else null

        // Parse resources.arsc if present
        val arscInfo = if (analysis.hasResourcesArsc) {
          withContext(Dispatchers.IO) {
            runCatching {
              val bytes = ArchiveEngine.readEntryBytes(apkFile, "resources.arsc")
              ArscParser.parse(bytes)
            }.getOrNull()
          }
        } else null

        val firstClass = dexInfo?.classes?.firstOrNull()
        val firstMethod = firstClass?.methods?.firstOrNull()

        repository.upsertBuildWorkspace(
          BuildWorkspaceEntity(
            workspaceId = wsId,
            name = "$displayName ($wsId)",
            sourceApkName = displayName,
            sourceApkPathOrUri = apkFile.absolutePath,
            workspaceDirPath = wsDir.absolutePath,
            pendingEditsCount = 0,
          )
        )

        _uiState.update {
          it.copy(
            sourceApkFile = apkFile,
            workspaceDir = wsDir,
            workspaceId = wsId,
            analysis = analysis,
            isLoading = false,
            selectedDexEntry = firstDex,
            dexInfo = dexInfo,
            selectedDexClass = firstClass,
            selectedDexMethod = firstMethod,
            smaliEditorText = firstMethod?.smaliCode ?: "",
            smaliValidation = null,
            selectedElfEntry = firstElf,
            elfInfo = elfInfo,
            arscTable = arscInfo,
            pendingArscEdits = emptyMap(),
            pendingFileOverrides = emptyMap(),
            previewedResXmlPath = null,
            previewedResXmlContent = null,
            previewedImageBytes = null,
            previewedImagePath = null,
            statusMessage = "Loaded $displayName (${analysis.entries.size} entries)",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "APK analysis failed: ${err.message}") }
      }
    }
  }

  // --- DEX & Smali ---
  fun loadDexEntry(dexPath: String) {
    val apk = _uiState.value.sourceApkFile ?: return
    viewModelScope.launch {
      runCatching {
        val overrideBytes = _uiState.value.pendingFileOverrides[dexPath]
        val bytes = overrideBytes ?: withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, dexPath) }
        val info = withContext(Dispatchers.IO) { DexParser.parse(dexPath, bytes) }
        val firstClass = info.classes.firstOrNull()
        val firstMethod = firstClass?.methods?.firstOrNull()
        _uiState.update {
          it.copy(
            selectedDexEntry = dexPath,
            dexInfo = info,
            selectedDexClass = firstClass,
            selectedDexMethod = firstMethod,
            smaliEditorText = firstMethod?.smaliCode ?: "",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "DEX parse error: ${err.message}") }
      }
    }
  }

  fun updateDexSearch(query: String) {
    _uiState.update { it.copy(dexSearchQuery = query) }
  }

  fun selectDexClass(cls: DexClassInfo) {
    val m = cls.methods.firstOrNull()
    _uiState.update {
      it.copy(
        selectedDexClass = cls,
        selectedDexMethod = m,
        smaliEditorText = m?.smaliCode ?: "",
        smaliValidation = null,
      )
    }
  }

  fun selectDexMethod(method: DexMethodInfo) {
    _uiState.update {
      it.copy(selectedDexMethod = method, smaliEditorText = method.smaliCode, smaliValidation = null)
    }
  }

  fun updateSmaliText(text: String) {
    _uiState.update { it.copy(smaliEditorText = text) }
  }

  fun validateAndSaveSmaliToWorkspace() {
    val s = _uiState.value
    val result = SmaliValidator.validate(s.smaliEditorText)
    _uiState.update { it.copy(smaliValidation = result) }
    if (!result.isValid) {
      _uiState.update { it.copy(statusMessage = "Smali validation failed (${result.errors.size} errors)") }
      return
    }
    val wsDir = s.workspaceDir ?: return
    val clsName = s.selectedDexClass?.className?.replace('.', '_') ?: "PatchedClass"
    val mName = s.selectedDexMethod?.name?.replace(Regex("[^A-Za-z0-9_]"), "_") ?: "method"
    val outFile = File(wsDir, "smali/$clsName/$mName.smali").apply { parentFile?.mkdirs() }
    outFile.writeText(s.smaliEditorText)
    _uiState.update { it.copy(statusMessage = "Smali validated & saved to workspace/${outFile.name}") }
  }

  /**
   * Patches a same-length or shorter UTF-8 string directly inside the active DEX file
   * and recalculates SHA-1 signature + Adler32 checksum so the DEX stays 100% valid!
   */
  fun patchDexStringConstant(oldValue: String, newValue: String) {
    val apk = _uiState.value.sourceApkFile ?: return
    val dexPath = _uiState.value.selectedDexEntry
    if (oldValue.isBlank()) return
    val oldBytes = oldValue.toByteArray(Charsets.UTF_8)
    val newBytes = newValue.toByteArray(Charsets.UTF_8)
    if (newBytes.size > oldBytes.size) {
      _uiState.update {
        it.copy(statusMessage = "Safe DEX patch requires new UTF-8 length (${newBytes.size}) <= original (${oldBytes.size}) to preserve string pool offsets.")
      }
      return
    }

    viewModelScope.launch {
      runCatching {
        val baseDex = _uiState.value.pendingFileOverrides[dexPath]
          ?: withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, dexPath) }
        // Search for [ulen][oldBytes][0x00]
        val target = byteArrayOf(oldValue.length.toByte()) + oldBytes + byteArrayOf(0)
        var foundAt = -1
        for (i in 112..(baseDex.size - target.size)) {
          var match = true
          for (j in target.indices) {
            if (baseDex[i + j] != target[j]) {
              match = false
              break
            }
          }
          if (match) {
            foundAt = i
            break
          }
        }
        require(foundAt >= 0) { "String '$oldValue' not found in DEX MUTF-8 pool" }
        val patched = baseDex.copyOf()
        patched[foundAt] = newValue.length.toByte()
        for (k in oldBytes.indices) {
          patched[foundAt + 1 + k] = if (k < newBytes.size) newBytes[k] else 0
        }
        val fixedDex = DexParser.fixDexChecksumAndSignature(patched)
        val nextOverrides = _uiState.value.pendingFileOverrides + (dexPath to fixedDex)
        val refreshed = DexParser.parse(dexPath, fixedDex)
        _uiState.update {
          it.copy(
            pendingFileOverrides = nextOverrides,
            dexInfo = refreshed,
            statusMessage = "Patched DEX string & recalculated Adler32/SHA-1 ($dexPath)",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "DEX patch failed: ${err.message}") }
      }
    }
  }

  // --- ELF .so ---
  fun loadElfEntry(elfPath: String) {
    val apk = _uiState.value.sourceApkFile ?: return
    viewModelScope.launch {
      runCatching {
        val bytes = _uiState.value.pendingFileOverrides[elfPath]
          ?: withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, elfPath) }
        val info = withContext(Dispatchers.IO) { ElfParser.parse(elfPath, bytes) }
        _uiState.update { it.copy(selectedElfEntry = elfPath, elfInfo = info) }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "ELF parse error: ${err.message}") }
      }
    }
  }

  fun patchElfString(fileOffset: Long, maxByteLength: Int, newValue: String) {
    val apk = _uiState.value.sourceApkFile ?: return
    val elfPath = _uiState.value.selectedElfEntry
    if (elfPath.isBlank()) return
    viewModelScope.launch {
      runCatching {
        val baseBytes = _uiState.value.pendingFileOverrides[elfPath]
          ?: withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, elfPath) }
        val patched = ElfParser.patchFixedLengthString(baseBytes, fileOffset, maxByteLength, newValue)
        val refreshed = ElfParser.parse(elfPath, patched)
        _uiState.update {
          it.copy(
            pendingFileOverrides = it.pendingFileOverrides + (elfPath to patched),
            elfInfo = refreshed,
            statusMessage = "Patched ELF .so string at offset 0x${fileOffset.toString(16)}",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = err.message ?: "ELF patch failed") }
      }
    }
  }

  // --- Resources (.arsc + XML + drawables) ---
  fun stageArscStringEdit(poolIndex: Int, resName: String, resIdHex: String, original: String, newValue: String) {
    val next = _uiState.value.pendingArscEdits.toMutableMap()
    if (newValue == original) {
      next.remove(poolIndex)
    } else {
      next[poolIndex] = PendingResourceEdit(poolIndex, resName, resIdHex, original, newValue)
    }
    _uiState.update { it.copy(pendingArscEdits = next) }
  }

  fun applyArscEditsToWorkspace() {
    val apk = _uiState.value.sourceApkFile ?: return
    val edits = _uiState.value.pendingArscEdits
    if (edits.isEmpty()) return
    viewModelScope.launch {
      runCatching {
        val origArsc = withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, "resources.arsc") }
        val map = edits.mapValues { it.value.newValue }
        val rebuiltArsc = withContext(Dispatchers.IO) { ArscParser.rebuildWithEditedStrings(origArsc, map) }
        val reparsed = withContext(Dispatchers.IO) { ArscParser.parse(rebuiltArsc) }
        _uiState.update {
          it.copy(
            arscTable = reparsed,
            pendingFileOverrides = it.pendingFileOverrides + ("resources.arsc" to rebuiltArsc),
            statusMessage = "Staged ${edits.size} resources.arsc edit(s) for APK build",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "ARSC rebuild failed: ${err.message}") }
      }
    }
  }

  fun previewResourceFile(path: String) {
    val apk = _uiState.value.sourceApkFile ?: return
    viewModelScope.launch {
      runCatching {
        val bytes = withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(apk, path) }
        val lower = path.lowercase()
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
          _uiState.update { it.copy(previewedImageBytes = bytes, previewedImagePath = path, previewedResXmlContent = null) }
        } else {
          val xmlText = withContext(Dispatchers.IO) { AxmlParser.decodeXml(bytes) }
          _uiState.update { it.copy(previewedResXmlPath = path, previewedResXmlContent = xmlText, previewedImageBytes = null) }
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Resource preview failed: ${err.message}") }
      }
    }
  }

  fun dismissResourcePreview() {
    _uiState.update {
      it.copy(previewedResXmlPath = null, previewedResXmlContent = null, previewedImageBytes = null, previewedImagePath = null)
    }
  }

  // --- Builder & Signer ---
  fun generateLocalSigningKey() {
    viewModelScope.launch {
      runCatching {
        val root = repository.getWorkspaceRootPath()
        val p12 = File(root, "keystores/mk_user_key.p12")
        val creds = withContext(Dispatchers.IO) {
          ApkSignerEngine.generateLocalTestKeystore(p12, "MK Manager User Key", "mkmanager")
        }
        _uiState.update {
          it.copy(
            activeCredentials = creds,
            statusMessage = "Generated local PKCS#12 keystore: mk_user_key.p12",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Key generation failed: ${err.message}") }
      }
    }
  }

  fun loadUserKeystoreUri(uri: Uri, storePass: String, alias: String, keyPass: String) {
    viewModelScope.launch {
      runCatching {
        val localKs = repository.materializeToLocalFile(uri.toString(), "user_keystore.p12")
        val creds = withContext(Dispatchers.IO) {
          ApkSignerEngine.loadKeystoreCredentials(localKs, storePass, alias, keyPass)
        }
        _uiState.update {
          it.copy(activeCredentials = creds, statusMessage = "Loaded keystore: ${creds.label}")
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = err.message ?: "Keystore error") }
      }
    }
  }

  fun buildAndOptionallySignApk(signOutput: Boolean) {
    val s = _uiState.value
    val srcApk = s.sourceApkFile ?: return
    val wsDir = s.workspaceDir ?: return
    if (signOutput && s.activeCredentials == null) {
      _uiState.update { it.copy(statusMessage = "Load a keystore or generate a local key first before signing.") }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      // Auto-apply pending ARSC edits if user hasn't staged them yet
      var overrides = s.pendingFileOverrides
      if (s.pendingArscEdits.isNotEmpty() && !overrides.containsKey("resources.arsc")) {
        runCatching {
          val orig = withContext(Dispatchers.IO) { ArchiveEngine.readEntryBytes(srcApk, "resources.arsc") }
          val rebuilt = withContext(Dispatchers.IO) {
            ArscParser.rebuildWithEditedStrings(orig, s.pendingArscEdits.mapValues { it.value.newValue })
          }
          overrides = overrides + ("resources.arsc" to rebuilt)
        }
      }

      val suffix = if (signOutput) "signed" else "unsigned"
      val outName = "${srcApk.nameWithoutExtension}_$suffix.apk"
      val result = withContext(Dispatchers.IO) {
        ApkBuilderEngine.buildNewApk(
          sourceApk = srcApk,
          workspaceDir = wsDir,
          overrideEntries = overrides,
          signingCredentials = if (signOutput) s.activeCredentials else null,
          outputFileName = outName,
        )
      }

      if (result.outputApk != null) {
        repository.upsertBuildWorkspace(
          BuildWorkspaceEntity(
            workspaceId = s.workspaceId,
            name = "${srcApk.name} (${s.workspaceId})",
            sourceApkName = srcApk.name,
            sourceApkPathOrUri = srcApk.absolutePath,
            workspaceDirPath = wsDir.absolutePath,
            pendingEditsCount = overrides.size,
            lastBuiltApkPath = result.outputApk.absolutePath,
          )
        )
      }

      _uiState.update {
        it.copy(
          isLoading = false,
          pendingFileOverrides = overrides,
          buildLogs = result.logs,
          builtApkFile = result.outputApk,
          statusMessage = if (result.success) "APK built: ${result.outputApk?.name}" else "Build failed: ${result.errorMessage}",
        )
      }
    }
  }

  fun exportBuiltApkToUri(destUri: Uri) {
    val built = _uiState.value.builtApkFile ?: return
    viewModelScope.launch {
      runCatching {
        repository.exportFileToUri(built, destUri)
        _uiState.update { it.copy(statusMessage = "Exported ${built.name} to chosen directory") }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Export failed: ${err.message}") }
      }
    }
  }

  fun clearStatus() {
    _uiState.update { it.copy(statusMessage = null) }
  }
}
