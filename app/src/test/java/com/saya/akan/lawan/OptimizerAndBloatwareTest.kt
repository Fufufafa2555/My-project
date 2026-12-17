package com.saya.akan.lawan

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.domain.ClipboardOpType
import com.saya.akan.lawan.domain.PaneSide
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.feature_bloatware.AppPackageFilter
import com.saya.akan.lawan.feature_bloatware.BloatwareViewModel
import com.saya.akan.lawan.feature_bloatware.InstalledAppItem
import com.saya.akan.lawan.feature_bloatware.RootCommandRunner
import com.saya.akan.lawan.feature_bloatware.ShellCommandOutput
import com.saya.akan.lawan.feature_bloatware.UninstallMode
import com.saya.akan.lawan.feature_filemanager.FileManagerViewModel
import com.saya.akan.lawan.feature_optimizer.DeviceHardwareProfiler
import com.saya.akan.lawan.feature_optimizer.OptimizerViewModel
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OptimizerAndBloatwareTest {

  private fun idleUntil(timeoutMs: Long = 5000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for condition", condition())
  }

  @Test
  fun `homepage persists independently per pane across restarts and falls back to default when folder missing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = FileWorkspaceRepository(context)
    val prefs = ThemePreferencesRepository(context)
    val wsRoot = runBlocking { repo.ensureWorkspaceInitialized() }
    val zeroPath = repo.getInternalStorageZeroPath()

    runBlocking {
      prefs.setLeftHomepagePath(null)
      prefs.setRightHomepagePath(null)
    }

    val customLeftHome = File(wsRoot, "PersistentHomeLeft").apply { deleteRecursively(); mkdirs() }
    val vm1 = FileManagerViewModel(repo, prefs)
    idleUntil { vm1.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vm1.uiState.value.leftPane.isLoading }

    // Navigate LEFT pane to customLeftHome and set it as homepage; RIGHT pane remains default zeroPath
    vm1.navigateTo("PersistentHomeLeft", customLeftHome.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.LEFT)
    idleUntil { vm1.uiState.value.leftPane.currentPathOrUri == customLeftHome.absolutePath && !vm1.uiState.value.leftPane.isLoading }
    vm1.setActiveSide(PaneSide.LEFT)
    vm1.setActiveAsHomepage()

    // Simulate full app restart -> new FileManagerViewModel reads persisted DataStore homepage
    val vmRestarted = FileManagerViewModel(repo, prefs)
    idleUntil { vmRestarted.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vmRestarted.uiState.value.leftPane.isLoading }
    assertEquals("Left pane must restore saved homepage after restart", customLeftHome.absolutePath, vmRestarted.uiState.value.leftPane.currentPathOrUri)
    assertEquals("Right pane must stay on default /storage/emulated/0", zeroPath, vmRestarted.uiState.value.rightPane.currentPathOrUri)

    // Delete saved homepage folder -> restart app -> verify clean fallback to default zeroPath
    assertTrue(customLeftHome.deleteRecursively())
    val vmAfterDelete = FileManagerViewModel(repo, prefs)
    idleUntil { vmAfterDelete.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vmAfterDelete.uiState.value.leftPane.isLoading }
    assertEquals("Missing homepage folder must fall back to default zeroPath", zeroPath, vmAfterDelete.uiState.value.leftPane.currentPathOrUri)
    assertEquals(zeroPath, vmAfterDelete.uiState.value.rightPane.currentPathOrUri)
  }

  @Test
  fun `dual pane copy cut and paste succeeds across internal and external directories with nested folders`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = FileWorkspaceRepository(context)
    val wsRoot = runBlocking { repo.ensureWorkspaceInitialized() }

    val internalPaneDir = File(wsRoot, "SimInternalZero/Docs").apply { deleteRecursively(); mkdirs() }
    val internalDestDir = File(wsRoot, "SimInternalZero/Backup").apply { deleteRecursively(); mkdirs() }
    val externalSdDir = File(wsRoot, "SimExternalSD_00F8/Transfer").apply { deleteRecursively(); mkdirs() }

    // Create a nested folder + file inside internalPaneDir
    val nestedDir = File(internalPaneDir, "ProjectBundle").apply { mkdirs() }
    File(nestedDir, "config.json").writeText("{\"id\":42}")
    File(internalPaneDir, "payload.bin").writeBytes(ByteArray(2048) { (it % 251).toByte() })

    val vm = FileManagerViewModel(repo)
    idleUntil { vm.uiState.value.leftPane.currentPathOrUri.isNotBlank() && !vm.uiState.value.leftPane.isLoading }

    // 1. Copy Internal -> External SD across Left -> Right panes (file + nested folder)
    vm.navigateTo("Docs", internalPaneDir.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.LEFT)
    vm.navigateTo("Transfer", externalSdDir.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.RIGHT)
    idleUntil {
      vm.uiState.value.leftPane.rawItems.any { it.name == "payload.bin" } &&
        vm.uiState.value.rightPane.currentPathOrUri == externalSdDir.absolutePath &&
        !vm.uiState.value.rightPane.isLoading
    }

    val leftNodes = vm.uiState.value.leftPane.rawItems.filter { it.name == "payload.bin" || it.name == "ProjectBundle" }
    vm.queueClipboard(ClipboardOpType.COPY, leftNodes)
    vm.setActiveSide(PaneSide.RIGHT)
    vm.pasteClipboardInActivePane()
    idleUntil {
      File(externalSdDir, "payload.bin").exists() &&
        File(externalSdDir, "ProjectBundle/config.json").exists()
    }
    assertTrue(File(internalPaneDir, "payload.bin").exists())
    assertEquals("{\"id\":42}", File(externalSdDir, "ProjectBundle/config.json").readText())

    // 2. Cut (Move) External SD -> Internal Backup directory (Right -> Left pane)
    vm.navigateTo("Backup", internalDestDir.absolutePath, StorageSource.LOCAL_WORKSPACE, null, PaneSide.LEFT)
    idleUntil { vm.uiState.value.leftPane.currentPathOrUri == internalDestDir.absolutePath && !vm.uiState.value.leftPane.isLoading }
    vm.refreshAll()
    idleUntil { vm.uiState.value.rightPane.rawItems.any { it.name == "ProjectBundle" } && !vm.uiState.value.rightPane.isLoading }

    val extNodes = vm.uiState.value.rightPane.rawItems.filter { it.name == "payload.bin" || it.name == "ProjectBundle" }
    vm.queueClipboard(ClipboardOpType.MOVE, extNodes)
    vm.setActiveSide(PaneSide.LEFT)
    vm.pasteClipboardInActivePane()
    idleUntil {
      File(internalDestDir, "payload.bin").exists() &&
        File(internalDestDir, "ProjectBundle/config.json").exists() &&
        !File(externalSdDir, "payload.bin").exists() &&
        !File(externalSdDir, "ProjectBundle").exists()
    }
    assertFalse("Moved file must be removed from external dir", File(externalSdDir, "payload.bin").exists())
    assertTrue("Moved folder must exist in internal destination", File(internalDestDir, "ProjectBundle/config.json").exists())

    File(wsRoot, "SimInternalZero").deleteRecursively()
    File(wsRoot, "SimExternalSD_00F8").deleteRecursively()
  }

  @Test
  fun `device hardware profiler supports all chipset vendors and optimizer cleans ram and storage junk`() {
    assertEquals("Qualcomm Snapdragon", DeviceHardwareProfiler.classifyChipsetVendor("qcom sm8650 pineapple"))
    assertEquals("MediaTek Dimensity / Helio", DeviceHardwareProfiler.classifyChipsetVendor("mediatek mt6989"))
    assertEquals("Samsung Exynos", DeviceHardwareProfiler.classifyChipsetVendor("samsung s5e9945 exynos"))
    assertEquals("Google Tensor", DeviceHardwareProfiler.classifyChipsetVendor("google tensor g3 zuma"))
    assertEquals("HiSilicon Kirin", DeviceHardwareProfiler.classifyChipsetVendor("hisilicon kirin hi3690"))
    assertEquals("UNISOC / Spreadtrum", DeviceHardwareProfiler.classifyChipsetVendor("unisoc ums9230"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val wsRoot = runBlocking { FileWorkspaceRepository(context).ensureWorkspaceInitialized() }
    val staleLog = File(wsRoot, "junk_trace_test.log").apply { writeText("A".repeat(4096)) }
    val appCacheDummy = File(context.cacheDir, "dummy_render.tmp").apply { writeBytes(ByteArray(2048)) }

    val vm = OptimizerViewModel(context)
    idleUntil {
      vm.uiState.value.profile != null && !vm.uiState.value.isScanningStorage &&
        vm.uiState.value.junkItems.any { it.path == staleLog.absolutePath }
    }

    vm.optimizeRamNow()
    idleUntil { !vm.uiState.value.isOptimizingRam && vm.uiState.value.lastRamReport != null }
    assertNotNull(vm.uiState.value.lastRamReport)

    vm.cleanSelectedJunk()
    idleUntil { !vm.uiState.value.isCleaningStorage && !staleLog.exists() }
    assertFalse("Stale log file must be deleted by cleaner", staleLog.exists())
    assertFalse("App cache temp file must be deleted by cleaner", appCacheDummy.exists())
    assertTrue("Cleaned byte counter must be positive", vm.uiState.value.lastCleanedBytes > 0L)
  }

  @Test
  fun `bloatware uninstaller handles non root keeping data and root purging apk and data folders`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val recordedRootCommands = mutableListOf<String>()
    val fakeRunner = object : RootCommandRunner {
      override fun isRootAvailable(): Boolean = true
      override fun runAsRoot(command: String): ShellCommandOutput {
        recordedRootCommands.add(command)
        return ShellCommandOutput(0, "Success", "")
      }
    }

    val vm = BloatwareViewModel(context, fakeRunner)
    idleUntil { !vm.uiState.value.isLoading }
    assertTrue(vm.uiState.value.hasRootAvailable)

    // Bloatware vendor detection checks across brands
    assertEquals("MIUI / HyperOS Bloatware", vm.detectBloatwareReason("com.miui.analytics", true))
    assertEquals("Samsung OneUI Bloatware", vm.detectBloatwareReason("com.samsung.android.bixby.agent", true))
    assertEquals("OPPO / Realme Bloatware", vm.detectBloatwareReason("com.heytap.market", true))
    assertEquals("Vivo / iQOO Bloatware", vm.detectBloatwareReason("com.vivo.appstore", true))

    val targetPkg = InstalledAppItem(
      packageName = "com.vendor.demo.bloat",
      appName = "Vendor Demo Bloat",
      versionName = "2.1",
      apkPath = "/system/priv-app/VendorDemo/VendorDemo.apk",
      apkSizeBytes = 1024L * 512L,
      isSystemApp = true,
      isUpdatedSystemApp = false,
      isLikelyBloatware = true,
      bloatwareReason = "Preinstall Pabrikan / Operator",
      dataPaths = listOf("/data/data/com.vendor.demo.bloat"),
    )

    // Mode 1: Non-Root -> prompts system uninstall and NEVER executes root rm -rf data purge
    vm.setUninstallMode(UninstallMode.NON_ROOT)
    vm.startUninstall(listOf(targetPkg))
    assertEquals(targetPkg, vm.uiState.value.activeNonRootPromptPkg)
    assertTrue("Non-root mode must not run root rm -rf purge commands", recordedRootCommands.isEmpty())
    vm.onNonRootPromptCompleted()

    // Mode 2: Root -> runs am force-stop, pm uninstall --user 0, AND rm -rf all data/storage directories
    vm.setUninstallMode(UninstallMode.ROOT)
    vm.setFilter(AppPackageFilter.ALL)
    vm.startUninstall(listOf(targetPkg))
    idleUntil { !vm.uiState.value.isProcessing && recordedRootCommands.any { it.contains("rm -rf") } }

    assertTrue(recordedRootCommands.any { it.contains("am force-stop \"com.vendor.demo.bloat\"") })
    assertTrue(recordedRootCommands.any { it.contains("pm uninstall --user 0 \"com.vendor.demo.bloat\"") })
    val rmCmd = recordedRootCommands.first { it.contains("rm -rf") }
    assertTrue(rmCmd.contains("/data/data/com.vendor.demo.bloat"))
    assertTrue(rmCmd.contains("/data/user/0/com.vendor.demo.bloat"))
    assertTrue(rmCmd.contains("/storage/emulated/0/Android/data/com.vendor.demo.bloat"))
    assertTrue(rmCmd.contains("/storage/emulated/0/Android/obb/com.vendor.demo.bloat"))
  }
}
