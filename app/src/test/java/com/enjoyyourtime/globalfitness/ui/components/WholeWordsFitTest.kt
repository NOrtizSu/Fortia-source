package com.enjoyyourtime.globalfitness.ui.components

import androidx.compose.ui.text.style.LineBreak
import com.enjoyyourtime.globalfitness.ui.theme.AppLineBreak
import com.enjoyyourtime.globalfitness.ui.theme.appWordBreak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What Hoy's cards take for "every word whole" ([breaksBetweenWords], the check of [fitsWholeWords])
 * on the app's real strings, and how a title and a value share a line ([fitsBeside]).
 */
class WholeWordsFitTest {
    @Test
    fun aHindiWordIsNotSplitAfterAVowelSignOrBeforeIt() {
        // "आज का खाना" (food today): खा|ना puts a line break after the vowel sign ा (a combining mark).
        val food = "आज का खाना"
        assertFalse(breaksBetweenWords(food, listOf(8)))
        assertFalse(breaksBetweenWords(food, listOf(7)))
        // At the space before it: between words.
        assertTrue(breaksBetweenWords(food, listOf(6)))
        // "आज का पानी" (water today): पा|नी.
        assertFalse(breaksBetweenWords("आज का पानी", listOf(8)))
        // A virama ("हफ़्ते", this week's): हफ़्|ते.
        val week = "इस हफ़्ते की मांसपेशियां"
        assertFalse(breaksBetweenWords(week, listOf(week.indexOf("ते"))))
        assertTrue(breaksBetweenWords(week, listOf(week.indexOf("की"))))
    }

    @Test
    fun koreanBreaksAtItsSpacesForHoysCards() {
        // "오늘의 식단" (food today): Korean puts spaces between words.
        assertFalse(breaksBetweenWords("오늘의 식단", listOf(5), hangulBreaksAnywhere = false))
        assertFalse(breaksBetweenWords("오늘의 식단", listOf(1), hangulBreaksAnywhere = false))
        assertTrue(breaksBetweenWords("오늘의 식단", listOf(4), hangulBreaksAnywhere = false))
        // The shipped auto-size callers (table headers, tile labels) still let Hangul break anywhere.
        assertTrue(breaksBetweenWords("오늘의 식단", listOf(5)))
    }

    @Test
    fun chineseAndJapaneseBreakBetweenAnyCharacters() {
        assertTrue(breaksBetweenWords("今日饮食", listOf(2), hangulBreaksAnywhere = false))
        assertTrue(breaksBetweenWords("今日の食事", listOf(3), hangulBreaksAnywhere = false))
    }

    @Test
    fun aNumberIsAWord() {
        // "537 / 2.410 kcal": 2.|410 splits the number; after it is between words.
        val value = "537 / 2.410 kcal"
        assertFalse(breaksBetweenWords(value, listOf(value.indexOf("410"))))
        assertTrue(breaksBetweenWords(value, listOf(value.indexOf("kcal"))))
        assertFalse(breaksBetweenWords("80,50 kg", listOf(3)))
        // A no-break space (Russian "2 410 ккал" groups digits with one) joins what is on both sides.
        val ru = "537 / 2 410 ккал"
        assertFalse(breaksBetweenWords(ru, listOf(ru.indexOf("410"))))
        assertFalse(breaksBetweenWords(ru, listOf(ru.indexOf(' '))))
    }

    @Test
    fun aGermanCompoundMayBreakAtItsHyphenOnly() {
        val title = "Bluetooth-Berechtigung fehlt"
        assertTrue(breaksBetweenWords(title, listOf(title.indexOf("Berechtigung"))))
        assertFalse(breaksBetweenWords(title, listOf(title.indexOf("htigung"))))
        assertFalse(breaksBetweenWords("Ernährung heute", listOf(8)))
        assertTrue(breaksBetweenWords("Ernährung heute", listOf(10)))
    }

    @Test
    fun aJapaneseTitleThatFitsTheRowAloneIsNotWrappedToShareIt() {
        // Font 2.0, 411 dp: "今日の食事" beside "101 / 2,430 kcal" wraps as 今日の食 / 事; alone it is one line.
        assertTrue(wrapsOnlyToShareTheRow("今日の食事", linesInRoom = 2, linesAlone = 1))
        // The weight card's "週間の変化：データ不足" beside the 30-day line: …デ / ータ不足.
        assertTrue(wrapsOnlyToShareTheRow("週間の変化：データ不足", linesInRoom = 2, linesAlone = 1))
        // Chinese the same: "今日饮食".
        assertTrue(wrapsOnlyToShareTheRow("今日饮食", linesInRoom = 2, linesAlone = 1))
        // Fitting the room on one line: nothing to decide.
        assertFalse(wrapsOnlyToShareTheRow("今日の水", linesInRoom = 1, linesAlone = 1))
    }

    @Test
    fun aLongChineseTextKeepsWrappingBesideTheFigure() {
        // The muscles summary needs two lines even across the whole card: it wraps beside the figure as before.
        assertFalse(wrapsOnlyToShareTheRow("低于目标：胸部、背部、肩部、手臂、核心和腿部", linesInRoom = 3, linesAlone = 2))
    }

    @Test
    fun spacedScriptsAreLeftToTheWholeWordsRule() {
        // German and Korean wrap at their spaces, which the whole-words check already judges.
        assertFalse(wrapsOnlyToShareTheRow("Ernährung heute", linesInRoom = 2, linesAlone = 1))
        assertFalse(wrapsOnlyToShareTheRow("오늘의 식단", linesInRoom = 2, linesAlone = 1))
        assertTrue(writtenWithoutSpaces("体重"))
        assertTrue(writtenWithoutSpaces("101 / 2,430 千卡"))
        assertFalse(writtenWithoutSpaces("Питание сегодня"))
        assertFalse(writtenWithoutSpaces("오늘의 물"))
    }

    @Test
    fun theAppsLineBreakIsComposesDefaultStrategyWithStrictJapaneseRules() {
        // Simple is what an unspecified line break resolves to; only the CJ strictness differs.
        assertEquals(LineBreak.Strategy.Simple, AppLineBreak.strategy)
        assertEquals(LineBreak.Strictness.Strict, AppLineBreak.strictness)
        assertEquals(LineBreak.WordBreak.Default, AppLineBreak.wordBreak)
    }

    @Test
    fun shortTextBreaksByPhraseAndKoreanBodyTextToo() {
        // Titles, headlines and labels: Phrase in every language (the platform applies it to Japanese and Korean only).
        listOf("ja", "ko", "zh", "de", "ru", "ar", "es").forEach { assertEquals(it, LineBreak.WordBreak.Phrase, appWordBreak(shortText = true, language = it)) }
        // Body text keeps the default word break, except in Korean, which keeps its spaced words whole.
        assertEquals(LineBreak.WordBreak.Default, appWordBreak(shortText = false, language = "ja"))
        assertEquals(LineBreak.WordBreak.Default, appWordBreak(shortText = false, language = "de"))
        assertEquals(LineBreak.WordBreak.Default, appWordBreak(shortText = false, language = "zh"))
        assertEquals(LineBreak.WordBreak.Phrase, appWordBreak(shortText = false, language = "ko"))
    }

    @Test
    fun theTitleGetsTheRoomTheValueLeaves() {
        var given = -1
        assertTrue(fitsBeside(besideWidth = 100, gap = 16, max = 300) { room -> given = room; true })
        assertEquals(184, given)
        // A value as wide as the line leaves the title nothing: under it.
        assertFalse(fitsBeside(besideWidth = 300, gap = 0, max = 300) { true })
    }

    @Test
    fun valuesAreMeasuredWithoutTheirParticularDigits() {
        assertEquals("000 / 0.000 kcal", digitTemplate("537 / 2.410 kcal"))
        assertEquals(digitTemplate("80,50"), digitTemplate("79,95"))
        assertEquals("Heute, 00:00", digitTemplate("Heute, 13:20"))
    }
}
