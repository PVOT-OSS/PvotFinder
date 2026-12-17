// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.quality

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Test

/** The code rules that the compiler and Lint don't check. */
class HouseRulesTest {
    private val scope =
        Konsist.scopeFromProject().slice {
            !it.projectPath.removePrefix("/").startsWith(".claude/")
        }

    /** Types are imported, never written out as `org.example.Type` in code. */
    @Test
    fun codeNeverSpellsOutAFullyQualifiedName() {
        scope.files.assertFalse { file ->
            file.text
                .lineSequence()
                .filterNot { it.startsWith("package ") || it.startsWith("import ") }
                .map(::code)
                .any(QUALIFIED::containsMatchIn)
        }
    }

    @Test
    fun logsGoThroughDiagnosticsLog() {
        scope.files
            .filterNot { it.name == DIAGNOSTICS_LOG }
            .assertFalse { file -> file.hasImport { it.name == "android.util.Log" } }
    }

    @Test
    fun viewModelsAreNamedSo() {
        scope
            .classes()
            .filter { cls -> cls.parents().any { it.name == VIEW_MODEL } }
            .assertTrue { it.name.endsWith(VIEW_MODEL) }
    }

    /** Protocol and crypto modules run on the JVM, so their tests need no device. */
    @Test
    fun pureModulesStayFreeOfAndroid() {
        scope.files
            .filter { file -> PURE_MODULES.any { file.projectPath.startsWith("/$it/src/") } }
            .assertFalse { file ->
                file.hasImport { it.name.startsWith("android.") || it.name.startsWith("androidx.") }
            }
    }

    @Test
    fun librariesNeverReachIntoTheApp() {
        val (app, libraries) =
            scope.files
                .filterNot { it.projectPath.startsWith("/quality/") }
                .partition { it.projectPath.startsWith("/app/") }
        val appPackages =
            app.mapNotNull { it.packagee?.name }.toSet() -
                libraries.mapNotNull { it.packagee?.name }.toSet()
        libraries.assertFalse { file ->
            file.imports.any { it.name.substringBeforeLast('.') in appPackages }
        }
    }

    private companion object {
        const val VIEW_MODEL = "ViewModel"
        const val DIAGNOSTICS_LOG = "DiagnosticsLog"
        val PURE_MODULES =
            listOf("bluetooth/protocol", "finding", "noise", "nostr", "pairing", "report")

        /** A package path then a capitalised type, as in `org.prauga.finder.Foo`. */
        val QUALIFIED =
            Regex(
                """\b(?:org|com|android|androidx|java|javax|kotlinx|dagger)""" +
                    """(?:\.[a-z][a-z0-9_]*)+\.[A-Z]"""
            )

        /** [line] without string literals and comments, which may name types freely. */
        fun code(line: String): String =
            line.replace(Regex(""""(?:[^"\\]|\\.)*""""), "\"\"").substringBefore("//").let {
                val start = it.trimStart()
                if (start.startsWith("*") || start.startsWith("/*")) "" else it
            }
    }
}
