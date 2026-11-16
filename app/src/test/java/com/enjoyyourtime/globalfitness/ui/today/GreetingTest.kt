package com.enjoyyourtime.globalfitness.ui.today

import org.junit.Assert.assertEquals
import org.junit.Test

/** The name in Hoy's greeting stays with its honorific ([greetingKeepingName]) when the two fit a line. */
class GreetingTest {
    private val always: (String) -> Boolean = { true }

    @Test
    fun aJapaneseHonorificStaysWithTheName() {
        assertEquals("こんにちは、QA さん", greetingKeepingName("こんにちは、QA さん", "QA", always))
        assertEquals("こんにちは、山田 さん", greetingKeepingName("こんにちは、山田 さん", "山田", always))
    }

    @Test
    fun whatIsMeasuredIsTheNameWithItsHonorific() {
        var measured = ""
        greetingKeepingName("こんにちは、QA さん", "QA") { measured = it; true }
        assertEquals("QA さん", measured)
    }

    @Test
    fun aNameTooLongToShareALineWithItsHonorificKeepsTheNormalSpace() {
        // Font 2.0, 320 dp: "Christopher さん" is about 350 dp in a 248 dp line.
        val text = "こんにちは、Christopher さん"
        assertEquals(text, greetingKeepingName(text, "Christopher") { it.length <= 10 })
    }

    @Test
    fun otherLanguagesKeepTheirSpaces() {
        assertEquals("Hallo, QA", greetingKeepingName("Hallo, QA", "QA", always))
        assertEquals("Hola, Ana María", greetingKeepingName("Hola, Ana María", "Ana María", always))
        assertEquals("안녕하세요, QA님", greetingKeepingName("안녕하세요, QA님", "QA", always))
        assertEquals("你好，QA", greetingKeepingName("你好，QA", "QA", always))
        assertEquals("Hi there", greetingKeepingName("Hi there", "QA", always))
    }
}
