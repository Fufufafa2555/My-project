package com.saya.akan.lawan.feature_docs

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.AccentRose
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun DocumentViewerScreen(
  viewModel: DocumentViewerViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current

  val openDocLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      runCatching {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val mime = context.contentResolver.getType(it) ?: "application/pdf"
      var name = it.lastPathSegment?.substringAfterLast('/') ?: "document"
      context.contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) name = c.getString(idx) ?: name
        }
      }
      viewModel.openExternalUri(it, name, mime)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          openDocLauncher.launch(
            arrayOf(
              "application/pdf",
              "application/msword",
              "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
              "application/vnd.ms-excel",
              "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
              "application/vnd.ms-powerpoint",
              "application/vnd.openxmlformats-officedocument.presentationml.presentation",
              "text/csv",
            )
          )
        },
        modifier = Modifier.testTag("doc_pick_file_btn"),
      ) {
        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Pilih PDF / Office")
      }

      uiState.parsedDocument?.let { doc ->
        val badgeColor = when (doc) {
          is ParsedDocument.PdfDocument -> AccentRose
          is ParsedDocument.WordDocument -> AccentCyan
          is ParsedDocument.ExcelDocument -> AccentEmerald
          is ParsedDocument.PowerPointDocument -> AccentAmber
        }
        MonoTagChip(label = doc.formatLabel, color = badgeColor)
        Text(
          text = doc.fileName,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (uiState.isLoading) {
      Spacer(Modifier.height(6.dp))
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    uiState.errorMessage?.let { err ->
      Spacer(Modifier.height(8.dp))
      Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = err,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    Spacer(Modifier.height(8.dp))

    when (val doc = uiState.parsedDocument) {
      null -> {
        MonochromeSectionCard(
          title = "Pembaca Dokumen PDF & Microsoft Office",
          subtitle = "Mendukung PDF, Word (.doc/.docx), Excel (.xls/.xlsx/.csv), dan PowerPoint (.ppt/.pptx) secara lokal.",
          icon = Icons.Filled.Description,
        ) {
          Text(
            text = "Ketuk dokumen langsung dari File Manager atau gunakan tombol 'Pilih PDF / Office' di atas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      is ParsedDocument.PdfDocument -> {
        PdfViewerPane(
          doc = doc,
          uiState = uiState,
          onPrevPage = { viewModel.goToPdfPage(uiState.pdfPageIndex - 1) },
          onNextPage = { viewModel.goToPdfPage(uiState.pdfPageIndex + 1) },
          onZoomOut = { viewModel.setPdfZoom(uiState.pdfZoom - 0.25f) },
          onZoomIn = { viewModel.setPdfZoom(uiState.pdfZoom + 0.25f) },
        )
      }

      is ParsedDocument.WordDocument -> {
        WordViewerPane(
          doc = doc,
          fontSizeSp = uiState.textFontSizeSp,
          searchQuery = uiState.searchQuery,
          onSearchChange = viewModel::updateSearchQuery,
          onAdjustFont = viewModel::adjustFontSize,
          onCopyAll = {
            val allText = doc.paragraphs.joinToString("\n\n") { it.text }
            clipboardManager.setText(AnnotatedString(allText))
          },
        )
      }

      is ParsedDocument.ExcelDocument -> {
        ExcelViewerPane(
          doc = doc,
          selectedSheetIndex = uiState.selectedSheetIndex,
          searchQuery = uiState.searchQuery,
          onSelectSheet = viewModel::selectExcelSheet,
          onSearchChange = viewModel::updateSearchQuery,
        )
      }

      is ParsedDocument.PowerPointDocument -> {
        PowerPointViewerPane(
          doc = doc,
          selectedSlideIndex = uiState.selectedSlideIndex,
          onSelectSlide = viewModel::selectSlide,
        )
      }
    }
  }
}

@Composable
private fun PdfViewerPane(
  doc: ParsedDocument.PdfDocument,
  uiState: DocumentViewerUiState,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onZoomOut: () -> Unit,
  onZoomIn: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      shape = MaterialTheme.shapes.small,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onPrevPage, enabled = uiState.pdfPageIndex > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Halaman sebelumnya")
          }
          Text(
            text = "Hal ${uiState.pdfPageIndex + 1} / ${doc.pageCount.coerceAtLeast(1)}",
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.testTag("pdf_page_indicator"),
          )
          IconButton(onClick = onNextPage, enabled = uiState.pdfPageIndex < doc.pageCount - 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Halaman berikutnya")
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onZoomOut) {
            Icon(Icons.Filled.ZoomOut, contentDescription = "Perkecil")
          }
          Text("${(uiState.pdfZoom * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
          IconButton(onClick = onZoomIn) {
            Icon(Icons.Filled.ZoomIn, contentDescription = "Perbesar")
          }
        }
      }
    }

    Spacer(Modifier.height(8.dp))
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .background(Color(0xFF1A1D22), RoundedCornerShape(8.dp))
        .verticalScroll(rememberScrollState())
        .horizontalScroll(rememberScrollState())
        .padding(8.dp),
      contentAlignment = Alignment.TopCenter,
    ) {
      uiState.pdfBitmap?.let { bmp ->
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Halaman PDF ${uiState.pdfPageIndex + 1}",
          contentScale = ContentScale.FillWidth,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("pdf_rendered_image"),
        )
      }
    }
  }
}

@Composable
private fun WordViewerPane(
  doc: ParsedDocument.WordDocument,
  fontSizeSp: Int,
  searchQuery: String,
  onSearchChange: (String) -> Unit,
  onAdjustFont: (Int) -> Unit,
  onCopyAll: () -> Unit,
) {
  val filtered = if (searchQuery.isBlank()) doc.paragraphs else {
    doc.paragraphs.filter { it.text.contains(searchQuery.trim(), ignoreCase = true) }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = { Text("Cari teks...") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier.weight(1f),
      )
      IconButton(onClick = { onAdjustFont(-1) }) {
        Text("A-", style = MaterialTheme.typography.labelLarge)
      }
      IconButton(onClick = { onAdjustFont(1) }) {
        Text("A+", style = MaterialTheme.typography.labelLarge)
      }
      IconButton(onClick = onCopyAll) {
        Icon(Icons.Filled.ContentCopy, contentDescription = "Salin semua teks")
      }
    }

    Spacer(Modifier.height(8.dp))

    Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(filtered) { p ->
          Text(
            text = p.text,
            style = if (p.isHeading) {
              MaterialTheme.typography.titleMedium.copy(
                fontSize = (fontSizeSp + 4).sp,
                fontWeight = FontWeight.Bold,
              )
            } else {
              MaterialTheme.typography.bodyMedium.copy(
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 6).sp,
              )
            },
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        if (doc.tables.isNotEmpty()) {
          item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Tabel Dokumen (${doc.tables.size})", style = MaterialTheme.typography.titleSmall)
          }
          itemsIndexed(doc.tables) { tIdx, table ->
            Surface(
              shape = RoundedCornerShape(6.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            ) {
              Column {
                Text(
                  "Tabel #${tIdx + 1}",
                  style = MaterialTheme.typography.labelSmall,
                  color = AccentCyan,
                  modifier = Modifier.padding(6.dp),
                )
                table.forEach { row ->
                  Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                    row.forEach { cell ->
                      Text(
                        text = cell,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                          .width(140.dp)
                          .padding(6.dp),
                      )
                    }
                  }
                  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ExcelViewerPane(
  doc: ParsedDocument.ExcelDocument,
  selectedSheetIndex: Int,
  searchQuery: String,
  onSelectSheet: (Int) -> Unit,
  onSearchChange: (String) -> Unit,
) {
  val safeIdx = selectedSheetIndex.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0))
  val sheet = doc.sheets.getOrNull(safeIdx)
  val rows = sheet?.rows.orEmpty().let { allRows ->
    if (searchQuery.isBlank()) allRows else {
      allRows.filter { r -> r.any { it.contains(searchQuery.trim(), ignoreCase = true) } }
    }
  }
  val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1

  Column(modifier = Modifier.fillMaxSize()) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      itemsIndexed(doc.sheets) { idx, sh ->
        FilterChip(
          selected = idx == safeIdx,
          onClick = { onSelectSheet(idx) },
          label = { Text("${sh.name} (${sh.rows.size})") },
        )
      }
    }

    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchChange,
      placeholder = { Text("Filter baris di ${sheet?.name ?: "Sheet"}...") },
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))

    Surface(
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      val hScroll = rememberScrollState()
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .horizontalScroll(hScroll),
      ) {
        // Column Letter Header
        item(key = "excel_header") {
          Row(
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .width(46.dp)
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text("#", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
            }
            for (c in 0 until colCount) {
              VerticalDivider(modifier = Modifier.height(30.dp))
              Text(
                text = excelColName(c),
                style = MaterialTheme.typography.labelMedium.copy(
                  fontFamily = MonoFontFamily,
                  fontWeight = FontWeight.Bold,
                ),
                color = AccentEmerald,
                modifier = Modifier
                  .width(124.dp)
                  .padding(horizontal = 8.dp, vertical = 6.dp),
              )
            }
          }
          HorizontalDivider()
        }

        itemsIndexed(rows) { rIdx, row ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .width(46.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "${rIdx + 1}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            for (c in 0 until colCount) {
              VerticalDivider(modifier = Modifier.height(34.dp))
              Text(
                text = row.getOrNull(c).orEmpty(),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .width(124.dp)
                  .padding(horizontal = 8.dp, vertical = 6.dp),
              )
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
      }
    }
  }
}

@Composable
private fun PowerPointViewerPane(
  doc: ParsedDocument.PowerPointDocument,
  selectedSlideIndex: Int,
  onSelectSlide: (Int) -> Unit,
) {
  val safeIdx = selectedSlideIndex.coerceIn(0, (doc.slides.size - 1).coerceAtLeast(0))
  val slide = doc.slides.getOrNull(safeIdx)

  Column(modifier = Modifier.fillMaxSize()) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      shape = MaterialTheme.shapes.small,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(onClick = { onSelectSlide(safeIdx - 1) }, enabled = safeIdx > 0) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Slide sebelumnya")
        }
        Text(
          text = "Slide ${safeIdx + 1} / ${doc.slides.size}",
          style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
        )
        IconButton(onClick = { onSelectSlide(safeIdx + 1) }, enabled = safeIdx < doc.slides.lastIndex) {
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Slide berikutnya")
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    slide?.let { s ->
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.5.dp, AccentAmber.copy(alpha = 0.6f)),
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          MonoTagChip(label = "SLIDE ${s.slideNumber}", color = AccentAmber)
          Text(
            text = s.title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          if (s.bodyLines.isEmpty()) {
            Text(
              text = "(Tidak ada teks isi tambahan pada slide ini)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            s.bodyLines.forEach { line ->
              Text(
                text = "• $line",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          if (s.notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp)) {
                Text("Catatan Pembicara", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                Spacer(Modifier.height(4.dp))
                Text(s.notes, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.heightIn(min = 48.dp),
    ) {
      itemsIndexed(doc.slides) { idx, s ->
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = if (idx == safeIdx) AccentAmber.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, if (idx == safeIdx) AccentAmber else MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier
            .width(120.dp)
            .clickable { onSelectSlide(idx) },
        ) {
          Column(modifier = Modifier.padding(8.dp)) {
            Text("Slide ${s.slideNumber}", style = MaterialTheme.typography.labelSmall, color = AccentAmber)
            Text(s.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

private fun excelColName(index: Int): String {
  var n = index
  val sb = StringBuilder()
  while (n >= 0) {
    sb.insert(0, ('A' + (n % 26)))
    n = n / 26 - 1
  }
  return sb.toString()
}
