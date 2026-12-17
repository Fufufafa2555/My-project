package com.saya.akan.lawan.feature_editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.saya.akan.lawan.ui.theme.SyntaxColorsDark
import com.saya.akan.lawan.ui.theme.SyntaxColorsLight
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

enum class CodeLanguage(val label: String) {
  PLAIN("TXT"),
  XML("XML"),
  JSON("JSON"),
  HTML("HTML"),
  CSS("CSS"),
  JAVASCRIPT("JS"),
  JAVA("Java"),
  KOTLIN("Kotlin"),
  SMALI("Smali"),
  C("C"),
  CPP("C++"),
  PYTHON("Python"),
}

data class DecodedTextResult(
  val text: String,
  val encodingName: String,
  val charset: Charset,
)

object TextEncodingDetector {

  fun detectAndDecode(bytes: ByteArray): DecodedTextResult {
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
      return DecodedTextResult(String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8), "UTF-8 BOM", StandardCharsets.UTF_8)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
      return DecodedTextResult(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE), "UTF-16 LE", StandardCharsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
      return DecodedTextResult(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE), "UTF-16 BE", StandardCharsets.UTF_16BE)
    }

    val isPureAscii = bytes.all { (it.toInt() and 0x80) == 0 }
    if (isPureAscii) {
      return DecodedTextResult(String(bytes, StandardCharsets.UTF_8), "UTF-8 (ASCII)", StandardCharsets.UTF_8)
    }

    val strictUtf8 = runCatching {
      val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
      decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    }
    return if (strictUtf8.isSuccess) {
      DecodedTextResult(strictUtf8.getOrThrow(), "UTF-8", StandardCharsets.UTF_8)
    } else {
      DecodedTextResult(String(bytes, StandardCharsets.ISO_8859_1), "ISO-8859-1", StandardCharsets.ISO_8859_1)
    }
  }

  fun detectLanguage(fileName: String): CodeLanguage {
    return when (fileName.substringAfterLast('.', "").lowercase()) {
      "kt", "kts" -> CodeLanguage.KOTLIN
      "java" -> CodeLanguage.JAVA
      "smali" -> CodeLanguage.SMALI
      "xml", "axml" -> CodeLanguage.XML
      "html", "htm" -> CodeLanguage.HTML
      "css" -> CodeLanguage.CSS
      "js", "mjs", "ts" -> CodeLanguage.JAVASCRIPT
      "json", "json5" -> CodeLanguage.JSON
      "c", "h" -> CodeLanguage.C
      "cpp", "cc", "cxx", "hpp" -> CodeLanguage.CPP
      "py" -> CodeLanguage.PYTHON
      else -> CodeLanguage.PLAIN
    }
  }
}

class CodeSyntaxTransformation(
  private val language: CodeLanguage,
  private val isDarkTheme: Boolean,
  private val searchHighlight: String = "",
) : VisualTransformation {

  override fun filter(text: AnnotatedString): TransformedText {
    val source = text.text
    if (source.length > 60_000) {
      return TransformedText(text, OffsetMapping.Identity)
    }
    val builder = AnnotatedString.Builder(source)
    val kwColor = if (isDarkTheme) SyntaxColorsDark.Keyword else SyntaxColorsLight.Keyword
    val strColor = if (isDarkTheme) SyntaxColorsDark.StringLit else SyntaxColorsLight.StringLit
    val numColor = if (isDarkTheme) SyntaxColorsDark.NumberLit else SyntaxColorsLight.NumberLit
    val cmtColor = if (isDarkTheme) SyntaxColorsDark.Comment else SyntaxColorsLight.Comment
    val tagColor = if (isDarkTheme) SyntaxColorsDark.Tag else SyntaxColorsLight.Tag
    val regColor = if (isDarkTheme) SyntaxColorsDark.Register else SyntaxColorsLight.Register
    val annColor = if (isDarkTheme) SyntaxColorsDark.Annotation else SyntaxColorsLight.Annotation

    when (language) {
      CodeLanguage.XML, CodeLanguage.HTML -> {
        applyRegex(builder, source, Regex("</?[\\w:-]+|/?>"), tagColor, bold = true)
        applyRegex(builder, source, Regex("\\b[\\w:-]+(?=\\s*=)"), annColor)
        applyRegex(builder, source, Regex("\"[^\"]*\"|'[^']*'"), strColor)
        applyRegex(builder, source, Regex("<!--[\\s\\S]*?-->"), cmtColor)
      }
      CodeLanguage.JSON -> {
        applyRegex(builder, source, Regex("\"([^\"\\\\]|\\\\.)*\"(?=\\s*:)"), tagColor, bold = true)
        applyRegex(builder, source, Regex(":\\s*\"([^\"\\\\]|\\\\.)*\""), strColor)
        applyRegex(builder, source, Regex("\\b(true|false|null)\\b"), kwColor, bold = true)
        applyRegex(builder, source, Regex("-?\\b\\d+(\\.\\d+)?\\b"), numColor)
      }
      CodeLanguage.SMALI -> {
        applyRegex(builder, source, Regex("\\.(class|super|implements|source|field|method|end method|locals|registers|prologue|line|annotation|end annotation)\\b"), annColor, bold = true)
        applyRegex(builder, source, Regex("\\b(public|private|protected|static|final|constructor|abstract|interface|synthetic)\\b"), kwColor, bold = true)
        applyRegex(builder, source, Regex("\\b[vp]\\d+\\b"), regColor)
        applyRegex(builder, source, Regex("\\b(const-string(/jumbo)?|const(/4|/16|/high16)?|invoke-(virtual|direct|static|super|interface)|return(-void|-object)?|new-instance|iget|iput|sget|sput|if-\\w+|goto)\\b"), tagColor)
        applyRegex(builder, source, Regex("\"([^\"\\\\]|\\\\.)*\""), strColor)
        applyRegex(builder, source, Regex("#.*$", RegexOption.MULTILINE), cmtColor)
      }
      CodeLanguage.PYTHON -> {
        applyRegex(builder, source, Regex("\\b(def|class|import|from|as|return|if|elif|else|for|while|in|try|except|finally|with|pass|break|continue|True|False|None|and|or|not|lambda|yield)\\b"), kwColor, bold = true)
        applyRegex(builder, source, Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'"), strColor)
        applyRegex(builder, source, Regex("\\b\\d+(\\.\\d+)?\\b"), numColor)
        applyRegex(builder, source, Regex("#.*$", RegexOption.MULTILINE), cmtColor)
      }
      CodeLanguage.CSS -> {
        applyRegex(builder, source, Regex("[.#]?[\\w-]+(?=\\s*\\{)"), tagColor, bold = true)
        applyRegex(builder, source, Regex("\\b[\\w-]+(?=\\s*:)"), annColor)
        applyRegex(builder, source, Regex("#[0-9a-fA-F]{3,8}|\\b\\d+(px|dp|em|rem|%)\\b"), numColor)
        applyRegex(builder, source, Regex("/\\*[\\s\\S]*?\\*/"), cmtColor)
      }
      CodeLanguage.PLAIN -> Unit
      else -> {
        // Kotlin, Java, JS, C, C++
        applyRegex(
          builder,
          source,
          Regex("\\b(package|import|class|interface|object|data|sealed|enum|fun|val|var|const|override|private|public|protected|internal|return|if|else|when|for|while|do|try|catch|finally|throw|true|false|null|void|int|long|float|double|boolean|char|struct|typedef|include|define|function|let|async|await|export|default|switch|case|break|new)\\b"),
          kwColor,
          bold = true,
        )
        applyRegex(builder, source, Regex("@[A-Za-z_][A-Za-z0-9_]*|#\\w+"), annColor)
        applyRegex(builder, source, Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'"), strColor)
        applyRegex(builder, source, Regex("\\b0x[0-9a-fA-F]+\\b|\\b\\d+(\\.\\d+)?[fFlL]?\\b"), numColor)
        applyRegex(builder, source, Regex("//.*$|/\\*[\\s\\S]*?\\*/", RegexOption.MULTILINE), cmtColor)
      }
    }

    if (searchHighlight.isNotBlank()) {
      var start = 0
      while (true) {
        val idx = source.indexOf(searchHighlight, start, ignoreCase = true)
        if (idx < 0) break
        builder.addStyle(
          SpanStyle(background = Color(0xFFFBBF24).copy(alpha = 0.42f), fontWeight = FontWeight.Bold),
          idx,
          idx + searchHighlight.length,
        )
        start = idx + searchHighlight.length.coerceAtLeast(1)
      }
    }

    return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
  }

  private fun applyRegex(
    builder: AnnotatedString.Builder,
    source: String,
    regex: Regex,
    color: Color,
    bold: Boolean = false,
  ) {
    regex.findAll(source).forEach { m ->
      builder.addStyle(
        SpanStyle(color = color, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
        m.range.first,
        m.range.last + 1,
      )
    }
  }
}
