package com.enjoyyourtime.globalfitness

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No translation lost to a wrong encoding: a file written as ASCII or a legacy code page turns every
 * character it cannot hold into "?" (a run of "??", or "\?…" once the generator escapes a leading "?"),
 * and a bad read turns bytes into U+FFFD. A question keeps its single "?".
 */
class StringsEncodingTest {
    /** [path] from the repository's root, whatever folder the tests run in. */
    private fun repoDir(path: String): File? =
        generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .map { File(it, path) }
            .firstOrNull { it.isDirectory }

    @Test
    fun theAppsStringsHaveNoLostCharacters() {
        val res = repoDir("app/src/main/res")
        val files = res?.listFiles { f -> f.isDirectory && f.name.startsWith("values") }.orEmpty()
            .mapNotNull { File(it, "strings.xml").takeIf(File::isFile) }
        assertTrue("the 17 languages' strings.xml (found ${files.size})", files.size >= 17)
        val bad = files.flatMap { f ->
            TEXT.findAll(f.readText(Charsets.UTF_8)).map { it.groupValues[1] }.filter(::lost).map { "${f.parentFile?.name}: $it" }.toList()
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun theTranslationSourcesHaveNoLostCharacters() {
        val sources = repoDir("tools/i18n/src")
        val files = sources?.walk()?.filter { it.isFile && it.extension == "txt" }?.toList().orEmpty()
        assertTrue("the translation sources (found ${files.size})", files.isNotEmpty())
        val bad = files.flatMap { f ->
            f.readLines(Charsets.UTF_8).withIndex()
                .filter { (_, line) -> !line.trimStart().startsWith("#") && '=' in line && lost(line.substringAfter('=').trim()) }
                .map { (i, line) -> "${f.parentFile?.name}/${f.name}:${i + 1}: $line" }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun lostTextIsTold() {
        assertTrue(lost("\\??????"))
        assertTrue(lost("nieznany b??d"))
        assertTrue(lost("caf�"))
        assertTrue(!lost("¿Qué es?"))
        assertTrue(!lost("What is it?"))
    }

    private companion object {
        /** A text node of strings.xml (a string, or a plural's item). */
        val TEXT = Regex(">([^<]*)<")

        fun lost(value: String): Boolean = "??" in value || '�' in value || value.startsWith("\\?")
    }
}
