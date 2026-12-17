package com.saya.akan.lawan.feature_docs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import com.saya.akan.lawan.core.BinaryReader
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import kotlin.math.min

sealed class ParsedDocument {
  abstract val fileName: String
  abstract val formatLabel: String

  data class PdfDocument(
    override val fileName: String,
    override val formatLabel: String = "PDF",
    val localFile: File,
    val pageCount: Int,
  ) : ParsedDocument()

  data class WordDocument(
    override val fileName: String,
    override val formatLabel: String,
    val paragraphs: List<WordParagraph>,
    val tables: List<List<List<String>>>,
  ) : ParsedDocument()

  data class ExcelDocument(
    override val fileName: String,
    override val formatLabel: String,
    val sheets: List<ExcelSheet>,
  ) : ParsedDocument()

  data class PowerPointDocument(
    override val fileName: String,
    override val formatLabel: String,
    val slides: List<PptSlide>,
  ) : ParsedDocument()
}

data class WordParagraph(
  val text: String,
  val isHeading: Boolean = false,
)

data class ExcelSheet(
  val name: String,
  val rows: List<List<String>>,
)

data class PptSlide(
  val slideNumber: Int,
  val title: String,
  val bodyLines: List<String>,
  val notes: String = "",
)

object DocumentReaderEngine {

  fun parseDocument(file: File, displayName: String = file.name): ParsedDocument {
    val ext = displayName.substringAfterLast('.', file.extension).lowercase()
    return when (ext) {
      "pdf" -> openPdf(file, displayName)
      "docx" -> parseDocx(file, displayName)
      "doc" -> parseLegacyDoc(file, displayName)
      "rtf" -> parseRtf(file, displayName)
      "xlsx" -> parseXlsx(file, displayName)
      "xls" -> parseLegacyXls(file, displayName)
      "csv" -> parseCsv(file, displayName)
      "pptx" -> parsePptx(file, displayName)
      "ppt" -> parseLegacyPpt(file, displayName)
      else -> {
        // Fallback: inspect magic bytes
        val header = file.inputStream().use { ins ->
          val b = ByteArray(8)
          val n = ins.read(b)
          if (n > 0) b.copyOf(n) else ByteArray(0)
        }
        val ascii = String(header, StandardCharsets.US_ASCII)
        when {
          ascii.startsWith("%PDF") -> openPdf(file, displayName)
          header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() -> {
            ZipFile(file).use { zip ->
              when {
                zip.getEntry("word/document.xml") != null -> parseDocx(file, displayName)
                zip.getEntry("xl/workbook.xml") != null -> parseXlsx(file, displayName)
                zip.getEntry("ppt/presentation.xml") != null -> parsePptx(file, displayName)
                else -> error("Format dokumen tidak dikenali")
              }
            }
          }
          else -> parseLegacyDoc(file, displayName)
        }
      }
    }
  }

  private fun openPdf(file: File, displayName: String): ParsedDocument.PdfDocument {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val count = pfd.use { descriptor ->
      PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
    }
    return ParsedDocument.PdfDocument(
      fileName = displayName,
      localFile = file,
      pageCount = count,
    )
  }

  fun renderPdfPage(file: File, pageIndex: Int, targetWidthPx: Int = 1080): Bitmap {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
      PdfRenderer(pfd).use { renderer ->
        val safeIndex = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
        renderer.openPage(safeIndex).use { page ->
          val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1).toFloat()
          val bmpWidth = targetWidthPx.coerceIn(320, 2400)
          val bmpHeight = (page.height * scale).toInt().coerceIn(320, 3600)
          val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
          val canvas = Canvas(bitmap)
          canvas.drawColor(Color.WHITE)
          page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          return bitmap
        }
      }
    }
  }

  // ---- WORD (.docx / .doc / .rtf) ----

  fun parseDocx(file: File, displayName: String = file.name): ParsedDocument.WordDocument {
    val paragraphs = mutableListOf<WordParagraph>()
    val tables = mutableListOf<List<List<String>>>()

    ZipFile(file).use { zip ->
      val docEntry = zip.getEntry("word/document.xml")
        ?: error("File DOCX tidak memiliki word/document.xml")
      zip.getInputStream(docEntry).use { input ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        var inParagraph = false
        var inTable = false
        var inRow = false
        var inCell = false
        var isHeading = false
        val paraSb = StringBuilder()
        val cellSb = StringBuilder()
        var currentTable = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
          when (event) {
            XmlPullParser.START_TAG -> {
              val tag = parser.name
              when {
                tag == "w:tbl" || tag.endsWith(":tbl") -> {
                  inTable = true
                  currentTable = mutableListOf()
                }
                (tag == "w:tr" || tag.endsWith(":tr")) && inTable -> {
                  inRow = true
                  currentRow = mutableListOf()
                }
                (tag == "w:tc" || tag.endsWith(":tc")) && inRow -> {
                  inCell = true
                  cellSb.setLength(0)
                }
                tag == "w:p" || tag.endsWith(":p") -> {
                  inParagraph = true
                  isHeading = false
                  paraSb.setLength(0)
                }
                (tag == "w:pStyle" || tag.endsWith(":pStyle")) && inParagraph -> {
                  val styleVal = parser.getAttributeValue(null, "w:val")
                    ?: parser.getAttributeValue(null, "val") ?: ""
                  if (styleVal.contains("Heading", ignoreCase = true) ||
                    styleVal.contains("Title", ignoreCase = true)
                  ) {
                    isHeading = true
                  }
                }
                tag == "w:br" || tag.endsWith(":br") -> {
                  if (inCell) cellSb.append('\n') else if (inParagraph) paraSb.append('\n')
                }
                tag == "w:tab" || tag.endsWith(":tab") -> {
                  if (inCell) cellSb.append('\t') else if (inParagraph) paraSb.append('\t')
                }
                tag == "w:t" || tag.endsWith(":t") -> {
                  val text = parser.nextText()
                  if (inCell) {
                    cellSb.append(text)
                  } else if (inParagraph) {
                    paraSb.append(text)
                  }
                }
              }
            }
            XmlPullParser.END_TAG -> {
              val tag = parser.name
              when {
                tag == "w:p" || tag.endsWith(":p") -> {
                  val text = paraSb.toString().trim()
                  if (inCell) {
                    if (cellSb.isNotEmpty() && !cellSb.endsWith("\n")) cellSb.append(' ')
                  } else if (text.isNotEmpty()) {
                    paragraphs.add(WordParagraph(text = text, isHeading = isHeading))
                  }
                  inParagraph = false
                }
                (tag == "w:tc" || tag.endsWith(":tc")) && inRow -> {
                  currentRow.add(cellSb.toString().trim())
                  inCell = false
                }
                (tag == "w:tr" || tag.endsWith(":tr")) && inTable -> {
                  if (currentRow.isNotEmpty()) currentTable.add(currentRow)
                  inRow = false
                }
                tag == "w:tbl" || tag.endsWith(":tbl") -> {
                  if (currentTable.isNotEmpty()) tables.add(currentTable)
                  inTable = false
                }
              }
            }
          }
          event = parser.next()
        }
      }
    }

    if (paragraphs.isEmpty() && tables.isEmpty()) {
      paragraphs.add(WordParagraph("Dokumen Word kosong atau hanya berisi media non-teks."))
    }
    return ParsedDocument.WordDocument(
      fileName = displayName,
      formatLabel = "DOCX",
      paragraphs = paragraphs,
      tables = tables,
    )
  }

  fun parseLegacyDoc(file: File, displayName: String = file.name): ParsedDocument.WordDocument {
    val bytes = file.readBytes()
    // Check if zip masquerading as .doc
    if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
      return parseDocx(file, displayName).copy(formatLabel = "DOC (OOXML)")
    }
    val prefix = String(bytes.copyOf(min(bytes.size, 64)), StandardCharsets.US_ASCII)
    if (prefix.trimStart().startsWith("{\\rtf")) {
      return parseRtfBytes(bytes, displayName)
    }

    val streams = runCatching { Ole2Reader.readStreams(bytes) }.getOrNull()
    val rawWordStream = streams?.entries?.firstOrNull {
      it.key.equals("WordDocument", ignoreCase = true)
    }?.value ?: bytes

    val extracted = extractReadableDocRuns(rawWordStream)
    val paragraphs = extracted
      .split('\r', '\n')
      .map { it.trim() }
      .filter { it.length >= 2 }
      .distinct()
      .map { WordParagraph(text = it) }
      .ifEmpty {
        listOf(WordParagraph("Tidak dapat menemukan teks terbaca dalam stream biner DOC."))
      }

    return ParsedDocument.WordDocument(
      fileName = displayName,
      formatLabel = "DOC (OLE2 Binary)",
      paragraphs = paragraphs,
      tables = emptyList(),
    )
  }

  private fun parseRtf(file: File, displayName: String): ParsedDocument.WordDocument {
    return parseRtfBytes(file.readBytes(), displayName)
  }

  private fun parseRtfBytes(bytes: ByteArray, displayName: String): ParsedDocument.WordDocument {
    val raw = String(bytes, StandardCharsets.UTF_8)
    val cleaned = raw
      .replace("\\\\par\\b".toRegex(), "\n")
      .replace("\\\\line\\b".toRegex(), "\n")
      .replace("\\\\[a-zA-Z]+-?\\d* ?".toRegex(), "")
      .replace("[{}]".toRegex(), "")
    val paras = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { WordParagraph(it) }
    return ParsedDocument.WordDocument(
      fileName = displayName,
      formatLabel = "RTF",
      paragraphs = paras.ifEmpty { listOf(WordParagraph("Dokumen RTF kosong.")) },
      tables = emptyList(),
    )
  }

  // ---- EXCEL (.xlsx / .xls / .csv) ----

  fun parseXlsx(file: File, displayName: String = file.name): ParsedDocument.ExcelDocument {
    val sheets = mutableListOf<ExcelSheet>()
    ZipFile(file).use { zip ->
      val sharedStrings = zip.getEntry("xl/sharedStrings.xml")?.let { entry ->
        zip.getInputStream(entry).use { parseXlsxSharedStrings(it) }
      } ?: emptyList()

      val sheetTargets = resolveXlsxSheetTargets(zip)
      for ((sheetName, entryPath) in sheetTargets) {
        val entry = zip.getEntry(entryPath) ?: continue
        val rows = zip.getInputStream(entry).use { parseXlsxWorksheet(it, sharedStrings) }
        sheets.add(ExcelSheet(name = sheetName, rows = rows))
      }
    }
    if (sheets.isEmpty()) {
      sheets.add(ExcelSheet("Sheet1", listOf(listOf("(Kosong)"))))
    }
    return ParsedDocument.ExcelDocument(
      fileName = displayName,
      formatLabel = "XLSX",
      sheets = sheets,
    )
  }

  private fun parseXlsxSharedStrings(input: java.io.InputStream): List<String> {
    val list = mutableListOf<String>()
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(input, "UTF-8")
    var inSi = false
    val sb = StringBuilder()
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name
          if (tag == "si" || tag.endsWith(":si")) {
            inSi = true
            sb.setLength(0)
          } else if ((tag == "t" || tag.endsWith(":t")) && inSi) {
            sb.append(parser.nextText())
          }
        }
        XmlPullParser.END_TAG -> {
          val tag = parser.name
          if (tag == "si" || tag.endsWith(":si")) {
            list.add(sb.toString())
            inSi = false
          }
        }
      }
      event = parser.next()
    }
    return list
  }

  private fun resolveXlsxSheetTargets(zip: ZipFile): List<Pair<String, String>> {
    val relsMap = mutableMapOf<String, String>()
    zip.getEntry("xl/_rels/workbook.xml.rels")?.let { entry ->
      zip.getInputStream(entry).use { input ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
          if (event == XmlPullParser.START_TAG && (parser.name == "Relationship" || parser.name.endsWith(":Relationship"))) {
            val id = parser.getAttributeValue(null, "Id")
            val target = parser.getAttributeValue(null, "Target")
            if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
              val norm = target.trimStart('/').let { if (it.startsWith("xl/")) it else "xl/$it" }
              relsMap[id] = norm
            }
          }
          event = parser.next()
        }
      }
    }

    val targets = mutableListOf<Pair<String, String>>()
    zip.getEntry("xl/workbook.xml")?.let { entry ->
      zip.getInputStream(entry).use { input ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")
        var idx = 1
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
          if (event == XmlPullParser.START_TAG && (parser.name == "sheet" || parser.name.endsWith(":sheet"))) {
            val name = parser.getAttributeValue(null, "name") ?: "Sheet$idx"
            val rId = parser.getAttributeValue(null, "r:id") ?: parser.getAttributeValue(null, "id")
            val path = rId?.let { relsMap[it] } ?: "xl/worksheets/sheet$idx.xml"
            targets.add(name to path)
            idx++
          }
          event = parser.next()
        }
      }
    }
    if (targets.isEmpty()) {
      val fallback = zip.entries().toList()
        .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
        .sortedBy { it.name }
      fallback.forEachIndexed { index, entry ->
        targets.add("Sheet${index + 1}" to entry.name)
      }
    }
    return targets
  }

  private fun parseXlsxWorksheet(input: java.io.InputStream, sharedStrings: List<String>): List<List<String>> {
    val sparseRows = mutableListOf<Pair<Int, MutableMap<Int, String>>>()
    var maxCol = 0
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(input, "UTF-8")

    var currentRowIdx = 0
    var currentRowCells = mutableMapOf<Int, String>()
    var currentCellCol = 0
    var currentCellType = ""
    var inCell = false
    val inlineSb = StringBuilder()
    var cellVal = ""

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name
          when {
            tag == "row" || tag.endsWith(":row") -> {
              currentRowIdx = parser.getAttributeValue(null, "r")?.toIntOrNull() ?: (currentRowIdx + 1)
              currentRowCells = mutableMapOf()
            }
            tag == "c" || tag.endsWith(":c") -> {
              inCell = true
              val ref = parser.getAttributeValue(null, "r") ?: ""
              currentCellCol = columnIndexFromCellRef(ref) ?: currentRowCells.size
              currentCellType = parser.getAttributeValue(null, "t") ?: ""
              cellVal = ""
              inlineSb.setLength(0)
            }
            inCell && (tag == "v" || tag.endsWith(":v")) -> {
              cellVal = parser.nextText()
            }
            inCell && (tag == "t" || tag.endsWith(":t")) -> {
              inlineSb.append(parser.nextText())
            }
          }
        }
        XmlPullParser.END_TAG -> {
          val tag = parser.name
          when {
            tag == "c" || tag.endsWith(":c") -> {
              val resolved = when (currentCellType) {
                "s" -> cellVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: cellVal
                "inlineStr" -> inlineSb.toString()
                "b" -> if (cellVal == "1") "TRUE" else "FALSE"
                else -> cellVal.ifEmpty { inlineSb.toString() }
              }
              if (resolved.isNotEmpty()) {
                currentRowCells[currentCellCol] = resolved
                if (currentCellCol + 1 > maxCol) maxCol = currentCellCol + 1
              }
              inCell = false
            }
            tag == "row" || tag.endsWith(":row") -> {
              if (currentRowCells.isNotEmpty()) {
                sparseRows.add(currentRowIdx to currentRowCells)
              }
            }
          }
        }
      }
      event = parser.next()
    }

    val colCount = maxCol.coerceAtLeast(1)
    return sparseRows.map { (_, cells) ->
      (0 until colCount).map { c -> cells[c].orEmpty() }
    }
  }

  private fun columnIndexFromCellRef(ref: String): Int? {
    val letters = ref.takeWhile { it.isLetter() }.uppercase()
    if (letters.isEmpty()) return null
    var col = 0
    for (ch in letters) {
      col = col * 26 + (ch - 'A' + 1)
    }
    return col - 1
  }

  fun parseLegacyXls(file: File, displayName: String = file.name): ParsedDocument.ExcelDocument {
    val bytes = file.readBytes()
    if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
      return parseXlsx(file, displayName).copy(formatLabel = "XLS (OOXML)")
    }
    val streams = runCatching { Ole2Reader.readStreams(bytes) }.getOrNull()
    val wbBytes = streams?.entries?.firstOrNull {
      it.key.equals("Workbook", ignoreCase = true) || it.key.equals("Book", ignoreCase = true)
    }?.value

    if (wbBytes == null) {
      // Check if plain CSV saved with .xls extension
      val textPreview = String(bytes.copyOf(min(bytes.size, 256)), StandardCharsets.UTF_8)
      if (textPreview.contains(',') || textPreview.contains('\t')) {
        return parseCsv(file, displayName).copy(formatLabel = "XLS (Text)")
      }
      return ParsedDocument.ExcelDocument(
        fileName = displayName,
        formatLabel = "XLS (OLE2)",
        sheets = listOf(ExcelSheet("Sheet1", listOf(listOf("Stream Workbook tidak ditemukan")))),
      )
    }

    val sheets = Biff8Parser.parseWorkbook(wbBytes)
    return ParsedDocument.ExcelDocument(
      fileName = displayName,
      formatLabel = "XLS (BIFF8)",
      sheets = sheets.ifEmpty { listOf(ExcelSheet("Sheet1", listOf(listOf("(Kosong)")))) },
    )
  }

  private fun parseCsv(file: File, displayName: String): ParsedDocument.ExcelDocument {
    val rows = file.readLines(StandardCharsets.UTF_8).map { line ->
      parseCsvLine(line)
    }
    return ParsedDocument.ExcelDocument(
      fileName = displayName,
      formatLabel = "CSV",
      sheets = listOf(ExcelSheet("CSV", rows.ifEmpty { listOf(listOf("(Kosong)")) })),
    )
  }

  private fun parseCsvLine(line: String): List<String> {
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
      val ch = line[i]
      if (ch == '"') {
        if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
          sb.append('"')
          i++
        } else {
          inQuotes = !inQuotes
        }
      } else if (ch == ',' && !inQuotes) {
        out.add(sb.toString())
        sb.setLength(0)
      } else {
        sb.append(ch)
      }
      i++
    }
    out.add(sb.toString())
    return out
  }

  // ---- POWERPOINT (.pptx / .ppt) ----

  fun parsePptx(file: File, displayName: String = file.name): ParsedDocument.PowerPointDocument {
    val slides = mutableListOf<PptSlide>()
    ZipFile(file).use { zip ->
      val slideEntries = zip.entries().toList()
        .filter { it.name.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
        .sortedBy {
          it.name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE
        }

      for (entry in slideEntries) {
        val slideNum = entry.name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: (slides.size + 1)
        val texts = zip.getInputStream(entry).use { parseDrawingParagraphs(it) }
        val notesEntry = zip.getEntry("ppt/notesSlides/notesSlide$slideNum.xml")
        val notesText = notesEntry?.let { ne ->
          zip.getInputStream(ne).use { parseDrawingParagraphs(it) }.joinToString("\n")
        } ?: ""

        val title = texts.firstOrNull().orEmpty().ifBlank { "Slide $slideNum" }
        val body = if (texts.size > 1) texts.drop(1) else emptyList()
        slides.add(
          PptSlide(
            slideNumber = slideNum,
            title = title,
            bodyLines = body,
            notes = notesText,
          )
        )
      }
    }
    if (slides.isEmpty()) {
      slides.add(PptSlide(1, displayName, listOf("Presentasi PowerPoint kosong atau tidak memiliki slide.")))
    }
    return ParsedDocument.PowerPointDocument(
      fileName = displayName,
      formatLabel = "PPTX",
      slides = slides,
    )
  }

  private fun parseDrawingParagraphs(input: java.io.InputStream): List<String> {
    val list = mutableListOf<String>()
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(input, "UTF-8")
    var inPara = false
    val sb = StringBuilder()
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name
          if (tag == "a:p" || tag.endsWith(":p")) {
            inPara = true
            sb.setLength(0)
          } else if (inPara && (tag == "a:t" || tag.endsWith(":t"))) {
            sb.append(parser.nextText())
          }
        }
        XmlPullParser.END_TAG -> {
          val tag = parser.name
          if (tag == "a:p" || tag.endsWith(":p")) {
            val s = sb.toString().trim()
            if (s.isNotEmpty()) list.add(s)
            inPara = false
          }
        }
      }
      event = parser.next()
    }
    return list
  }

  fun parseLegacyPpt(file: File, displayName: String = file.name): ParsedDocument.PowerPointDocument {
    val bytes = file.readBytes()
    if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
      return parsePptx(file, displayName).copy(formatLabel = "PPT (OOXML)")
    }
    val streams = runCatching { Ole2Reader.readStreams(bytes) }.getOrNull()
    val pptStream = streams?.entries?.firstOrNull {
      it.key.equals("PowerPoint Document", ignoreCase = true)
    }?.value ?: bytes

    val slides = mutableListOf<PptSlide>()
    var currentTexts = mutableListOf<String>()
    var pos = 0
    while (pos + 8 <= pptStream.size) {
      val recVerInst = u16le(pptStream, pos)
      val recVer = recVerInst and 0x0F
      val recType = u16le(pptStream, pos + 2)
      val recLen = i32le(pptStream, pos + 4)
      if (recLen < 0 || pos + 8L + recLen > pptStream.size) break

      if (recVer == 0x0F) {
        // Container record: if Slide (0x03EE) starts, flush previous slide texts
        if (recType == 0x03EE && currentTexts.isNotEmpty()) {
          val num = slides.size + 1
          slides.add(
            PptSlide(
              slideNumber = num,
              title = currentTexts.firstOrNull() ?: "Slide $num",
              bodyLines = currentTexts.drop(1),
            )
          )
          currentTexts = mutableListOf()
        }
        pos += 8
      } else {
        if (recType == 0x0FA0 && recLen > 0) {
          // TextCharsAtom (UTF-16LE)
          val text = String(pptStream, pos + 8, recLen, StandardCharsets.UTF_16LE).trim()
          if (text.isNotEmpty()) {
            currentTexts.addAll(text.split('\r', '\n').map { it.trim() }.filter { it.isNotEmpty() })
          }
        } else if (recType == 0x0FA8 && recLen > 0) {
          // TextBytesAtom (ISO-8859-1)
          val text = String(pptStream, pos + 8, recLen, StandardCharsets.ISO_8859_1).trim()
          if (text.isNotEmpty()) {
            currentTexts.addAll(text.split('\r', '\n').map { it.trim() }.filter { it.isNotEmpty() })
          }
        }
        pos += 8 + recLen
      }
    }
    if (currentTexts.isNotEmpty()) {
      val num = slides.size + 1
      slides.add(
        PptSlide(
          slideNumber = num,
          title = currentTexts.firstOrNull() ?: "Slide $num",
          bodyLines = currentTexts.drop(1),
        )
      )
    }

    if (slides.isEmpty()) {
      val fallback = extractReadableDocRuns(pptStream)
        .lines().map { it.trim() }.filter { it.length >= 3 }.distinct()
      slides.add(
        PptSlide(
          slideNumber = 1,
          title = displayName,
          bodyLines = fallback.ifEmpty { listOf("Tidak dapat mengekstrak teks slide PPT.") },
        )
      )
    }
    return ParsedDocument.PowerPointDocument(
      fileName = displayName,
      formatLabel = "PPT (OLE2 Binary)",
      slides = slides,
    )
  }

  private fun extractReadableDocRuns(data: ByteArray): String {
    val sb = StringBuilder()
    val run = StringBuilder()
    // Extract ASCII printable runs (>= 4 chars)
    for (b in data) {
      val c = b.toInt() and 0xFF
      if (c in 0x20..0x7E || c == 0x0A || c == 0x0D || c == 0x09) {
        run.append(c.toChar())
      } else {
        if (run.length >= 4) {
          val str = run.toString().trim()
          if (str.any { it.isLetterOrDigit() }) {
            sb.appendLine(str)
          }
        }
        run.setLength(0)
      }
    }
    if (run.length >= 4) sb.appendLine(run.toString().trim())
    return sb.toString()
  }
}

/**
 * Pure-Kotlin OLE2 Compound File Binary Format (CFBF) reader for legacy .doc / .xls / .ppt.
 */
private object Ole2Reader {
  private val OLE2_MAGIC = byteArrayOf(
    0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
    0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
  )
  private const val ENDOFCHAIN = -2
  private const val FREESECT = -1

  fun readStreams(bytes: ByteArray): Map<String, ByteArray> {
    if (bytes.size < 512) return emptyMap()
    for (i in OLE2_MAGIC.indices) {
      if (bytes[i] != OLE2_MAGIC[i]) return emptyMap()
    }
    val sectorShift = u16le(bytes, 30)
    val sectorSize = 1 shl sectorShift
    val miniSectorShift = u16le(bytes, 32)
    val miniSectorSize = 1 shl miniSectorShift
    val firstDirSector = i32le(bytes, 48)
    val miniCutoff = i32le(bytes, 56)
    val firstMiniFatSector = i32le(bytes, 60)

    val difat = mutableListOf<Int>()
    for (i in 0 until 109) {
      val sec = i32le(bytes, 76 + i * 4)
      if (sec >= 0) difat.add(sec)
    }

    val fat = mutableListOf<Int>()
    for (fatSec in difat) {
      val off = 512 + fatSec * sectorSize
      if (off + sectorSize > bytes.size) break
      for (i in 0 until (sectorSize / 4)) {
        fat.add(i32le(bytes, off + i * 4))
      }
    }

    fun readChain(startSec: Int, maxLen: Long = Long.MAX_VALUE): ByteArray {
      val out = ByteArrayOutputStream()
      var cur = startSec
      var guard = 0
      while (cur >= 0 && cur != ENDOFCHAIN && cur != FREESECT && guard < 100000) {
        val off = 512 + cur * sectorSize
        if (off < 0 || off >= bytes.size) break
        val len = min(sectorSize, bytes.size - off)
        out.write(bytes, off, len)
        if (out.size().toLong() >= maxLen) break
        cur = fat.getOrElse(cur) { ENDOFCHAIN }
        guard++
      }
      val arr = out.toByteArray()
      return if (maxLen < arr.size) arr.copyOf(maxLen.toInt()) else arr
    }

    val dirBytes = readChain(firstDirSector)
    val miniFat = if (firstMiniFatSector >= 0) {
      val mfBytes = readChain(firstMiniFatSector)
      List(mfBytes.size / 4) { idx -> i32le(mfBytes, idx * 4) }
    } else emptyList()

    var miniStreamBytes = ByteArray(0)
    val result = linkedMapOf<String, ByteArray>()

    val entryCount = dirBytes.size / 128
    for (idx in 0 until entryCount) {
      val off = idx * 128
      val nameLen = u16le(dirBytes, off + 64).coerceIn(0, 64)
      val type = dirBytes[off + 66].toInt() and 0xFF
      if (type == 0) continue
      val rawName = if (nameLen >= 2) String(dirBytes, off, nameLen - 2, StandardCharsets.UTF_16LE) else ""
      val startSec = i32le(dirBytes, off + 116)
      val size = i32le(dirBytes, off + 120).toLong() and 0xFFFFFFFFL

      if (type == 5) { // Root Entry holds MiniStream
        miniStreamBytes = readChain(startSec, size)
      } else if (type == 2 && startSec >= 0 && size > 0L) { // Stream
        val data = if (size < miniCutoff && miniStreamBytes.isNotEmpty()) {
          val out = ByteArrayOutputStream()
          var cur = startSec
          var guard = 0
          while (cur >= 0 && cur != ENDOFCHAIN && guard < 100000) {
            val mOff = cur * miniSectorSize
            if (mOff + miniSectorSize <= miniStreamBytes.size) {
              out.write(miniStreamBytes, mOff, miniSectorSize)
            }
            if (out.size().toLong() >= size) break
            cur = miniFat.getOrElse(cur) { ENDOFCHAIN }
            guard++
          }
          val arr = out.toByteArray()
          if (arr.size > size) arr.copyOf(size.toInt()) else arr
        } else {
          readChain(startSec, size)
        }
        result[rawName] = data
      }
    }
    return result
  }
}

private object Biff8Parser {
  fun parseWorkbook(wb: ByteArray): List<ExcelSheet> {
    val sheetInfos = mutableListOf<Pair<String, Int>>()
    val sst = mutableListOf<String>()
    var pos = 0

    // Pass 1: find BOUNDSHEET & SST
    while (pos + 4 <= wb.size) {
      val recId = u16le(wb, pos)
      val recLen = u16le(wb, pos + 2)
      if (pos + 4 + recLen > wb.size) break
      val dataStart = pos + 4
      if (recId == 0x0085 && recLen >= 8) {
        val offset = i32le(wb, dataStart)
        val nameLen = wb[dataStart + 6].toInt() and 0xFF
        val flags = wb[dataStart + 7].toInt() and 0xFF
        val isUtf16 = (flags and 0x01) != 0
        val nameStart = dataStart + 8
        val sheetName = if (isUtf16 && nameStart + nameLen * 2 <= dataStart + recLen) {
          String(wb, nameStart, nameLen * 2, StandardCharsets.UTF_16LE)
        } else if (nameStart + nameLen <= dataStart + recLen) {
          String(wb, nameStart, nameLen, StandardCharsets.ISO_8859_1)
        } else {
          "Sheet${sheetInfos.size + 1}"
        }
        sheetInfos.add(sheetName to offset)
      } else if (recId == 0x00FC && recLen >= 8) {
        sst.addAll(parseSst(wb, dataStart, recLen))
      }
      pos += 4 + recLen
    }

    // Pass 2: parse cells per sheet offset
    val sheets = mutableListOf<ExcelSheet>()
    for ((name, startOff) in sheetInfos) {
      val rows = parseSheetStream(wb, startOff, sst)
      sheets.add(ExcelSheet(name, rows))
    }
    return sheets
  }

  private fun parseSst(wb: ByteArray, start: Int, len: Int): List<String> {
    val totalUnique = i32le(wb, start + 4).coerceIn(0, 50000)
    val list = mutableListOf<String>()
    var p = start + 8
    val end = start + len
    while (list.size < totalUnique && p + 3 <= end) {
      val charCount = u16le(wb, p)
      val flags = wb[p + 2].toInt() and 0xFF
      p += 3
      val isUtf16 = (flags and 0x01) != 0
      val hasAsian = (flags and 0x04) != 0
      val hasRich = (flags and 0x08) != 0
      val richRuns = if (hasRich && p + 2 <= end) u16le(wb, p).also { p += 2 } else 0
      val extBytes = if (hasAsian && p + 4 <= end) i32le(wb, p).also { p += 4 } else 0
      val byteLen = if (isUtf16) charCount * 2 else charCount
      if (p + byteLen > end) break
      val str = if (isUtf16) {
        String(wb, p, byteLen, StandardCharsets.UTF_16LE)
      } else {
        String(wb, p, byteLen, StandardCharsets.ISO_8859_1)
      }
      list.add(str)
      p += byteLen + richRuns * 4 + extBytes
    }
    return list
  }

  private fun parseSheetStream(wb: ByteArray, startOff: Int, sst: List<String>): List<List<String>> {
    if (startOff < 0 || startOff >= wb.size) return emptyList()
    val cellMap = mutableMapOf<Int, MutableMap<Int, String>>()
    var maxCol = 0
    var pos = startOff
    var started = false

    while (pos + 4 <= wb.size) {
      val recId = u16le(wb, pos)
      val recLen = u16le(wb, pos + 2)
      if (pos + 4 + recLen > wb.size) break
      val d = pos + 4
      if (recId == 0x0809) started = true
      if (started && recId == 0x000A) break // EOF

      when (recId) {
        0x00FD -> if (recLen >= 10) { // LABELSST
          val row = u16le(wb, d)
          val col = u16le(wb, d + 2)
          val sstIdx = i32le(wb, d + 6)
          val text = sst.getOrElse(sstIdx) { "" }
          cellMap.getOrPut(row) { mutableMapOf() }[col] = text
          if (col + 1 > maxCol) maxCol = col + 1
        }
        0x0203 -> if (recLen >= 14) { // NUMBER
          val row = u16le(wb, d)
          val col = u16le(wb, d + 2)
          val num = ByteBuffer.wrap(wb, d + 6, 8).order(ByteOrder.LITTLE_ENDIAN).double
          val str = if (num % 1.0 == 0.0 && num in -1e12..1e12) num.toLong().toString() else num.toString()
          cellMap.getOrPut(row) { mutableMapOf() }[col] = str
          if (col + 1 > maxCol) maxCol = col + 1
        }
        0x027E -> if (recLen >= 10) { // RK
          val row = u16le(wb, d)
          val col = u16le(wb, d + 2)
          val rk = i32le(wb, d + 6)
          cellMap.getOrPut(row) { mutableMapOf() }[col] = decodeRk(rk)
          if (col + 1 > maxCol) maxCol = col + 1
        }
        0x0204 -> if (recLen >= 8) { // LABEL
          val row = u16le(wb, d)
          val col = u16le(wb, d + 2)
          val len = u16le(wb, d + 6)
          val text = if (d + 8 + len <= d + recLen) String(wb, d + 8, len, StandardCharsets.ISO_8859_1) else ""
          cellMap.getOrPut(row) { mutableMapOf() }[col] = text
          if (col + 1 > maxCol) maxCol = col + 1
        }
      }
      pos += 4 + recLen
    }

    val colCount = maxCol.coerceAtLeast(1)
    return cellMap.keys.sorted().map { r ->
      val cols = cellMap[r].orEmpty()
      (0 until colCount).map { c -> cols[c].orEmpty() }
    }
  }

  private fun decodeRk(rk: Int): String {
    val div100 = (rk and 0x01) != 0
    val isInt = (rk and 0x02) != 0
    val v = if (isInt) {
      (rk shr 2).toDouble()
    } else {
      val bits = ((rk and 0xFFFFFFFC.toInt()).toLong() and 0xFFFFFFFFL) shl 32
      java.lang.Double.longBitsToDouble(bits)
    }
    val res = if (div100) v / 100.0 else v
    return if (res % 1.0 == 0.0 && res in -1e12..1e12) res.toLong().toString() else res.toString()
  }
}

private fun u16le(buf: ByteArray, offset: Int): Int {
  return (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)
}

private fun i32le(buf: ByteArray, offset: Int): Int {
  return (buf[offset].toInt() and 0xFF) or
    ((buf[offset + 1].toInt() and 0xFF) shl 8) or
    ((buf[offset + 2].toInt() and 0xFF) shl 16) or
    ((buf[offset + 3].toInt() and 0xFF) shl 24)
}
