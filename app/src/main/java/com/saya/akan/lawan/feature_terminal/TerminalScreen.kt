package com.saya.akan.lawan.feature_terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun TerminalScreen(
  viewModel: TerminalViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val listState = rememberLazyListState()

  LaunchedEffect(state.lines.size) {
    if (state.lines.isNotEmpty()) {
      listState.animateScrollToItem(state.lines.lastIndex)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Working directory & clear header
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.Terminal,
          contentDescription = null,
          tint = AccentCyan,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Direktori Kerja Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(
            text = state.workingDirectory,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = { viewModel.clearOutput() },
          modifier = Modifier.testTag("terminal_clear_btn"),
        ) {
          Icon(Icons.Filled.CleaningServices, contentDescription = "Bersihkan terminal")
        }
      }
    }

    // Quick command chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("ls -la", "pwd", "df -h", "id", "uname -a", "help").forEach { quick ->
        AssistChip(
          onClick = { viewModel.executeCommand(quick) },
          label = { Text(quick, fontFamily = MonoFontFamily, fontSize = 12.sp) },
        )
      }
    }

    // Monospace output console
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        if (state.isRunning) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(state.lines, key = { it.id }) { line ->
            val color = when {
              line.isError -> MaterialTheme.colorScheme.error
              line.isCommand -> AccentEmerald
              else -> MaterialTheme.colorScheme.onSurface
            }
            Text(
              text = line.text,
              style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp,
              ),
              color = color,
            )
          }
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Command prompt input row
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = state.commandInput,
        onValueChange = viewModel::updateCommandInput,
        placeholder = { Text("Masukkan perintah shell (contoh: ls -la)...") },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { viewModel.executeCommand() }),
        modifier = Modifier
          .weight(1f)
          .testTag("terminal_command_input"),
      )
      FilledTonalIconButton(
        onClick = { viewModel.executeCommand() },
        enabled = !state.isRunning && state.commandInput.isNotBlank(),
        modifier = Modifier.testTag("terminal_run_btn"),
      ) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Jalankan perintah")
      }
    }
  }
}
