package com.saya.akan.lawan

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.domain.ClipboardOpType
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.PaneSide
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.categorizeExtension
import com.saya.akan.lawan.feature_docs.DocumentReaderEngine
import com.saya.akan.lawan.feature_docs.ParsedDocument
import com.saya.akan.lawan.feature_filemanager.FileFilterPreset
import com.saya.akan.lawan.feature_filemanager.FileManagerViewModel
import com.saya.akan.lawan.feature_terminal.TerminalViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileOperationsAndDocsTest {

  private fun idleUntil(timeoutMs: Long = 5000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for ViewModel state condition", condition())
  }

  @Test
  fun `package name manifest activity and app name match com saya akan lawan`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("com.saya.akan.lawan", context.packageName)
    assertEquals("com.saya.akan.lawan", BuildConfig.APPLICATION_ID)
    assertEquals("KM Manager files", context.getString(R.string.app_name))

    val pm = context.packageManager
    val activityInfo = pm.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
    assertEquals("com.saya.akan.lawan.MainActivity", activityInfo.name)
    assertEquals("com.saya.akan.lawan", activityInfo.packageName)

    val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertTrue(perms.contains(android.Manifest.permission.MANAGE_EXTERNAL_STORAGE))
    assertTrue(perms.contains(android.Manifest.permission.KILL_BACKGROUND_PROCESSES))
    assertTrue(perms.contains(android.Manifest.permission.REQUEST_DELETE_PACKAGES))
    assertTrue(perms.contains(android.Manifest.permission.QUERY_ALL_PACKAGES))
  }

  @Test
  @Config(sdk = [29])
  fun `android 10 and below manifest registers legacy external storage permissions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager
    val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertTrue("READ_EXTERNAL_STORAGE harus terdaftar di manifest", perms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE))
    assertTrue("WRITE_EXTERNAL_STORAGE harus terdaftar di manifest", perms.contains(android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
  }

  @Test
  fun `copy cut paste edit rename and delete files across directories`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = FileWorkspaceRepository(context)
    val wsRoot = runBlocking { repo.ensureWorkspaceInitialized() }

    val dirA = File(wsRoot, "TestDirA").apply { deleteRecursively(); mkdirs() }
    val dirB = File(wsRoot, "TestDirB").apply { deleteRecursively(); mkdirs() }
    val dirC = File(wsRoot, "TestDirC").apply { deleteRecursively(); mkdirs() }

    runBlocking {
      // 1. Create & Edit file in DirA
      val created = repo.createFile(
        parentPathOrUri = dirA.absolutePath,
        source = StorageSource.LOCAL_WORKSPACE,
        treeRootUri = null,
        fileName = "note.txt",
        initialContent = "Original".toByteArray(),
      )
      assertNotNull(created)
      repo.writeBytes(created!!.pathOrUri, StorageSource.LOCAL_WORKSPACE, "Edited Content".toByteArray())
      assertEquals("Edited Content", File(dirA, "note.txt").readText())

      // 2. Copy DirA/note.txt -> DirB
      val copiedCount = repo.copyOrMoveNodes(
        nodes = listOf(created),
        targetDirPathOrUri = dirB.absolutePath,
        targetSource = StorageSource.LOCAL_WORKSPACE,
        targetTreeRootUri = null,
        isMove = false,
      )
      assertEquals(1, copiedCount)
      assertTrue(File(dirA, "note.txt").exists())
      assertTrue(File(dirB, "note.txt").exists())
      assertEquals("Edited Content", File(dirB, "note.txt").readText())

      // 3. Cut (Move) DirB/note.txt -> DirC
      val dirBNodes = repo.listDirectory(dirB.absolutePath, StorageSource.LOCAL_WORKSPACE)
      val nodeInB = dirBNodes.first { it.name == "note.txt" }
      val movedCount = repo.copyOrMoveNodes(
        nodes = listOf(nodeInB),
        targetDirPathOrUri = dirC.absolutePath,
        targetSource = StorageSource.LOCAL_WORKSPACE,
        targetTreeRootUri = null,
        isMove = true,
      )
      assertEquals(1, movedCount)
      assertFalse("Source file in DirB should be removed after Cut/Move", File(dirB, "note.txt").exists())
      assertTrue("Destination file in DirC should exist", File(dirC, "note.txt").exists())

      // 4. Rename & Delete
      val nodeInC = repo.listDirectory(dirC.absolutePath, StorageSource.LOCAL_WORKSPACE).first { it.name == "note.txt" }
      assertTrue(repo.renameNode(nodeInC, "renamed_note.txt"))
      assertTrue(File(dirC, "renamed_note.txt").exists())
      val renamedNode = repo.listDirectory(dirC.absolutePath, StorageSource.LOCAL_WORKSPACE).first { it.name == "renamed_note.txt" }
      assertEquals(1, repo.deleteNodes(listOf(renamedNode)))
      assertFalse(File(dirC, "renamed_note.txt").exists())
    }

    // 5. Dual-Pane ViewModel starts both panes at folder 0 & handles Clipboard Copy / Cut-Paste flow
    val vm = FileManagerViewModel(repo)
    idleUntil { vm.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vm.uiState.value.leftPane.isLoading }
    val zeroPath = repo.getInternalStorageZeroPath()
    assertEquals(zeroPath, vm.uiState.value.leftPane.currentPathOrUri)
    assertEquals(zeroPath, vm.uiState.value.rightPane.currentPathOrUri)
    assertEquals("0", vm.uiState.value.leftPane.title)
    assertEquals("0", vm.uiState.value.rightPane.title)

    vm.navigateTo("TestDirA", dirA.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.LEFT)
    vm.navigateTo("TestDirB", dirB.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.RIGHT)
    idleUntil {
      vm.uiState.value.leftPane.rawItems.any { it.name == "note.txt" } &&
        vm.uiState.value.rightPane.currentPathOrUri == dirB.absolutePath &&
        !vm.uiState.value.rightPane.isLoading
    }

    val itemA = vm.uiState.value.leftPane.rawItems.first { it.name == "note.txt" }
    vm.queueClipboard(ClipboardOpType.COPY, listOf(itemA))
    vm.setActiveSide(PaneSide.RIGHT)
    vm.pasteClipboardInActivePane()
    idleUntil { File(dirB, "note.txt").exists() && vm.uiState.value.rightPane.rawItems.any { it.name == "note.txt" } }
    assertTrue("Clipboard copy paste into DirB should succeed", File(dirB, "note.txt").exists())

    val itemB = vm.uiState.value.rightPane.rawItems.first { it.name == "note.txt" }
    vm.queueClipboard(ClipboardOpType.MOVE, listOf(itemB))
    vm.navigateTo("TestDirC", dirC.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.RIGHT)
    idleUntil { vm.uiState.value.rightPane.currentPathOrUri == dirC.absolutePath && !vm.uiState.value.rightPane.isLoading }

    vm.pasteClipboardInActivePane()
    idleUntil { File(dirC, "note.txt").exists() && !File(dirB, "note.txt").exists() }
    assertFalse("Clipboard cut source in DirB should be removed", File(dirB, "note.txt").exists())
    assertTrue("Clipboard cut paste into DirC should exist", File(dirC, "note.txt").exists())

    dirA.deleteRecursively()
    dirB.deleteRecursively()
    dirC.deleteRecursively()
  }

  @Test
  fun `document reader parses docx xlsx pptx and categorizes media and office formats`() {
    assertEquals(FileCategory.AUDIO, categorizeExtension("mp3", false))
    assertEquals(FileCategory.AUDIO, categorizeExtension("flac", false))
    assertEquals(FileCategory.AUDIO, categorizeExtension("opus", false))
    assertEquals(FileCategory.VIDEO, categorizeExtension("mp4", false))
    assertEquals(FileCategory.VIDEO, categorizeExtension("mkv", false))
    assertEquals(FileCategory.PDF, categorizeExtension("pdf", false))
    assertEquals(FileCategory.DOC_WORD, categorizeExtension("doc", false))
    assertEquals(FileCategory.DOC_WORD, categorizeExtension("docx", false))
    assertEquals(FileCategory.DOC_EXCEL, categorizeExtension("xls", false))
    assertEquals(FileCategory.DOC_EXCEL, categorizeExtension("xlsx", false))
    assertEquals(FileCategory.DOC_PPT, categorizeExtension("ppt", false))
    assertEquals(FileCategory.DOC_PPT, categorizeExtension("pptx", false))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val tmpDir = File(context.cacheDir, "doc_test").apply { deleteRecursively(); mkdirs() }

    // DOCX
    val docx = File(tmpDir, "sample.docx")
    ZipOutputStream(FileOutputStream(docx)).use { zos ->
      zos.putNextEntry(ZipEntry("word/document.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:body>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Laporan KM</w:t></w:r></w:p>
            <w:p><w:r><w:t>Isi dokumen Word lengkap.</w:t></w:r></w:p>
            <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Kolom 1</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Nilai A</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
          </w:body>
        </w:document>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
    }
    val parsedWord = DocumentReaderEngine.parseDocument(docx) as ParsedDocument.WordDocument
    assertEquals("Laporan KM", parsedWord.paragraphs[0].text)
    assertTrue(parsedWord.paragraphs[0].isHeading)
    assertEquals("Isi dokumen Word lengkap.", parsedWord.paragraphs[1].text)
    assertEquals("Kolom 1", parsedWord.tables[0][0][0])

    // XLSX
    val xlsx = File(tmpDir, "budget.xlsx")
    ZipOutputStream(FileOutputStream(xlsx)).use { zos ->
      zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <sst><si><t>Item</t></si><si><t>Total</t></si><si><t>APK Build</t></si></sst>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("xl/workbook.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets><sheet name="Anggaran" r:id="rId1"/></sheets>
        </workbook>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <worksheet><sheetData>
          <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
          <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>4500</v></c></row>
        </sheetData></worksheet>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
    }
    val parsedExcel = DocumentReaderEngine.parseDocument(xlsx) as ParsedDocument.ExcelDocument
    assertEquals("Anggaran", parsedExcel.sheets[0].name)
    assertEquals(listOf("Item", "Total"), parsedExcel.sheets[0].rows[0])
    assertEquals(listOf("APK Build", "4500"), parsedExcel.sheets[0].rows[1])

    // PPTX
    val pptx = File(tmpDir, "deck.pptx")
    ZipOutputStream(FileOutputStream(pptx)).use { zos ->
      zos.putNextEntry(ZipEntry("ppt/presentation.xml"))
      zos.write("<presentation/>".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
      zos.write(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld><p:spTree>
            <p:sp><p:txBody><a:p><a:r><a:t>Judul Presentasi</a:t></a:r></a:p><a:p><a:r><a:t>Poin Pertama</a:t></a:r></a:p></p:txBody></p:sp>
          </p:spTree></p:cSld>
        </p:sld>
        """.trimIndent().toByteArray()
      )
      zos.closeEntry()
    }
    val parsedPpt = DocumentReaderEngine.parseDocument(pptx) as ParsedDocument.PowerPointDocument
    assertEquals(1, parsedPpt.slides.size)
    assertEquals("Judul Presentasi", parsedPpt.slides[0].title)
    assertEquals(listOf("Poin Pertama"), parsedPpt.slides[0].bodyLines)

    tmpDir.deleteRecursively()
  }

  @Test
  fun `overflow menu actions filter hidden files swap panes homepage and terminal work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = FileWorkspaceRepository(context)
    val prefs = ThemePreferencesRepository(context)
    val wsRoot = runBlocking { repo.ensureWorkspaceInitialized() }

    val testDir = File(wsRoot, "OverflowTestDir").apply { deleteRecursively(); mkdirs() }
    File(testDir, ".secret_config").writeText("hidden")
    File(testDir, "app_demo.apk").writeText("apk")
    File(testDir, "notes.txt").writeText("text")
    File(testDir, "SubFolder").mkdirs()

    val vm = FileManagerViewModel(repo, prefs)
    idleUntil { vm.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vm.uiState.value.leftPane.isLoading }

    vm.navigateTo("OverflowTestDir", testDir.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.LEFT)
    idleUntil {
      vm.uiState.value.leftPane.currentPathOrUri == testDir.absolutePath &&
        !vm.uiState.value.leftPane.isLoading
    }

    // Hidden files excluded by default, then shown when toggled
    assertFalse(vm.uiState.value.showHiddenFiles)
    assertFalse(vm.uiState.value.leftPane.displayedItems.any { it.name == ".secret_config" })
    vm.toggleShowHiddenFiles()
    assertTrue(vm.uiState.value.showHiddenFiles)
    assertTrue(vm.uiState.value.leftPane.displayedItems.any { it.name == ".secret_config" })

    // Filter by APK_AND_ARCHIVE & extension
    vm.setFilter(FileFilterPreset.APK_AND_ARCHIVE, "apk")
    assertTrue(vm.uiState.value.hasActiveFilter)
    assertTrue(vm.uiState.value.leftPane.displayedItems.any { it.name == "app_demo.apk" })
    assertFalse(vm.uiState.value.leftPane.displayedItems.any { it.name == "notes.txt" })
    vm.clearFilter()
    assertFalse(vm.uiState.value.hasActiveFilter)
    assertTrue(vm.uiState.value.leftPane.displayedItems.any { it.name == "notes.txt" })

    // Swap left and right panes
    val rightBefore = vm.uiState.value.rightPane.currentPathOrUri
    vm.swapLeftAndRightPanes()
    assertEquals(testDir.absolutePath, vm.uiState.value.rightPane.currentPathOrUri)
    assertEquals(rightBefore, vm.uiState.value.leftPane.currentPathOrUri)

    // Set active pane as homepage
    vm.setActiveSide(PaneSide.RIGHT)
    vm.setActiveAsHomepage()
    assertEquals(testDir.absolutePath, vm.uiState.value.homepagePath)

    // Terminal executes real shell commands in target directory
    val terminalVm = TerminalViewModel()
    terminalVm.openInDirectory(testDir.absolutePath)
    assertEquals(testDir.absolutePath, terminalVm.uiState.value.workingDirectory)
    terminalVm.executeCommand("pwd")
    assertTrue(terminalVm.uiState.value.lines.any { it.text == testDir.absolutePath })
    terminalVm.executeCommand("ls -a")
    idleUntil { !terminalVm.uiState.value.isRunning }
    assertTrue(terminalVm.uiState.value.lines.any { it.text.contains(".secret_config") })

    testDir.deleteRecursively()
  }
}
