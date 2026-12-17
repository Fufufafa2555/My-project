package com.saya.akan.lawan.domain

data class ApkEntryInfo(
  val path: String,
  val compressedSize: Long,
  val uncompressedSize: Long,
  val crc32: Long,
  val method: Int,
  val isDirectory: Boolean,
  val lastModified: Long,
) {
  val compressionRatioPercent: Int
    get() = if (uncompressedSize <= 0L) 0 else (((uncompressedSize - compressedSize) * 100.0) / uncompressedSize).toInt().coerceIn(0, 100)
}

data class ApkComponentInfo(
  val type: String,
  val name: String,
  val exported: Boolean?,
  val label: String?,
)

data class ApkManifestInfo(
  val packageName: String,
  val versionName: String,
  val versionCode: Long,
  val minSdkVersion: Int?,
  val targetSdkVersion: Int?,
  val compileSdkVersion: Int?,
  val permissions: List<String>,
  val activities: List<ApkComponentInfo>,
  val services: List<ApkComponentInfo>,
  val receivers: List<ApkComponentInfo>,
  val providers: List<ApkComponentInfo>,
  val rawDecodedXml: String,
)

data class ApkSignatureInfo(
  val hasV1Signature: Boolean,
  val hasV2OrV3SigningBlock: Boolean,
  val signerEntries: List<String>,
  val subjectDn: String,
  val issuerDn: String,
  val serialNumberHex: String,
  val sigAlgName: String,
  val validFrom: String,
  val validUntil: String,
  val sha1Fingerprint: String,
  val sha256Fingerprint: String,
  val isSignatureValidNote: String,
)

data class ApkAnalysisResult(
  val apkName: String,
  val apkPathOrUri: String,
  val fileSizeBytes: Long,
  val totalUncompressedBytes: Long,
  val manifestInfo: ApkManifestInfo?,
  val manifestParseError: String?,
  val entries: List<ApkEntryInfo>,
  val dexFiles: List<ApkEntryInfo>,
  val nativeLibs: List<ApkEntryInfo>,
  val resourceEntries: List<ApkEntryInfo>,
  val signatureInfo: ApkSignatureInfo?,
  val hasResourcesArsc: Boolean,
)

// DEX & Smali Models
data class DexFieldInfo(
  val name: String,
  val typeDescriptor: String,
  val accessFlags: Int,
  val accessFlagsText: String,
  val isStatic: Boolean,
)

data class DexMethodInfo(
  val methodIndex: Int,
  val name: String,
  val returnType: String,
  val parameters: List<String>,
  val accessFlags: Int,
  val accessFlagsText: String,
  val isDirect: Boolean,
  val registerCount: Int,
  val insnsSize: Int,
  val smaliCode: String,
)

data class DexClassInfo(
  val className: String,
  val descriptor: String,
  val superClass: String,
  val sourceFile: String?,
  val accessFlagsText: String,
  val fields: List<DexFieldInfo>,
  val methods: List<DexMethodInfo>,
)

data class DexInfo(
  val fileName: String,
  val version: String,
  val fileSize: Int,
  val checksumHex: String,
  val signatureSha1Hex: String,
  val stringCount: Int,
  val typeCount: Int,
  val protoCount: Int,
  val fieldCount: Int,
  val methodCount: Int,
  val classCount: Int,
  val strings: List<String>,
  val classes: List<DexClassInfo>,
)

data class SmaliValidationResult(
  val isValid: Boolean,
  val errors: List<String>,
  val warnings: List<String>,
)

// ELF .so Models
data class ElfSectionInfo(
  val index: Int,
  val name: String,
  val typeName: String,
  val offset: Long,
  val size: Long,
  val flagsText: String,
  val indonesianExplanation: String,
)

data class ElfStringEntry(
  val sectionName: String,
  val fileOffset: Long,
  val maxByteLength: Int,
  val value: String,
)

data class ElfInfo(
  val fileName: String,
  val is64Bit: Boolean,
  val endianness: String,
  val machineArch: String,
  val elfType: String,
  val entryPointHex: String,
  val programHeaderCount: Int,
  val sectionHeaderCount: Int,
  val sections: List<ElfSectionInfo>,
  val dynamicSymbols: List<String>,
  val editableStrings: List<ElfStringEntry>,
)

// ARSC Resource Editor Models
data class ArscStringEntry(
  val poolIndex: Int,
  val value: String,
  val resourceIds: List<String>,
  val resourceNames: List<String>,
)

data class ArscResourceEntry(
  val resourceIdHex: String,
  val typeName: String,
  val entryName: String,
  val configLabel: String,
  val stringPoolIndex: Int?,
  val displayValue: String,
)

data class ArscTableInfo(
  val packageCount: Int,
  val packageName: String,
  val packageId: Int,
  val globalStringsCount: Int,
  val entries: List<ArscResourceEntry>,
  val editableStrings: List<ArscStringEntry>,
)

data class PendingResourceEdit(
  val stringPoolIndex: Int,
  val resourceName: String,
  val resourceIdHex: String,
  val originalValue: String,
  val newValue: String,
)

// APK Builder & Signer Models
data class BuildLogEntry(
  val timestampMillis: Long = System.currentTimeMillis(),
  val level: String, // INFO, WARN, ERROR, SUCCESS
  val message: String,
)

data class WorkspaceEditItem(
  val entryPath: String,
  val description: String,
  val byteSize: Long,
)
