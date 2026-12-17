package com.saya.akan.lawan

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.saya.akan.lawan.core.SampleWorkspaceSeeder
import com.saya.akan.lawan.feature_apkanalyzer.ApkAnalyzerEngine
import com.saya.akan.lawan.feature_builder.ApkBuilderEngine
import com.saya.akan.lawan.feature_dex.DexParser
import com.saya.akan.lawan.feature_dex.ElfParser
import com.saya.akan.lawan.feature_editor.TextEncodingDetector
import com.saya.akan.lawan.feature_resources.ArscParser
import com.saya.akan.lawan.feature_signer.ApkSignerEngine
import com.saya.akan.lawan.feature_smali.SmaliValidator
import com.saya.akan.lawan.feature_zip.ArchiveEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MkManagerEnginesTest {

  @Test
  fun `end to end sample apk analyze dex elf arsc build and sign`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val wsRoot = SampleWorkspaceSeeder.ensureSeeded(context)
    val sampleApk = File(wsRoot, "Samples/sample_demo.apk")
    assertTrue("Sample APK should exist", sampleApk.exists())

    // 1. APK Analyzer
    val analysis = ApkAnalyzerEngine.analyzeApkFile(sampleApk)
    assertNotNull(analysis.manifestInfo)
    assertEquals("com.mk.sample", analysis.manifestInfo?.packageName)
    assertEquals("1.2.0", analysis.manifestInfo?.versionName)
    assertEquals(24, analysis.manifestInfo?.minSdkVersion)
    assertTrue(analysis.manifestInfo?.permissions?.contains("android.permission.INTERNET") == true)
    assertEquals(1, analysis.dexFiles.size)
    assertEquals(1, analysis.nativeLibs.size)
    assertTrue(analysis.signatureInfo?.hasV1Signature == true)

    // 2. Archive integrity
    val report = ArchiveEngine.testIntegrity(sampleApk)
    assertTrue("Archive CRC32 check should pass", report.isIntact)

    // 3. DEX & Smali
    val dexBytes = ArchiveEngine.readEntryBytes(sampleApk, "classes.dex")
    val dexInfo = DexParser.parse("classes.dex", dexBytes)
    assertEquals(1, dexInfo.classCount)
    assertEquals("com.mk.sample.Hello", dexInfo.classes.first().className)
    val smali = dexInfo.classes.first().methods.first().smaliCode
    assertTrue(smali.contains("const-string"))
    assertTrue(smali.contains("MK Manager Demo"))
    assertTrue(SmaliValidator.validate(smali).isValid)

    // 4. ELF .so
    val elfBytes = ArchiveEngine.readEntryBytes(sampleApk, "lib/arm64-v8a/libmkdemo.so")
    val elfInfo = ElfParser.parse("libmkdemo.so", elfBytes)
    assertTrue(elfInfo.is64Bit)
    assertTrue(elfInfo.machineArch.contains("ARM64"))
    val roStr = elfInfo.editableStrings.first { it.sectionName == ".rodata" }
    val patchedElf = ElfParser.patchFixedLengthString(elfBytes, roStr.fileOffset, roStr.maxByteLength, "MK_PATCHED")
    val reparsedElf = ElfParser.parse("libmkdemo.so", patchedElf)
    assertTrue(reparsedElf.editableStrings.any { it.value == "MK_PATCHED" })

    // 5. ARSC Resource Editor
    val arscBytes = ArchiveEngine.readEntryBytes(sampleApk, "resources.arsc")
    val arscTable = ArscParser.parse(arscBytes)
    assertEquals("com.mk.sample", arscTable.packageName)
    assertEquals("MK Sample Demo", arscTable.editableStrings[0].value)

    val rebuiltArsc = ArscParser.rebuildWithEditedStrings(arscBytes, mapOf(0 to "MK Edited App"))
    val reparsedArsc = ArscParser.parse(rebuiltArsc)
    assertEquals("MK Edited App", reparsedArsc.editableStrings[0].value)
    assertEquals("Welcome to MK Sandbox", reparsedArsc.editableStrings[1].value)

    // 6. APK Builder & Signer
    val buildDir = File(wsRoot, "TestBuild").apply { mkdirs() }
    val p12 = File(buildDir, "test_key.p12")
    val creds = ApkSignerEngine.generateLocalTestKeystore(p12, "Test Signer", "pass123")
    val buildResult = ApkBuilderEngine.buildNewApk(
      sourceApk = sampleApk,
      workspaceDir = buildDir,
      overrideEntries = mapOf(
        "resources.arsc" to rebuiltArsc,
        "lib/arm64-v8a/libmkdemo.so" to patchedElf,
      ),
      signingCredentials = creds,
      outputFileName = "sample_rebuilt_signed.apk",
    )
    assertTrue("Build should succeed: ${buildResult.errorMessage}", buildResult.success)
    val builtApk = buildResult.outputApk!!
    val rebuiltAnalysis = ApkAnalyzerEngine.analyzeApkFile(builtApk)
    assertTrue(rebuiltAnalysis.signatureInfo?.hasV1Signature == true)
    assertTrue(rebuiltAnalysis.signatureInfo?.subjectDn?.contains("Test Signer") == true)
  }

  @Test
  fun `smali validator catches unclosed method and encoding detector handles utf8`() {
    val badSmali = """
      .class public Lcom/test/A;
      .method public foo()V
          .locals 1
          return-void
    """.trimIndent()
    val res = SmaliValidator.validate(badSmali)
    assertFalse(res.isValid)
    assertTrue(res.errors.any { it.contains("Unclosed") })

    val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Halo".toByteArray()
    val decoded = TextEncodingDetector.detectAndDecode(utf8Bom)
    assertEquals("UTF-8 BOM", decoded.encodingName)
    assertEquals("Halo", decoded.text)
  }
}
