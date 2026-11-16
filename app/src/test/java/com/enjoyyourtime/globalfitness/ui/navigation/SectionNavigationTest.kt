package com.enjoyyourtime.globalfitness.ui.navigation

import androidx.compose.ui.unit.dp
import com.enjoyyourtime.globalfitness.ui.components.pageMargin
import org.junit.Assert.assertEquals
import org.junit.Test

class SectionNavigationTest {
    @Test
    fun compactWindowsGetTheBottomBar() {
        // Phones held upright, a narrow split screen.
        listOf(320.dp, 360.dp, 411.dp, 599.dp).forEach { assertEquals("$it", SectionNavigation.BAR, sectionNavigationFor(it)) }
    }

    @Test
    fun mediumAndExpandedWindowsGetTheRail() {
        // A phone in landscape, an open foldable, tablets.
        listOf(600.dp, 673.dp, 840.dp, 915.dp, 1280.dp).forEach { assertEquals("$it", SectionNavigation.RAIL, sectionNavigationFor(it)) }
    }

    @Test
    fun theRailKeepsTheBarsSectionsAndStart() {
        // The bar and the rail both draw sectionItems: the same five sections in the bar's order.
        for (current in TopLevel.entries + listOf<TopLevel?>(null)) {
            val items = sectionItems(current)
            assertEquals(listOf(TopLevel.FOOD, TopLevel.TRAINING, TopLevel.TODAY, TopLevel.PROGRESS, TopLevel.PROFILE), items.map { it.section })
            // The current section is the one selected; none on a sub-page.
            assertEquals(listOfNotNull(current), items.filter { it.selected }.map { it.section })
            items.forEach { assertEquals(if (it.selected) it.section.selectedIcon else it.section.icon, it.icon) }
        }
        // Both layouts open on Hoy (AppRoot's NavHost starts at START_SECTION).
        assertEquals(TopLevel.TODAY, START_SECTION)
    }

    // The rail's room on the scratch emulator (1080 x 2400 px at 420 dpi, landscape, gesture navigation):
    // a 411 dp high window leaves about 355 dp between the status bar and the navigation bar, a 360 dp
    // high one (density 480) about 300 dp. Items at font scale 1.0 are 56 dp (M3's minimum): 280 dp for
    // five, 296 dp with the four 4 dp gaps. At 2.0 the labels' lines make them about 72 dp: 360 dp.

    @Test
    fun atNormalSizeTheRailKeepsItsGaps() {
        assertEquals(RailFit.WITH_GAPS, railFit(naturalHeight = 280, count = 5, gap = 4, viewport = 355, floorHeight = 280))
        // Exactly filling the height still keeps them.
        assertEquals(RailFit.WITH_GAPS, railFit(naturalHeight = 280, count = 5, gap = 4, viewport = 296, floorHeight = 280))
    }

    @Test
    fun theGapsGoBeforeTheLabelsShrink() {
        // German at 2.0 measured 330 dp of items (shrunk long words, "Heute" and "Profil" at full size).
        assertEquals(RailFit.WITHOUT_GAPS, railFit(naturalHeight = 330, count = 5, gap = 4, viewport = 340, floorHeight = 280))
    }

    @Test
    fun atALargeFontTheLabelsShrinkTogetherBeforeTheRailScrolls() {
        // 411 dp high at 2.0: 360 dp of items do not fit 355 dp even without gaps; at 1.0's size they do.
        assertEquals(RailFit.SHRUNK, railFit(naturalHeight = 360, count = 5, gap = 4, viewport = 355, floorHeight = 280))
        // 360 dp high at 2.0: about 300 dp of room, still enough at 1.0's size.
        assertEquals(RailFit.SHRUNK, railFit(naturalHeight = 360, count = 5, gap = 4, viewport = 300, floorHeight = 280))
    }

    @Test
    fun onlyAWindowTooShortEvenAtNormalSizeScrolls() {
        // A split-screen window 260 dp high.
        assertEquals(RailFit.SCROLLS, railFit(naturalHeight = 360, count = 5, gap = 4, viewport = 260, floorHeight = 280))
    }

    @Test
    fun theBarsLabelsShareTheSizeTheMostDemandingOneNeeds() {
        // Font 2.0: labelMedium is 12 sp, the floor (12 dp at 1.0) about 6 sp. Russian: "Тренировки"
        // fits its 72 dp only at 7 sp, the others at 10 sp or more: all five at 7 sp.
        val fits = listOf<(Float) -> Boolean>({ it <= 10.5f }, { it <= 7f }, { it <= 12f }, { it <= 10f }, { it <= 11f })
        assertEquals(7f, sharedLabelSize(max = 12f, floor = 6f, step = 0.5f, fits = fits), 0f)
        // A label that does not fit even at the floor: the others stop at the floor, it shrinks on its own.
        assertEquals(6f, sharedLabelSize(max = 12f, floor = 6f, step = 0.5f, fits = listOf({ it <= 12f }, { false })), 0f)
        // All fit at full size: full size.
        assertEquals(12f, sharedLabelSize(max = 12f, floor = 6f, step = 0.5f, fits = List(5) { { _: Float -> true } }), 0f)
    }

    @Test
    fun atNormalFontTheBarsLabelsKeepTheirFullSize() {
        // Font 1.0: the floor is the full size; a label too long for its item still shrinks on its own, as before.
        assertEquals(12f, sharedLabelSize(max = 12f, floor = 12f, step = 0.5f, fits = listOf({ it <= 9f }, { true })), 0f)
    }

    @Test
    fun pageContentIsAtMost600DpAndCentred() {
        assertEquals(16.dp, pageMargin(360.dp))
        assertEquals(16.dp, pageMargin(600.dp))
        assertEquals(16.dp, pageMargin(632.dp))
        assertEquals(100.dp, pageMargin(800.dp))
        assertEquals(340.dp, pageMargin(1280.dp))
    }
}
