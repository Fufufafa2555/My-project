package com.saya.akan.lawan.feature_terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class TerminalLine(
  val id: Long,
  val text: String,
  val isCommand: Boolean = false,
  val isError: Boolean = false,
)

data class TerminalUiState(
  val workingDirectory: String = "/storage/emulated/0",
  val commandInput: String = "",
  val lines: List<TerminalLine> = listOf(
    TerminalLine(1L, "KM Manager Shell Terminal — ketik 'help' untuk daftar perintah."),
  ),
  val commandHistory: List<String> = emptyList(),
  val isRunning: Boolean = false,
)

class TerminalViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(TerminalUiState())
  val uiState: StateFlow<TerminalUiState> = _uiState.asStateFlow()

  private var nextLineId = 2L

  fun openInDirectory(path: String) {
    val target = File(path)
    val resolved = if (target.exists() && target.isDirectory) target.absolutePath else path.ifBlank { "/storage/emulated/0" }
    _uiState.update { state ->
      state.copy(
        workingDirectory = resolved,
        lines = state.lines + TerminalLine(
          id = nextLineId++,
          text = "cd $resolved",
          isCommand = true,
        ),
      )
    }
  }

  fun updateCommandInput(value: String) {
    _uiState.update { it.copy(commandInput = value) }
  }

  fun clearOutput() {
    _uiState.update {
      it.copy(
        lines = listOf(TerminalLine(nextLineId++, "Terminal dibersihkan (${it.workingDirectory})")),
      )
    }
  }

  fun executeCommand(rawCommand: String = _uiState.value.commandInput) {
    val cmd = rawCommand.trim()
    if (cmd.isBlank() || _uiState.value.isRunning) return

    val cwd = _uiState.value.workingDirectory
    _uiState.update { state ->
      state.copy(
        commandInput = if (rawCommand == state.commandInput) "" else state.commandInput,
        lines = state.lines + TerminalLine(nextLineId++, "$ $cmd", isCommand = true),
        commandHistory = (listOf(cmd) + state.commandHistory.filterNot { it == cmd }).take(25),
        isRunning = true,
      )
    }

    when {
      cmd == "clear" -> {
        _uiState.update {
          it.copy(
            lines = listOf(TerminalLine(nextLineId++, "Terminal dibersihkan (${it.workingDirectory})")),
            isRunning = false,
          )
        }
        return
      }
      cmd == "help" -> {
        appendLines(
          listOf(
            "Perintah bawaan:",
            "  pwd            - Tampilkan direktori aktif",
            "  cd <folder>    - Pindah ke folder tujuan",
            "  ls -la         - Daftar seluruh file termasuk tersembunyi",
            "  df -h          - Status ruang penyimpanan",
            "  clear          - Bersihkan layar terminal",
            "  Perintah shell POSIX standar didukung (/system/bin/sh).",
          )
        )
        return
      }
      cmd == "pwd" -> {
        appendLines(listOf(cwd))
        return
      }
      cmd == "cd" || cmd.startsWith("cd ") -> {
        val arg = cmd.removePrefix("cd").trim()
        val dest = when {
          arg.isBlank() -> File("/storage/emulated/0")
          arg == ".." -> File(cwd).parentFile ?: File(cwd)
          arg.startsWith("/") -> File(arg)
          else -> File(cwd, arg)
        }.canonicalFile
        if (dest.exists() && dest.isDirectory) {
          _uiState.update {
            it.copy(
              workingDirectory = dest.absolutePath,
              lines = it.lines + TerminalLine(nextLineId++, "Direktori aktif: ${dest.absolutePath}"),
              isRunning = false,
            )
          }
        } else {
          appendLines(listOf("cd: direktori tidak ditemukan: $arg"), isError = true)
        }
        return
      }
    }

    viewModelScope.launch {
      val result = withContext(Dispatchers.IO) {
        runShellCommand(cmd, cwd)
      }
      val outputLines = buildList {
        result.stdout.lines().filterIndexed { idx, line ->
          !(idx == result.stdout.lines().lastIndex && line.isEmpty())
        }.forEach { add(TerminalLine(nextLineId++, it)) }

        result.stderr.lines().filterIndexed { idx, line ->
          !(idx == result.stderr.lines().lastIndex && line.isEmpty())
        }.forEach { add(TerminalLine(nextLineId++, it, isError = true)) }

        if (isEmpty() && result.exitCode != 0) {
          add(TerminalLine(nextLineId++, "Keluar dengan kode ${result.exitCode}", isError = true))
        } else if (isEmpty()) {
          add(TerminalLine(nextLineId++, "(selesai, kode 0)"))
        }
      }

      _uiState.update { state ->
        state.copy(
          lines = (state.lines + outputLines).takeLast(400),
          isRunning = false,
        )
      }
    }
  }

  private fun appendLines(messages: List<String>, isError: Boolean = false) {
    _uiState.update { state ->
      val newLines = messages.map { TerminalLine(nextLineId++, it, isError = isError) }
      state.copy(
        lines = (state.lines + newLines).takeLast(400),
        isRunning = false,
      )
    }
  }

  private data class ShellExecResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
  )

  private fun runShellCommand(command: String, cwdPath: String): ShellExecResult {
    return runCatching {
      val shellBin = if (File("/system/bin/sh").exists()) "/system/bin/sh" else "/bin/sh"
      val dir = File(cwdPath).takeIf { it.exists() && it.isDirectory }
      val process = ProcessBuilder(shellBin, "-c", command).apply {
        if (dir != null) directory(dir)
      }.start()

      val finished = process.waitFor(12, TimeUnit.SECONDS)
      if (!finished) {
        process.destroyForcibly()
        ShellExecResult("", "Timeout: perintah melebihi 12 detik.", -1)
      } else {
        val out = process.inputStream.bufferedReader().use { it.readText() }
        val err = process.errorStream.bufferedReader().use { it.readText() }
        ShellExecResult(out, err, process.exitValue())
      }
    }.getOrElse { ex ->
      ShellExecResult("", ex.message ?: "Gagal menjalankan perintah", -1)
    }
  }
}
