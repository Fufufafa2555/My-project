package com.saya.akan.lawan.feature_smali

import com.saya.akan.lawan.domain.SmaliValidationResult

object SmaliValidator {

  fun validate(smaliText: String): SmaliValidationResult {
    val lines = smaliText.lines()
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()

    var hasClassDirective = false
    var inMethod = false
    var methodStartLine = -1
    var hasLocalsOrRegisters = false

    for ((idx, rawLine) in lines.withIndex()) {
      val lineNum = idx + 1
      val line = rawLine.trim()
      if (line.isEmpty() || line.startsWith("#")) continue

      if (line.startsWith(".class ")) {
        hasClassDirective = true
        if (!Regex("""\.class\s+.*L[\w/$]+;""").containsMatchIn(line)) {
          errors.add("Line $lineNum: Invalid .class descriptor format (expected Lpackage/Class;)")
        }
      } else if (line.startsWith(".super ")) {
        if (!Regex("""\.super\s+L[\w/$]+;""").containsMatchIn(line)) {
          errors.add("Line $lineNum: Invalid .super descriptor format")
        }
      } else if (line.startsWith(".method ")) {
        if (inMethod) {
          errors.add("Line $lineNum: Nested .method inside unclosed method (started at line $methodStartLine)")
        }
        inMethod = true
        methodStartLine = lineNum
        hasLocalsOrRegisters = false
        if (!line.contains("(") || !line.contains(")")) {
          errors.add("Line $lineNum: Method signature missing parentheses '()'")
        }
      } else if (line == ".end method") {
        if (!inMethod) {
          errors.add("Line $lineNum: Unexpected '.end method' without matching '.method'")
        } else if (!hasLocalsOrRegisters) {
          warnings.add("Line $lineNum: Method missing .locals or .registers directive")
        }
        inMethod = false
      } else if (line.startsWith(".locals ") || line.startsWith(".registers ")) {
        hasLocalsOrRegisters = true
        val count = line.substringAfter(' ').trim().toIntOrNull()
        if (count == null || count < 0 || count > 65535) {
          errors.add("Line $lineNum: Invalid register count '${line.substringAfter(' ')}'")
        }
      } else if (line.startsWith("const-string")) {
        val quoteCount = countUnescapedQuotes(line)
        if (quoteCount < 2 || quoteCount % 2 != 0) {
          errors.add("Line $lineNum: Unterminated string literal in const-string")
        }
      }
    }

    if (inMethod) {
      errors.add("Line $methodStartLine: Unclosed '.method' missing '.end method'")
    }
    if (!hasClassDirective && lines.any { it.trim().startsWith(".method") }) {
      warnings.add("Missing '.class' header directive at top of Smali file")
    }

    return SmaliValidationResult(
      isValid = errors.isEmpty(),
      errors = errors,
      warnings = warnings,
    )
  }

  private fun countUnescapedQuotes(line: String): Int {
    var count = 0
    var escaped = false
    for (ch in line) {
      if (escaped) {
        escaped = false
      } else if (ch == '\\') {
        escaped = true
      } else if (ch == '"') {
        count++
      }
    }
    return count
  }
}
