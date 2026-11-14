package com.enjoyyourtime.globalfitness.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The plurals of the layout fixes say what their number is ("November 2026 · 5 measurements"), in
 * English and Spanish, and keep every placeholder in every form.
 */
class LayoutFixStringsTest {
    private fun res(dir: String): File? =
        generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/res/$dir/strings.xml") }
            .firstOrNull { it.isFile }

    /** The items of plural [name] in [dir]'s strings.xml, by quantity. */
    private fun plural(dir: String, name: String): Map<String, String> {
        val xml = checkNotNull(res(dir)) { "$dir/strings.xml" }.readText(Charsets.UTF_8)
        val body = Regex("<plurals name=\"$name\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)
        assertNotNull("$dir: $name", body)
        return Regex("<item quantity=\"(\\w+)\">([^<]*)</item>").findAll(body!!).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun placeholders(text: String): Set<String> = Regex("%\\d+\\$[sd]").findAll(text).map { it.value }.toSet()

    @Test
    fun monthHeadingsNameTheirCount() {
        val en = plural("values", "body_history_month")
        assertEquals("%1\$s · %2\$s measurement", en["one"])
        assertEquals("%1\$s · %2\$s measurements", en["other"])
        val es = plural("values-es", "body_history_month")
        assertEquals("%1\$s · %2\$s medición", es["one"])
        assertEquals("%1\$s · %2\$s mediciones", es["other"])
    }

    @Test
    fun theChartSummaryKeepsItsNineValues() {
        val all = (1..9).map { if (it == 2) "%2\$d" else "%$it\$s" }.toSet()
        for (dir in listOf("values", "values-es")) {
            val forms = plural(dir, "chart_trend_summary")
            assertTrue("$dir: ${forms.keys}", forms.keys.containsAll(listOf("one", "other")))
            forms.forEach { (quantity, text) -> assertEquals("$dir $quantity", all, placeholders(text)) }
        }
    }
}
