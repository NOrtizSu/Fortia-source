package com.enjoyyourtime.globalfitness.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.rememberTextMeasurer
import com.enjoyyourtime.globalfitness.ui.components.largestFitting
import com.enjoyyourtime.globalfitness.ui.components.oneLineWidth
import com.enjoyyourtime.globalfitness.ui.components.normalScaleFloor

/** How the five sections are reached: a bottom bar on a compact window, a rail at its side otherwise. */
enum class SectionNavigation { BAR, RAIL }

/**
 * Material's window width classes: compact below 600 dp (a phone held upright), medium from 600 dp
 * (a foldable open, a small tablet, a phone in landscape), expanded from 840 dp. Medium and expanded
 * get the rail. Decided from the window's width, not the device, so split screen and freeform
 * windows get what fits them.
 */
fun sectionNavigationFor(windowWidth: Dp): SectionNavigation =
    if (windowWidth >= MEDIUM_WINDOW_WIDTH) SectionNavigation.RAIL else SectionNavigation.BAR

/** The section the app opens on, whichever navigation shows (the NavHost's start destination). */
val START_SECTION = TopLevel.TODAY

/** One destination of the bar or the rail: both list these, so they always have the same sections in the same order. */
internal data class SectionItem(val section: TopLevel, val selected: Boolean) {
    val icon: ImageVector get() = if (selected) section.selectedIcon else section.icon
}

/** The bar's and the rail's items, in [TopLevel] order, [current] selected (none on a sub-page). */
internal fun sectionItems(current: TopLevel?): List<SectionItem> = TopLevel.entries.map { SectionItem(it, it == current) }

/** Where the medium window width class starts. */
val MEDIUM_WINDOW_WIDTH = 600.dp

/** The navigation for the current window size (it changes on rotation, folding and resizing). */
@Composable
fun rememberSectionNavigation(): SectionNavigation {
    val width = LocalWindowInfo.current.containerSize.width
    return sectionNavigationFor(with(LocalDensity.current) { width.toDp() })
}

/**
 * The rail's side of the window, which it pads itself: the system bars and a display cutout at the
 * start, plus the status and navigation bars above and below it.
 */
private val railInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)

/**
 * The rail at the start of the window ([navigation] is [SectionNavigation.RAIL], shown while [visible]:
 * sub-pages have no rail, as they have no bar) and [content] beside it. The window insets the rail
 * takes are consumed for [content], so the page does not pad them a second time.
 */
@Composable
fun SectionRailFrame(
    navigation: SectionNavigation,
    visible: Boolean,
    section: TopLevel?,
    onSelect: (TopLevel) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val rail = navigation == SectionNavigation.RAIL
    val shown = remember { MutableTransitionState(rail && visible) }
    shown.targetState = rail && visible
    Row {
        // Fades only: the rail takes its full width at once and gives it back once faded out, so the
        // page beside it (and the ad banner, which loads an ad for its width) changes width once per
        // transition, never on every animation frame.
        AnimatedVisibility(visibleState = shown, enter = fadeIn(), exit = fadeOut()) {
            SectionRail(section, onSelect)
        }
        // Consumed for as long as the rail is on screen, fading out included: the page's start inset
        // changes in the same frame as its width, so it never shifts by the inset during the fade.
        val onScreen = (rail && visible) || shown.currentState
        val consumed = if (onScreen) Modifier.consumeWindowInsets(railInsets.only(WindowInsetsSides.Start)) else Modifier
        Box(Modifier.weight(1f)) { content(consumed) }
    }
}

/** The bottom bar: one item per section, in [TopLevel] order. */
@Composable
fun SectionNavigationBar(section: TopLevel?, onSelect: (TopLevel) -> Unit) {
    // Five sections leave about 62 dp each at 360 dp: the item's share of the window limits its label.
    val window = LocalWindowInfo.current.containerSize.width
    val items = sectionItems(section)
    val density = LocalDensity.current
    val itemWidth = with(density) { ((window.toDp() - NAV_BAR_INSETS) / items.size).coerceAtLeast(40.dp) }
    val labels = items.map { stringResource(it.section.label) }
    // One size for the five labels: the largest at which every one of them fits its item, never smaller
    // than font scale 1.0's (a label that does not fit even then still shrinks on its own, as before).
    // At font scale 1.0 that floor is the full size, so the bar looks as it always did.
    val style = LocalTextStyle.current.merge(MaterialTheme.typography.labelMedium)
    val measurer = rememberTextMeasurer()
    val shared = remember(labels, style, itemWidth, density, measurer) {
        with(density) {
            val width = itemWidth.roundToPx()
            sharedLabelSize(
                max = style.fontSize.value,
                floor = normalScaleFloor(style.fontSize).value,
                step = NAV_LABEL_STEP,
                fits = labels.map { label -> { size: Float -> measurer.oneLineWidth(label, style.copy(fontSize = size.sp)) <= width } },
            )
        }
    }
    NavigationBar {
        items.forEachIndexed { i, item ->
            NavigationBarItem(
                selected = item.selected,
                onClick = { onSelect(item.section) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { NavLabel(labels[i], itemWidth, maxSize = shared.sp) },
            )
        }
    }
}

/**
 * The size, in sp, the bottom bar's labels share: the largest of [max], [max] − [step], … at which
 * every label [fits] its item (the most demanding one decides), never below [floor] (font scale
 * 1.0's size). With the floor at or above [max] (font scale 1.0 and smaller) it is [max].
 */
internal fun sharedLabelSize(max: Float, floor: Float, step: Float, fits: List<(Float) -> Boolean>): Float =
    if (floor >= max) max else fits.minOfOrNull { largestFitting(max, floor, step, it) } ?: max

/**
 * The rail: the same sections, order and behaviour as [SectionNavigationBar]. When the five do not fit
 * the window's height (a large font in landscape) the room is used better first ([railFit]): the gaps
 * between them go, then their labels shrink together (one size for all five, never smaller than at
 * font scale 1.0, a shrunk label's line as much lower as its text). Only if even that is not enough
 * does the rail scroll, the selected section brought into view.
 */
@Composable
private fun SectionRail(section: TopLevel?, onSelect: (TopLevel) -> Unit) {
    val scroll = rememberScrollState()
    val items = sectionItems(section)
    val labels = items.map { stringResource(it.section.label) }
    val labelSize = MaterialTheme.typography.labelMedium.fontSize
    // Where the selected item is in the rail's content, written by the layout, read to scroll to it.
    val selectedSpan = remember { IntArray(2) }
    NavigationRail(windowInsets = railInsets) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val viewport = constraints.maxHeight
            // On start, after rotation and when the section changes: the selected one is in view.
            LaunchedEffect(section, viewport) {
                withFrameNanos { }
                val top = selectedSpan[0]
                val bottom = selectedSpan[1]
                when {
                    bottom - scroll.value > viewport -> scroll.scrollTo(bottom - viewport)
                    top < scroll.value -> scroll.scrollTo(top)
                }
            }
            SubcomposeLayout(Modifier.verticalScroll(scroll)) { constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val measured = HashMap<Float, List<Placeable>>()
                // The five items with their labels at most [size] sp (NaN: the label style's own size).
                fun itemsAt(size: Float): List<Placeable> = measured.getOrPut(size) {
                    subcompose(size) {
                        items.forEachIndexed { i, item ->
                            NavigationRailItem(
                                selected = item.selected,
                                onClick = { onSelect(item.section) },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = {
                                    NavLabel(labels[i], RAIL_LABEL_WIDTH, followSize = true, maxSize = if (size.isNaN()) TextUnit.Unspecified else size.sp)
                                },
                            )
                        }
                    }.map { it.measure(loose) }
                }
                val gap = RAIL_ITEM_GAP.roundToPx()
                val natural = itemsAt(Float.NaN)
                val naturalHeight = natural.sumOf { it.height }
                val max = labelSize.value
                val floor = normalScaleFloor(labelSize).value
                val floorHeight = if (naturalHeight <= viewport || floor >= max) naturalHeight else itemsAt(floor).sumOf { it.height }
                val fit = railFit(naturalHeight, natural.size, gap, viewport, floorHeight)
                val placeables = when (fit) {
                    RailFit.WITH_GAPS, RailFit.WITHOUT_GAPS -> natural
                    RailFit.SHRUNK -> itemsAt(largestFitting(max, floor, RAIL_LABEL_STEP) { itemsAt(it).sumOf { p -> p.height } <= viewport })
                    RailFit.SCROLLS -> itemsAt(floor)
                }
                val space = if (fit == RailFit.WITH_GAPS) gap else 0
                val width = placeables.maxOfOrNull { it.width } ?: 0
                val height = placeables.sumOf { it.height } + space * (placeables.size - 1).coerceAtLeast(0)
                layout(width, height) {
                    var y = 0
                    placeables.forEachIndexed { i, p ->
                        p.placeRelative(0, y)
                        if (items[i].selected) {
                            selectedSpan[0] = y
                            selectedSpan[1] = y + p.height
                        }
                        y += p.height + space
                    }
                }
            }
        }
    }
}

/** How the rail's five items take the window's height. */
internal enum class RailFit { WITH_GAPS, WITHOUT_GAPS, SHRUNK, SCROLLS }

/**
 * The rail's layout for [count] items [naturalHeight] px high together at their own label size, in a
 * [viewport] px high: with their [gap]s while everything fits; without them if that is enough; else
 * with the labels shrunk together, if at the smallest allowed size (font scale 1.0's) the items are
 * [floorHeight] px or less; else at that smallest size, scrolling.
 */
internal fun railFit(naturalHeight: Int, count: Int, gap: Int, viewport: Int, floorHeight: Int): RailFit = when {
    naturalHeight + gap * (count - 1).coerceAtLeast(0) <= viewport -> RailFit.WITH_GAPS
    naturalHeight <= viewport -> RailFit.WITHOUT_GAPS
    floorHeight <= viewport -> RailFit.SHRUNK
    else -> RailFit.SCROLLS
}

/**
 * A navigation label on one line, at most [maxWidth] wide: long words ("Fortschritt", "Тренировки",
 * "الملف الشخصي") shrink a little instead of being cut. The bar and the rail measure their labels
 * without a width limit, so the item's own room is the limit. At a large font scale the smallest
 * size is the one of the normal scale ([normalScaleFloor]): "Progreso" at 200 % fits the room it
 * fits at 100 %, where a minimum in sp would cut it. With [followSize] (the rail, whose items are
 * stacked in the window's height) the line height keeps its proportion to the text's size, so a
 * shrunk label also takes less height; a label at full size is exactly as high as before. [maxSize],
 * when specified, caps the label's size (the rail shrinking its five labels together).
 */
@Composable
private fun NavLabel(text: String, maxWidth: Dp, followSize: Boolean = false, maxSize: TextUnit = TextUnit.Unspecified) {
    val style = LocalTextStyle.current
    val own = style.fontSize.takeIf { it.isSpecified } ?: 12.sp
    val max = if (maxSize.isSpecified) maxSize else own
    val floor = with(LocalDensity.current) { normalScaleFloor(NAV_LABEL_MIN) }
    val min = if (floor.value > max.value) max else floor
    val lineHeight = if (followSize && style.lineHeight.isSpecified && style.fontSize.isSpecified) {
        (style.lineHeight.value / style.fontSize.value).em
    } else {
        style.lineHeight
    }
    BasicText(
        text,
        modifier = Modifier.widthIn(max = maxWidth),
        style = style.copy(color = LocalContentColor.current, lineHeight = lineHeight),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = max, stepSize = 0.5.sp),
    )
}

/** The smallest a navigation label shrinks to, at the normal font scale. */
private val NAV_LABEL_MIN = 9.sp

/** The bar's side padding and the gaps between its items (Material 3: 8 dp each). */
private val NAV_BAR_INSETS = 48.dp

/** A rail item's label: the 80 dp rail less its side padding. */
private val RAIL_LABEL_WIDTH = 72.dp

/** The gap between the rail's items when there is room for it. */
private val RAIL_ITEM_GAP = 4.dp

/** The steps, in sp, in which the rail's labels shrink together. */
private const val RAIL_LABEL_STEP = 0.5f

/** The steps, in sp, in which the bottom bar's shared label size is sought. */
private const val NAV_LABEL_STEP = 0.5f
