package com.enjoyyourtime.globalfitness.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Heights in dp (as px at density 1): paddings 24, gap 24, tight padding 12, body keeps 160, lists
 * 112 / 56. The landscape cases are the ones measured on the emulator (a 411 dp tall phone): about
 * 118 dp for the dialog with the keyboard up at font 1.0, about 78 dp in the catalog at 2.0.
 */
class InputDialogLayoutTest {
    private fun fixed(height: Int, buttons: Int, needed: Int) =
        buttonsStayFixed(height = height, buttons = buttons, pad = 24, gap = 24, bodyKeeps = 160, needed = needed)

    @Test
    fun portraitWithTheKeyboardKeepsTheButtonsFixed() {
        // About 550 dp above the keyboard, buttons 48 dp (font 2.0): 430 left for a body needing 380.
        assertTrue(fixed(height = 550, buttons = 48, needed = 380))
    }

    @Test
    fun landscapeWithTheKeyboardScrollsTheButtonsWithTheBody() {
        // 118 dp at font 1.0: fixed buttons would leave the body nothing (118 - 48 - 24 - 40 = 6).
        assertFalse(fixed(height = 118, buttons = 40, needed = 230))
        assertFalse(fixed(height = 118, buttons = 40, needed = 56))
    }

    @Test
    fun aBodyThatFitsKeepsTheNormalLayoutUnderTheLimit() {
        // A 640 dp phone, font 2.0, German buttons on two lines (110 dp), keyboard up: 126 dp left,
        // the title and one field need 120: all shows with the buttons fixed.
        assertTrue(fixed(height = 126 + 48 + 24 + 110, buttons = 110, needed = 120))
        // One dp more than that does not fit (and is under 160): the buttons scroll.
        assertFalse(fixed(height = 126 + 48 + 24 + 110, buttons = 110, needed = 127))
    }

    @Test
    fun aLongBodyKeepsTheButtonsFixedFromTheLimitOn() {
        assertTrue(fixed(height = 160 + 48 + 24 + 40, buttons = 40, needed = 600))
        assertFalse(fixed(height = 159 + 48 + 24 + 40, buttons = 40, needed = 600))
    }

    private fun plan(height: Int, buttons: Int = 40, header: Int = 56, titleWanted: Int = 48) =
        catalogPlan(height, buttons, header, titleWanted, pad = 24, tightPad = 12, gap = 24, listKeeps = 112, listKeepsTight = 56)

    @Test
    fun aRoomyCatalogIsLaidOutAsBefore() {
        val p = plan(height = 700)
        assertTrue(p.buttonsShown)
        assertEquals(24, p.padding)
        assertEquals(56, p.headerMax)
        // 700 - 48 - 24 - 40 - 56 = 532 shared by the title (48) and the list.
        assertEquals(532, p.titleRoom)
        assertEquals(484, p.bodyMax)
    }

    @Test
    fun theListKeepingExactlyItsShareIsStillRoomy() {
        // rest = 112 exactly.
        val p = plan(height = 112 + 48 + 24 + 40 + 56)
        assertEquals(24, p.padding)
        assertEquals(112, p.titleRoom)
        assertEquals(112, p.bodyMax)
    }

    @Test
    fun aTightCatalogDropsTheTitleFirst() {
        val p = plan(height = 260)
        assertTrue(p.buttonsShown)
        assertEquals(0, p.titleRoom)
        assertEquals(12, p.padding)
        // 260 - 24 - 56 = 180, less 12 and the buttons' 40.
        assertEquals(128, p.bodyMax)
    }

    @Test
    fun theButtonsStayWhileTheListKeepsExactlyOneRow() {
        // withButtons = 56 exactly: 56 + 40 + 12 + 56 + 24.
        assertTrue(plan(height = 188).buttonsShown)
        assertEquals(56, plan(height = 188).bodyMax)
        assertFalse(plan(height = 187).buttonsShown)
    }

    @Test
    fun landscapeAtFont2KeepsTheSearchFieldWhole() {
        // 118 dp with the keyboard at font 1.0, a 56 dp field: no title, no buttons, the field whole.
        val p = plan(height = 118)
        assertFalse(p.buttonsShown)
        assertEquals(12, p.padding)
        assertEquals(94, p.headerMax)
        assertEquals(118 - 24 - 56, p.bodyMax)
    }

    @Test
    fun aSearchFieldTallerThanTheRoomTakesThePaddingsThenScrolls() {
        // 78 dp at font 2.0, an 80 dp field: no padding left, the field gets all 78 (it scrolls to
        // its caret), nothing for the list.
        val p = plan(height = 78, buttons = 48, header = 80, titleWanted = 96)
        assertEquals(0, p.padding)
        assertEquals(78, p.headerMax)
        assertEquals(0, p.bodyMax)
        assertFalse(p.buttonsShown)
        // A 70 dp field in the same 78: 4 dp of padding on each side, the field whole.
        val q = plan(height = 78, buttons = 48, header = 70, titleWanted = 96)
        assertEquals(4, q.padding)
        assertEquals(70, q.headerMax)
    }

    @Test
    fun buttonsOnOneLineKeepTheirOrder() {
        assertEquals(listOf(listOf(0, 1)), buttonLines(listOf(100, 90), gap = 8, maxWidth = 300))
        assertEquals(listOf(listOf(0, 1)), buttonLines(listOf(100, 92), gap = 8, maxWidth = 200))
    }

    @Test
    fun theButtonsIntrinsicHeightFollowsTheirLines() {
        // One line: the taller button, not two lines (which the default estimate gave: one line + 12 dp too much).
        assertEquals(40, buttonLinesHeight(listOf(100, 90), listOf(40, 40), gap = 8, lineGap = 12, maxWidth = 272))
        assertEquals(48, buttonLinesHeight(listOf(100, 90), listOf(40, 48), gap = 8, lineGap = 12, maxWidth = 272))
        // Two lines at font 2.0: both heights and the 12 dp between them.
        assertEquals(48 + 12 + 48, buttonLinesHeight(listOf(150, 140), listOf(48, 48), gap = 8, lineGap = 12, maxWidth = 272))
        assertEquals(0, buttonLinesHeight(emptyList(), emptyList(), gap = 8, lineGap = 12, maxWidth = 272))
    }

    @Test
    fun wrappedButtonsPutTheConfirmButtonAbove() {
        // "Abbrechen" and "Speichern" at font 2.0 do not fit one line: confirm (1) on top, dismiss (0) below.
        assertEquals(listOf(listOf(1), listOf(0)), buttonLines(listOf(150, 140), gap = 8, maxWidth = 272))
        assertEquals(listOf(listOf(1), listOf(0)), buttonLines(listOf(100, 93), gap = 8, maxWidth = 200))
        assertEquals(listOf(listOf(0)), buttonLines(listOf(100), gap = 8, maxWidth = 50))
    }

    @Test
    fun aFieldThatShowsWholeKeepsTheScroll() {
        assertEquals(0, scrollToShow(top = 90, bottom = 150, scroll = 0, viewport = 200))
        assertEquals(40, scrollToShow(top = 90, bottom = 150, scroll = 40, viewport = 200))
    }

    @Test
    fun theKeyboardOpeningScrollsTheFieldIntoView() {
        // Manual weight in landscape: the field at 150..230 of the content, the viewport now 94 tall,
        // scrolled to 0 (title and text showing): the least move shows its bottom.
        assertEquals(230 - 94, scrollToShow(top = 150, bottom = 230, scroll = 0, viewport = 94))
        // Scrolled past it: back to its top.
        assertEquals(150, scrollToShow(top = 150, bottom = 230, scroll = 200, viewport = 94))
    }

    @Test
    fun aFieldTallerThanTheViewportShowsItsMiddle() {
        // The saved-meal name field, 168 px in 141: the typed line in the middle, label and border cut evenly.
        assertEquals(100 + (168 - 141) / 2, scrollToShow(top = 100, bottom = 268, scroll = 0, viewport = 141))
    }

    @Test
    fun theTightPaddingGivesWayToTheField() {
        assertEquals(12, tightPadding(height = 300, focused = 80, tightPad = 12))
        // 141 px for a 168 px field: no padding at all.
        assertEquals(0, tightPadding(height = 141, focused = 168, tightPad = 12))
        // Just short: what is left, split.
        assertEquals(5, tightPadding(height = 90, focused = 80, tightPad = 12))
        // No field focused: the usual padding.
        assertEquals(12, tightPadding(height = 141, focused = 0, tightPad = 12))
    }
}
