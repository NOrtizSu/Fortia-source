@file:OptIn(ExperimentalMaterial3Api::class)

package com.enjoyyourtime.globalfitness.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.Layout
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.enjoyyourtime.globalfitness.R
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** A question before an action; [destructive] (deleting, discarding) draws the confirm button in the error colour. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                if (destructive) Text(confirmLabel, color = MaterialTheme.colorScheme.error) else Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * A Material 3 alert dialog that holds a text field. It keeps clear of the keyboard and the system
 * bars; when there is room it is drawn exactly as [AlertDialog] (24 dp paddings, the title in
 * headlineSmall 16 dp above the body, the body 24 dp above the buttons at the end) with the title
 * scrolling with the [text] and the buttons fixed under them ([scrollable]; [text] then does not
 * scroll itself). When the height left for the body is under [BODY_KEEPS] (a phone in landscape with
 * the keyboard up), the paddings tighten and the buttons scroll with the rest
 * ([buttonsStayFixed]), so the field being typed into keeps the room and the buttons give way first.
 *
 * With [scrollable] false, for a body that has its own lazy list: [header] (a search field) always
 * keeps its full height, [text] (the list, `weight(1f, fill = false)`) gets the height left, the
 * title gives way first ([allotListHeight]), then the buttons ([catalogPlan]); no list is ever
 * inside a scroll.
 */
@Composable
fun InputDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    header: @Composable () -> Unit = {},
) {
    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.windowInsetsPadding(DialogInsets),
        properties = DialogProperties(decorFitsSystemWindows = false),
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            val heading = @Composable {
                CompositionLocalProvider(
                    LocalContentColor provides AlertDialogDefaults.titleContentColor,
                    LocalTextStyle provides MaterialTheme.typography.headlineSmall,
                ) {
                    Box(Modifier.padding(bottom = DIALOG_TITLE_GAP)) { title() }
                }
            }
            val buttons = @Composable { DialogButtons(confirmButton, dismissButton) }
            val textStyled = @Composable {
                CompositionLocalProvider(
                    LocalContentColor provides AlertDialogDefaults.textContentColor,
                    LocalTextStyle provides LocalTextStyle.current.merge(MaterialTheme.typography.bodyMedium),
                ) { text() }
            }
            if (scrollable) {
                ScrollingDialogLayout(heading, textStyled, buttons)
            } else {
                CatalogDialogLayout(heading, header, textStyled, buttons)
            }
        }
    }
}

/**
 * The dialog's buttons as Material 3's AlertDialog lays them out (its `AlertDialogFlowRow`): 8 dp
 * apart on a line, every line at the end, and when they do not fit one line each new line goes ABOVE
 * the earlier ones, 12 dp apart, so the confirm button ends up above the dismiss button.
 */
@Composable
private fun DialogButtons(confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)?) {
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.primary,
        LocalTextStyle provides LocalTextStyle.current.merge(MaterialTheme.typography.labelLarge),
    ) {
        Layout(
            content = {
                dismissButton?.invoke()
                confirmButton()
            },
            measurePolicy = DialogButtonsPolicy,
        )
    }
}

/** [DialogButtons]' layout, with intrinsic sizes that follow the same lines as the layout itself. */
private object DialogButtonsPolicy : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeables = measurables.map { it.measure(constraints) }
        val gap = BUTTONS_GAP.roundToPx()
        val lineGap = BUTTONS_LINE_GAP.roundToPx()
        val lines = buttonLines(placeables.map { it.width }, gap, constraints.maxWidth)
        val lineHeights = lines.map { line -> line.maxOf { placeables[it].height } }
        val lineWidths = lines.map { line -> line.sumOf { placeables[it].width } + gap * (line.size - 1) }
        val width = maxOf(lineWidths.maxOrNull() ?: 0, constraints.minWidth)
        val height = maxOf(lineHeights.sum() + lineGap * (lines.size - 1).coerceAtLeast(0), constraints.minHeight)
        // Each line at the end: right in left-to-right, left in right-to-left.
        val arrangement = Arrangement.spacedBy(BUTTONS_GAP, Alignment.End)
        val positions = lines.map { line ->
            IntArray(line.size).also { out ->
                with(arrangement) { arrange(width, IntArray(line.size) { j -> placeables[line[j]].width }, layoutDirection, out) }
            }
        }
        return layout(width, height) {
            var y = 0
            lines.forEachIndexed { index, line ->
                line.forEachIndexed { j, i -> placeables[i].place(positions[index][j], y) }
                y += lineHeights[index] + lineGap
            }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(measurables, width)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.sumOf { it.maxIntrinsicWidth(height) } + BUTTONS_GAP.roundToPx() * (measurables.size - 1).coerceAtLeast(0)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0

    private fun IntrinsicMeasureScope.intrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        val widths = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width) }
        val heights = measurables.mapIndexed { i, m -> m.maxIntrinsicHeight(widths[i]) }
        return buttonLinesHeight(widths, heights, BUTTONS_GAP.roundToPx(), BUTTONS_LINE_GAP.roundToPx(), width)
    }
}

/** The height of the [buttonLines] of buttons of [widths] and [heights] within [maxWidth], lines [lineGap] apart. */
internal fun buttonLinesHeight(widths: List<Int>, heights: List<Int>, gap: Int, lineGap: Int, maxWidth: Int): Int {
    val lines = buttonLines(widths, gap, maxWidth)
    return lines.sumOf { line -> line.maxOf { heights[it] } } + lineGap * (lines.size - 1).coerceAtLeast(0)
}

/**
 * Material's AlertDialog button lines for buttons of [widths] (in composition order: dismiss, then
 * confirm) [gap] apart within [maxWidth], from the top: a button starts a new line when it does not
 * fit the current one, and every new line goes above the earlier ones. Each line lists the buttons'
 * indexes in order.
 */
internal fun buttonLines(widths: List<Int>, gap: Int, maxWidth: Int): List<List<Int>> {
    val lines = ArrayDeque<List<Int>>()
    var current = mutableListOf<Int>()
    var currentWidth = 0
    widths.forEachIndexed { i, w ->
        if (current.isNotEmpty() && currentWidth + gap + w > maxWidth) {
            lines.addFirst(current)
            current = mutableListOf()
            currentWidth = 0
        }
        if (current.isNotEmpty()) currentWidth += gap
        current += i
        currentWidth += w
    }
    if (current.isNotEmpty()) lines.addFirst(current)
    return lines.toList()
}

private enum class DialogSlot { BUTTONS, CONTENT, TITLE, HEADER, BODY }

/**
 * What [ScrollingDialogLayout] hands from one phase to the next within a layout pass: plain fields,
 * not snapshot state, so nothing is written to state while measuring and no phase waits a frame.
 */
private class ScrollingDialogPass {
    /** Room kept at the end of the scrolled content for the buttons when they scroll (0 when fixed). */
    var reserve = 0

    /** The modifier that keeps that room, told to measure again when it changes. */
    var reserveNode: ReserveBelowNode? = null

    /** Whether the buttons scroll with the body (their window then follows the scroll). */
    var buttonsScroll = false

    /** The scrolled content's own coordinates and the focused element in it (the text field typed into). */
    var content: LayoutCoordinates? = null
    var focused: LayoutCoordinates? = null

    /** The viewport and mode of the last pass, to tell when the dialog shrank or switched. */
    var lastViewport = -1
    var lastFixed: Boolean? = null

    /** The field to scroll into view at the next placement (once), after the dialog shrank or switched. */
    var showFocused: Rect? = null
}

/**
 * [InputDialog] with a scrolling body: the buttons fixed under it while the body gets what it needs
 * (or [BODY_KEEPS] of it), else scrolling after it with tighter paddings ([buttonsStayFixed]).
 *
 * The buttons are composed and drawn once. When they scroll, the scrolled content keeps room for them
 * at its end ([ReserveBelow]) and they are placed in that room, following the scroll and clipped to
 * the viewport; the mode, the room and the placement all come from the same layout pass, so a switch
 * never shows a frame with the buttons missing or twice. When the dialog shrinks (the keyboard
 * opens), the focused field is scrolled into view in that same pass ([scrollToShow]).
 */
@Composable
private fun ScrollingDialogLayout(heading: @Composable () -> Unit, text: @Composable () -> Unit, buttons: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val pass = remember { ScrollingDialogPass() }
    val currentHeading by rememberUpdatedState(heading)
    val currentText by rememberUpdatedState(text)
    // One stable composition: the title and the body keep their place and the focus in both modes.
    val content = remember {
        @Composable {
            Column(
                Modifier
                    .verticalScroll(scroll)
                    .then(ReserveBelowElement(pass))
                    .onPlaced { pass.content = it }
                    .onFocusedBoundsChanged { pass.focused = it },
            ) {
                currentHeading()
                currentText()
            }
        }
    }
    val currentButtons by rememberUpdatedState(buttons)
    val scope = rememberCoroutineScope()
    val windowPolicy = remember { ButtonsWindowPolicy(scroll, pass) }
    // Whether the buttons scroll with the body, as decided by the last measure. Read in composition so
    // that fixed buttons are not inside a scroller (no drag, no delayed press).
    var buttonsScroll by remember { mutableStateOf(false) }
    // The buttons in a window: their own size when fixed; when they scroll, the viewport's height with
    // the buttons inside it where the scrolled content keeps their room. The window clips them (what
    // is drawn and what can be touched), a drag on it scrolls the body, and a button focused from the
    // keyboard (Tab, D-pad) brings them into view.
    val buttonsWindow = remember {
        @Composable {
            Layout(
                // The drag is taken on the buttons only: elsewhere in the window, the body below gets it.
                content = {
                    Box(if (buttonsScroll) Modifier.scrollable(scroll, Orientation.Vertical, reverseDirection = true) else Modifier) {
                        currentButtons()
                    }
                },
                modifier = Modifier
                    .clipToBounds()
                    .onFocusChanged { focus ->
                        if (focus.hasFocus && pass.buttonsScroll) scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                    },
                measurePolicy = windowPolicy,
            )
        }
    }
    SubcomposeLayout { constraints ->
        val pad = DIALOG_PADDING.roundToPx()
        val tightPad = TIGHT_PADDING.roundToPx()
        val innerMax = (constraints.maxWidth - 2 * pad).coerceAtLeast(0)
        // The buttons' height before the mode is known: their intrinsic height, which follows the same
        // lines as their layout (DialogButtonsPolicy), so it equals their measured height.
        val buttonsM = subcompose(DialogSlot.BUTTONS, buttonsWindow)
        val buttonsHeight = buttonsM.maxOfOrNull { it.maxIntrinsicHeight(innerMax) } ?: 0
        val gap = BODY_GAP.roundToPx()
        val contentM = subcompose(DialogSlot.CONTENT, content)
        val bodyKeeps = BODY_KEEPS.roundToPx()
        val fixedViewport = constraints.maxHeight - 2 * pad - gap - buttonsHeight
        // What the title and the body need; only asked when the fixed layout leaves less than
        // BODY_KEEPS, and taken as "more" if it cannot be measured. The room kept for the buttons is
        // not counted (ReserveBelow reports none), so the need is the same in both modes.
        val needed = if (fixedViewport >= bodyKeeps) {
            0
        } else {
            runCatching { contentM.sumOf { it.maxIntrinsicHeight(innerMax) } }.getOrDefault(Int.MAX_VALUE)
        }
        val fixed = buttonsStayFixed(constraints.maxHeight, buttonsHeight, pad, gap, bodyKeeps, needed)
        // The field typed into, in the scrolled content (as of the last pass: a shrinking viewport does
        // not move it within the content).
        // Widened by FOCUS_ABOVE and FOCUS_BELOW: the focused node is the text box inside an outlined
        // field, whose padding, border and floating label lie around it.
        val focusAbove = FOCUS_ABOVE.toPx()
        val focusBelow = FOCUS_BELOW.toPx()
        val focusedRect = pass.focused?.let { focused ->
            pass.content?.takeIf { it.isAttached && focused.isAttached }?.let { content ->
                val box = content.localBoundingBoxOf(focused, clipBounds = false)
                Rect(
                    left = box.left,
                    top = (box.top - focusAbove).coerceAtLeast(0f),
                    right = box.right,
                    bottom = (box.bottom + focusBelow).coerceAtMost(content.size.height.toFloat()),
                )
            }
        }
        val vertical = if (fixed) pad else tightPadding(constraints.maxHeight, focusedRect?.height?.toInt() ?: 0, tightPad)
        val viewport = (if (fixed) fixedViewport else constraints.maxHeight - 2 * vertical).coerceAtLeast(0)
        val reserve = if (fixed) 0 else tightPad + buttonsHeight
        if (reserve != pass.reserve) {
            // The room is read when the content is measured: a new room (another mode, or buttons that
            // got taller or shorter) has it measured again, in this pass.
            pass.reserve = reserve
            pass.reserveNode?.invalidateMeasurement()
        }
        // The mode is part of the content's constraints too, so the content (and its reserved room) is
        // measured again whenever the mode changes, even if the viewport happened to stay the same.
        val contentP = contentM.map {
            it.measure(Constraints(minWidth = if (fixed) 0 else 1, maxWidth = innerMax.coerceAtLeast(1), maxHeight = viewport))
        }
        val contentWidth = contentP.maxOfOrNull { it.width } ?: 0
        val contentHeight = contentP.maxOfOrNull { it.height } ?: 0
        // Fixed: the buttons at their own size. Scrolling: a window as tall as the viewport.
        pass.buttonsScroll = !fixed
        if (buttonsScroll != !fixed) buttonsScroll = !fixed
        val buttonsP = buttonsM.map {
            it.measure(if (fixed) Constraints(maxWidth = innerMax) else Constraints(maxWidth = innerMax, minHeight = contentHeight, maxHeight = contentHeight))
        }
        val buttonsWidth = buttonsP.maxOfOrNull { it.width } ?: 0
        val width = (maxOf(contentWidth, buttonsWidth) + 2 * pad).coerceIn(constraints.minWidth, constraints.maxWidth)
        // Fixed: the dialog ends below the buttons as measured (the window is their own size).
        val placedButtons = if (fixed) buttonsP.maxOfOrNull { it.height } ?: 0 else buttonsHeight
        val height = if (fixed) pad + contentHeight + gap + placedButtons + pad else vertical + contentHeight + vertical
        // Kept until a placement uses it: two measures before one placement do not lose it.
        if (focusedRect != null && (viewport < pass.lastViewport || pass.lastFixed != fixed)) pass.showFocused = focusedRect
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            // Before the content is placed (it reads the scroll there), now that its measure has set
            // the new scroll range: the field typed into stays in view as the dialog shrinks. Once per
            // shrink or switch, not on every later placement (a scroll by the user re-places).
            pass.showFocused?.let { rect ->
                pass.showFocused = null
                val target = scrollToShow(rect.top.toInt(), rect.bottom.toInt(), scroll.value, viewport)
                if (target != scroll.value) scroll.dispatchRawDelta((target - scroll.value).toFloat())
            }
            pass.lastViewport = viewport
            pass.lastFixed = fixed
            contentP.forEach { it.placeRelative(pad, vertical) }
            buttonsP.forEach { it.placeRelative(width - pad - it.width, if (fixed) pad + contentHeight + gap else vertical) }
        }
    }
}

/**
 * Keeps [ScrollingDialogPass.reserve] pixels at the end of the scrolled content (room for the buttons
 * when they scroll). It reports no extra intrinsic size, so what the body needs does not depend on it.
 */
private class ReserveBelowElement(private val pass: ScrollingDialogPass) : ModifierNodeElement<ReserveBelowNode>() {
    override fun create() = ReserveBelowNode(pass)
    override fun update(node: ReserveBelowNode) {
        node.pass = pass
    }
    override fun equals(other: Any?) = other is ReserveBelowElement && other.pass === pass
    override fun hashCode() = System.identityHashCode(pass)
}

private class ReserveBelowNode(var pass: ScrollingDialogPass) : Modifier.Node(), LayoutModifierNode {
    override fun onAttach() {
        pass.reserveNode = this
    }

    override fun onDetach() {
        if (pass.reserveNode === this) pass.reserveNode = null
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height + pass.reserve) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = measurable.minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = measurable.maxIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = measurable.minIntrinsicHeight(width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = measurable.maxIntrinsicHeight(width)
}

/**
 * The window of the dialog's buttons. Measured with a fixed height (the buttons scroll), it is that
 * tall and places the buttons in the room at the end of the scrolled content, following [scroll]
 * (read while placing, so a scroll moves them); otherwise it is the buttons' own size. Its intrinsic
 * sizes are the buttons'.
 */
private class ButtonsWindowPolicy(private val scroll: ScrollState, private val pass: ScrollingDialogPass) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val buttons = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val width = buttons.maxOfOrNull { it.width } ?: 0
        val buttonsHeight = buttons.maxOfOrNull { it.height } ?: 0
        if (!constraints.hasFixedHeight) {
            return layout(width, buttonsHeight) { buttons.forEach { it.place(0, 0) } }
        }
        val window = constraints.maxHeight
        return layout(width, window) {
            // The scrolled content is window + maxValue tall; the buttons end it.
            val y = window + scroll.maxValue - buttonsHeight - scroll.value
            buttons.forEach { it.place(0, y) }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.maxIntrinsicWidth(height) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0
}

/**
 * The scroll that shows the element from [top] to [bottom] (content coordinates) in a [viewport] now
 * scrolled to [scroll]: unchanged when it shows whole, else the least move that shows it whole, and
 * for one taller than the viewport its middle (a text field's line being typed).
 */
internal fun scrollToShow(top: Int, bottom: Int, scroll: Int, viewport: Int): Int = when {
    bottom - top > viewport -> top + (bottom - top - viewport) / 2
    top < scroll -> top
    bottom > scroll + viewport -> bottom - viewport
    else -> scroll
}

/**
 * The top and bottom padding of a tight dialog of [height]: [tightPad] while the field typed into
 * ([focused] tall) fits within it, less (down to 0) when it does not, so the field gets every pixel.
 */
internal fun tightPadding(height: Int, focused: Int, tightPad: Int): Int = ((height - focused) / 2).coerceIn(0, tightPad)

/**
 * [InputDialog] for a search over a list: the title (scrolling within its share), the [header] at its
 * full height, the list with the rest, the buttons fixed at the end; when tight the title gives way,
 * then the buttons.
 */
@Composable
private fun CatalogDialogLayout(
    heading: @Composable () -> Unit,
    header: @Composable () -> Unit,
    text: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
) {
    val titleScroll = rememberScrollState()
    val headerScroll = rememberScrollState()
    // Stable slot contents: a measure pass does not recompose them, a new caller lambda does.
    val currentHeading by rememberUpdatedState(heading)
    val currentHeader by rememberUpdatedState(header)
    val currentText by rememberUpdatedState(text)
    val titleContent = remember { @Composable { Box(Modifier.verticalScroll(titleScroll)) { currentHeading() } } }
    val headerContent = remember { @Composable { Box(Modifier.verticalScroll(headerScroll)) { currentHeader() } } }
    val body = remember { @Composable { Column { currentText() } } }
    SubcomposeLayout { constraints ->
        val pad = DIALOG_PADDING.roundToPx()
        val innerMax = (constraints.maxWidth - 2 * pad).coerceAtLeast(0)
        val loose = Constraints(maxWidth = innerMax)
        val buttonsP = subcompose(DialogSlot.BUTTONS, buttons).map { it.measure(loose) }
        val buttonsHeight = buttonsP.maxOfOrNull { it.height } ?: 0
        // The search field in its own scroll: when even it does not fit, its text line and caret are
        // kept in view (the text field brings its caret into view) instead of being clipped.
        val headerM = subcompose(DialogSlot.HEADER, headerContent)
        val headerWanted = headerM.sumOf { it.maxIntrinsicHeight(innerMax) }
        val titleM = subcompose(DialogSlot.TITLE, titleContent)
        val titleWanted = titleM.sumOf { it.maxIntrinsicHeight(innerMax) }
        val plan = catalogPlan(
            height = constraints.maxHeight,
            buttons = buttonsHeight,
            header = headerWanted,
            titleWanted = titleWanted,
            pad = pad,
            tightPad = TIGHT_PADDING.roundToPx(),
            gap = BODY_GAP.roundToPx(),
            listKeeps = LIST_KEEPS.roundToPx(),
            listKeepsTight = LIST_KEEPS_TIGHT.roundToPx(),
        )
        val headerP = headerM.map { it.measure(loose.copy(maxHeight = plan.headerMax)) }
        val headerHeight = headerP.sumOf { it.height }
        val bodyP = subcompose(DialogSlot.BODY, body).map { it.measure(loose.copy(maxHeight = plan.bodyMax)) }
        val bodyHeight = bodyP.sumOf { it.height }
        val titleP = titleM.map { it.measure(loose.copy(maxHeight = (plan.titleRoom - bodyHeight).coerceAtLeast(0))) }
        val titleHeight = titleP.sumOf { it.height }
        val stack = titleP + headerP + bodyP
        val stackWidth = stack.maxOfOrNull { it.width } ?: 0
        val buttonsWidth = if (plan.buttonsShown) buttonsP.maxOfOrNull { it.width } ?: 0 else 0
        val width = (maxOf(stackWidth, buttonsWidth) + 2 * pad).coerceIn(constraints.minWidth, constraints.maxWidth)
        val stackHeight = titleHeight + headerHeight + bodyHeight
        val buttonsPart = if (plan.buttonsShown) plan.gap + buttonsHeight else 0
        val height = plan.padding + stackHeight + buttonsPart + plan.padding
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = plan.padding
            stack.forEach {
                it.placeRelative(pad, y)
                y += it.height
            }
            if (plan.buttonsShown) buttonsP.forEach { it.placeRelative(width - pad - it.width, y + plan.gap) }
        }
    }
}

/**
 * Whether a dialog of [height] keeps its buttons ([buttons] tall) fixed under a scrolling body: when,
 * once the top and bottom paddings ([pad]), the [gap] above the buttons and the buttons are taken,
 * the body still gets what it [needed] (all of it shows) or at least [bodyKeeps]. Otherwise the
 * buttons scroll with the body.
 */
internal fun buttonsStayFixed(height: Int, buttons: Int, pad: Int, gap: Int, bodyKeeps: Int, needed: Int): Boolean =
    height - 2 * pad - gap - buttons >= minOf(bodyKeeps, needed)

/** How [CatalogDialogLayout] shares its height (see [catalogPlan]). */
internal data class CatalogPlan(
    /** Top and bottom padding. */
    val padding: Int,
    /** The gap above the buttons. */
    val gap: Int,
    val buttonsShown: Boolean,
    /** The most the list may take. */
    val bodyMax: Int,
    /** What the list and the title share: the title gets what the list leaves of it. */
    val titleRoom: Int,
    /** The most the header may take: its full height, unless not even it fits (it then scrolls). */
    val headerMax: Int,
)

/**
 * The catalog dialog's shares of [height]: the header at its full height whenever it fits. With room
 * (the list keeps [listKeeps] under the header with the buttons fixed): as [allotListHeight], the
 * title giving way before the list. Tight: smaller paddings, no title, and the buttons only while the
 * list keeps [listKeepsTight] (they come back with the room, once the keyboard closes). When not even
 * the header fits between the tight paddings, the paddings give way (down to 0), then the header
 * takes all the height and scrolls to its caret.
 */
internal fun catalogPlan(
    height: Int,
    buttons: Int,
    header: Int,
    titleWanted: Int,
    pad: Int,
    tightPad: Int,
    gap: Int,
    listKeeps: Int,
    listKeepsTight: Int,
): CatalogPlan {
    val rest = height - 2 * pad - gap - buttons - header
    if (rest >= listKeeps) {
        return CatalogPlan(pad, gap, buttonsShown = true, bodyMax = allotListHeight(rest, titleWanted, listKeeps), titleRoom = rest, headerMax = header)
    }
    val padding = ((height - header) / 2).coerceIn(0, tightPad)
    val headerMax = (height - 2 * padding).coerceAtLeast(0)
    val tightRest = (height - 2 * padding - header).coerceAtLeast(0)
    val withButtons = tightRest - tightPad - buttons
    return if (withButtons >= listKeepsTight) {
        CatalogPlan(padding, tightPad, buttonsShown = true, bodyMax = withButtons, titleRoom = 0, headerMax = headerMax)
    } else {
        CatalogPlan(padding, tightPad, buttonsShown = false, bodyMax = tightRest, titleRoom = 0, headerMax = headerMax)
    }
}

/** Material 3 AlertDialog's padding, and the gap between its body and its buttons. */
private val DIALOG_PADDING = 24.dp
private val BODY_GAP = 24.dp

/** Material 3 AlertDialog's buttons: 8 dp apart on a line, 12 dp between lines. */
private val BUTTONS_GAP = 8.dp
private val BUTTONS_LINE_GAP = 12.dp

/** The height a dialog's body keeps before its buttons stop being fixed (a field with its label, and some). */
private val BODY_KEEPS = 160.dp

/**
 * Around the focused text box of an outlined text field: above it the field's 16 dp inner padding and
 * the floating label's upper half (8 dp), below it the 16 dp inner padding to the border.
 */
private val FOCUS_ABOVE = 24.dp
private val FOCUS_BELOW = 16.dp

/** The paddings when the height is tight. */
private val TIGHT_PADDING = 12.dp

/** What a catalog's list keeps, while tight, before the buttons give way: one row. */
private val LIST_KEEPS_TIGHT = 56.dp

/**
 * The most a list under a fixed header may take of [rest] (the height the header leaves) when the
 * title above wants [titleWanted]: all but the title's height when that leaves the list at least
 * [listKeeps]; otherwise the list keeps up to [listKeeps] and the title gives way (it scrolls).
 */
internal fun allotListHeight(rest: Int, titleWanted: Int, listKeeps: Int): Int =
    if (rest - titleWanted >= listKeeps) rest - titleWanted else minOf(listKeeps, rest)

/** What a dialog's list keeps before its title gives way: about two rows. */
private val LIST_KEEPS = 112.dp

/**
 * What a dialog drawn in a window without system decor ([DialogProperties.decorFitsSystemWindows]
 * false) keeps clear of: the system bars, a display cutout and the keyboard. The keyboard counts
 * with its final height from the start of its animation, so the dialog takes its new size once
 * instead of on every frame of the keyboard sliding in.
 */
@OptIn(ExperimentalLayoutApi::class)
private val DialogInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.imeAnimationTarget)

/** Material 3 AlertDialog's gap under its title. */
private val DIALOG_TITLE_GAP = 16.dp

/** Material 3 date picker. Dates are exchanged as [LocalDate]. */
@Composable
fun DatePickerModal(
    initial: LocalDate?,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    maxDate: LocalDate = LocalDate.now(),
    minYear: Int = 1900,
) {
    val maxMillis = maxDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        yearRange = minYear..maxDate.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= maxMillis
            override fun isSelectableYear(year: Int): Boolean = year <= maxDate.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    onDismiss()
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
fun TimeInputDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = DateFormat.is24HourFormat(LocalContext.current))
    InputDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.common_time)) },
        text = { TimeInput(state = state) },
        confirmButton = {
            TextButton(onClick = {
                onPick(LocalTime.of(state.hour, state.minute))
                onDismiss()
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
