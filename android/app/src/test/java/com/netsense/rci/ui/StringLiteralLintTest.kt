package com.netsense.rci.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * F2.1 String-literal lint check: ensures production Compose UI code uses stringResource(...)
 * rather than hardcoded UI literals (allowing only explicit DEMO DATA watermarks and debug-only buttons).
 */
class StringLiteralLintTest {
    @Test
    fun noHardcodedUiTextLiteralsInMainSources() {
        val candidates = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("android/app/src/main/java")
        )
        val srcRoot = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate Android main source root")

        val literalPattern = Regex("""\b(?:Text\s*\(|text\s*=)\s*""" + "\"")
        val allowedMarkers = listOf("DEMO DATA", "Create test event (Debug)", "Debug event_id:")

        val violations = mutableListOf<String>()
        srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    if (literalPattern.containsMatchIn(line) && allowedMarkers.none { line.contains(it) }) {
                        violations.add("${file.name}:${idx + 1}: ${line.trim()}")
                    }
                }
            }

        assertTrue(
            "Hardcoded UI Text literals found (move to strings.xml):\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
