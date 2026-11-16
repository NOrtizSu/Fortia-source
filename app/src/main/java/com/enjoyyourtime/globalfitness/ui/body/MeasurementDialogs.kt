@file:OptIn(ExperimentalMaterial3Api::class)

package com.enjoyyourtime.globalfitness.ui.body

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.enjoyyourtime.globalfitness.ui.components.normalScaleFloor
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.data.Measurement
import com.enjoyyourtime.globalfitness.data.MeasurementSource
import com.enjoyyourtime.globalfitness.domain.BodyUnitMath
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.domain.Classifier
import com.enjoyyourtime.globalfitness.domain.Metric
import com.enjoyyourtime.globalfitness.scale.CompositionSource
import com.enjoyyourtime.globalfitness.scale.FormulaLib
import com.enjoyyourtime.globalfitness.ui.Entry
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.devices.title
import com.enjoyyourtime.globalfitness.ui.label
import com.enjoyyourtime.globalfitness.ui.nameRes
import com.enjoyyourtime.globalfitness.ui.components.ConfirmDialog
import com.enjoyyourtime.globalfitness.ui.components.DatePickerModal
import com.enjoyyourtime.globalfitness.ui.components.HyphenatedWhereNeededText
import com.enjoyyourtime.globalfitness.ui.components.InfoRow
import com.enjoyyourtime.globalfitness.ui.components.InputDialog
import com.enjoyyourtime.globalfitness.ui.components.StatusChip
import com.enjoyyourtime.globalfitness.ui.components.TimeInputDialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/** Where the body composition of [m] comes from (null for weight-only entries). */
@Composable
fun compositionSourceLabel(m: Measurement): String? = when (val source = m.compositionSource) {
    CompositionSource.Device -> stringResource(R.string.comp_source_device)
    is CompositionSource.Formula -> stringResource(R.string.comp_source_formula, source.lib.title())
    CompositionSource.None -> null
    null -> if (m.impedance != null) stringResource(R.string.comp_source_formula, FormulaLib.MI_SCALE.title()) else null
}

/** The weight field of [ManualEntryDialog]: what it starts with, accepts and saves. */
internal object ManualWeight {
    val RANGE_KG = 2.0..300.0
    private const val MAX_CHARS = 6

    /**
     * The last weight to start from (all selected, so typing replaces it), or empty: kilograms keep a
     * scale's hundredths, pounds show one decimal.
     */
    fun prefill(lastKg: Double?, format: (Double, Int) -> String = Fmt::num, units: BodyUnits = Fmt.bodyUnits): String =
        lastKg?.takeIf { it in RANGE_KG }?.let { BodyUnitMath.massInput(it, units, if (hasHundredths(it)) 2 else 1, format) }.orEmpty()

    /**
     * Digits and a decimal separator only ("72,5", "72.5", "٧٢٫٥"), at most [MAX_CHARS]; pounds take one
     * decimal at most, so what is typed reads back as typed.
     */
    fun filter(input: String, units: BodyUnits = Fmt.bodyUnits): String {
        val typed = input.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == '٫' }.take(MAX_CHARS)
        return if (units == BodyUnits.IMPERIAL) BodyUnitMath.limitDecimals(typed, BodyUnitMath.LB_DECIMALS) else typed
    }

    /** The weight in kg that [text] (typed in [units]) stands for, or null when it is not one that can be saved. */
    fun parse(text: String, parse: (String) -> Double? = Fmt::parseDecimal, units: BodyUnits = Fmt.bodyUnits): Double? =
        BodyUnitMath.parseMass(text, units, parse)?.takeIf { it in RANGE_KG }

    /** A weight further than this from the last one (as a fraction of it) is confirmed before it is saved. */
    const val CONFIRM_CHANGE = 0.15

    /** What a save request does: nothing, save at once, or ask first ([confirmText]). */
    enum class Decision { IGNORE, SAVE, CONFIRM }

    /**
     * The decision for saving [text] (the field shows [prefill] when the dialog opens, from [lastKg]).
     * The keyboard's Done ([viaIme]) does nothing while the text is still the untouched prefill, so a
     * stray touch never saves a copy of the last weight; the Save button can (the same weight as last
     * time is a real weighing). A big change from [lastKg] (a typo such as "7" for "72,5") is confirmed.
     */
    fun decide(
        text: String,
        prefill: String,
        lastKg: Double?,
        viaIme: Boolean,
        parse: (String) -> Double? = Fmt::parseDecimal,
        units: BodyUnits = Fmt.bodyUnits,
    ): Decision {
        // Compared in stored kilograms: [text] typed in pounds is converted first, never the rounded display.
        val weight = this.parse(text, parse, units) ?: return Decision.IGNORE
        if (viaIme && prefill.isNotEmpty() && text == prefill) return Decision.IGNORE
        if (lastKg != null && lastKg > 0 && abs(weight - lastKg) / lastKg > CONFIRM_CHANGE) return Decision.CONFIRM
        return Decision.SAVE
    }

    private fun hasHundredths(kg: Double): Boolean = abs(kg * 10 - Math.round(kg * 10)) > 1e-6
}

/** "Add weight manually": weight (starting from [lastWeightKg]) + date + time. */
@Composable
fun ManualEntryDialog(lastWeightKg: Double?, onSave: (Double, Long) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val prefill = rememberSaveable { ManualWeight.prefill(lastWeightKg) }
    var weightField by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(prefill, TextRange(0, prefill.length)))
    }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val weightText = weightField.text
    var epochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var minuteOfDay by rememberSaveable { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    var showDate by rememberSaveable { mutableStateOf(false) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(epochDay)
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    val weight = ManualWeight.parse(weightText)
    val valid = weight != null
    val timestamp = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    val inFuture = timestamp > System.currentTimeMillis() + 60_000
    val canSave = valid && !inFuture && !saved
    val commit = {
        // A fast double tap (or Done and then Save) must not save the same weight twice.
        if (canSave && weight != null) {
            saved = true
            onSave(weight, timestamp)
        }
    }
    val save: (Boolean) -> Unit = { viaIme ->
        if (canSave) {
            when (ManualWeight.decide(weightText, prefill, lastWeightKg, viaIme)) {
                ManualWeight.Decision.IGNORE -> Unit
                ManualWeight.Decision.SAVE -> commit()
                ManualWeight.Decision.CONFIRM -> { confirming = true }
            }
        }
    }
    val focus = remember { FocusRequester() }

    // Scrolls in landscape, with the keyboard open or at a large font size (InputDialog).
    InputDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_add_manual_weight)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Inside the dialog's window: focus (and the keyboard) once that window has the focus;
                // a request made before is ignored on some devices.
                val window = LocalWindowInfo.current
                val keyboard = LocalSoftwareKeyboardController.current
                LaunchedEffect(window) {
                    snapshotFlow { window.isWindowFocused }.first { it }
                    focus.requestFocus()
                    keyboard?.show()
                }
                // "Körperzusammensetzung" at a large font in a narrow dialog: hyphenated rather than split.
                HyphenatedWhereNeededText(stringResource(R.string.manual_weight_only), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = weightField,
                    onValueChange = { weightField = it.copy(text = ManualWeight.filter(it.text)) },
                    label = { Text(stringResource(R.string.metric_weight)) },
                    suffix = { Text(Fmt.bodyWeightUnit()) },
                    singleLine = true,
                    isError = weightText.isNotEmpty() && !valid,
                    supportingText = {
                        if (weightText.isNotEmpty() && !valid) {
                            val (low, high) = Fmt.bodyWeightBounds(ManualWeight.RANGE_KG)
                            Text(stringResource(R.string.manual_weight_range, low, high))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save(true) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                val dateLabel = Fmt.date(date)
                val timeLabel = Fmt.time(date.atTime(time).atZone(zone).toInstant().toEpochMilli())
                // The chips' widths at the label's full size, measured here: what the labels report
                // while they can shrink is not what decides side by side or stacked.
                val chipWidth = chipWidthMeasurer()
                SideBySideOrStacked(
                    gap = 8.dp,
                    firstWidth = chipWidth(dateLabel, CHIP_ICON_SIZE + CHIP_ICON_GAP),
                    secondWidth = chipWidth(timeLabel, 0.dp),
                ) {
                    OutlinedButton(onClick = { showDate = true }) {
                        Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(CHIP_ICON_SIZE))
                        Spacer(Modifier.width(CHIP_ICON_GAP))
                        OneLineLabel(dateLabel)
                    }
                    OutlinedButton(onClick = { showTime = true }) {
                        OneLineLabel(timeLabel)
                    }
                }
                if (inFuture) {
                    Text(stringResource(R.string.manual_date_future), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(false) }, enabled = canSave) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    if (confirming && weight != null && lastWeightKg != null) {
        ConfirmDialog(
            title = stringResource(R.string.manual_weight_confirm_title),
            text = stringResource(R.string.manual_weight_confirm_text, Fmt.bodyWeight(weight), Fmt.bodyWeight(lastWeightKg)),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = {
                confirming = false
                commit()
            },
            onDismiss = { confirming = false },
            destructive = false,
        )
    }
    if (showDate) DatePickerModal(initial = date, onPick = { epochDay = it.toEpochDay() }, onDismiss = { showDate = false }, minYear = 2000)
    if (showTime) TimeInputDialog(initial = time, onPick = { minuteOfDay = it.hour * 60 + it.minute }, onDismiss = { showTime = false })
}

/**
 * The natural width in px of an OutlinedButton showing one line of text at labelLarge's full size,
 * plus [extra] (its icon and the gap after it): the button's side paddings and minimum width included.
 */
@Composable
private fun chipWidthMeasurer(): (String, Dp) -> Int {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val padding = ButtonDefaults.ContentPadding
    return { text, extra ->
        val label = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
        with(density) {
            val sides = padding.calculateStartPadding(direction) + padding.calculateEndPadding(direction) + extra
            (label + sides.roundToPx()).coerceAtLeast(ButtonDefaults.MinWidth.roundToPx())
        }
    }
}

/** The date chip's icon and the gap between it and the date. */
private val CHIP_ICON_SIZE = 24.dp
private val CHIP_ICON_GAP = 6.dp

/**
 * Two items ([content] emits exactly two) on one line when both fit at their natural widths
 * ([firstWidth], [secondWidth], px), the first taking the room the second leaves (as
 * `Modifier.weight(1f)` in a Row); otherwise each on its own line at the full width, so a large font
 * never squeezes a label ("13 / nov / 2026").
 */
@Composable
private fun SideBySideOrStacked(gap: Dp, firstWidth: Int, secondWidth: Int, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val (first, second) = measurables
        val gapPx = gap.roundToPx()
        val max = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val fits = fitsSideBySide(firstWidth, secondWidth, gapPx, max)
        if (fits) {
            val end = second.measure(loose)
            val startWidth = (max - gapPx - end.width).coerceAtLeast(0)
            val start = first.measure(loose.copy(minWidth = startWidth, maxWidth = startWidth))
            layout(max, maxOf(start.height, end.height)) {
                start.placeRelative(0, 0)
                end.placeRelative(startWidth + gapPx, 0)
            }
        } else {
            val full = loose.copy(minWidth = max, maxWidth = max)
            val top = first.measure(full)
            val bottom = second.measure(full)
            layout(max, top.height + gapPx + bottom.height) {
                top.placeRelative(0, 0)
                bottom.placeRelative(0, top.height + gapPx)
            }
        }
    }
}

/** Whether two items [first] and [second] wide (natural widths) fit on one line of [max] with [gap] between them. */
internal fun fitsSideBySide(first: Int, second: Int, gap: Int, max: Int): Boolean = first + gap + second <= max

/**
 * A button label on one line whatever the font scale: it shrinks to fit (never below
 * [normalScaleFloor] of [CHIP_LABEL_MIN]) and only then ends with an ellipsis. At its natural width
 * it keeps the button's own style and size.
 */
@Composable
private fun OneLineLabel(text: String) {
    val style = LocalTextStyle.current
    val min = with(LocalDensity.current) { normalScaleFloor(CHIP_LABEL_MIN) }
    BasicText(
        text,
        style = style.copy(color = LocalContentColor.current),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = style.fontSize.takeIf { it.isSpecified && it > min } ?: min, stepSize = 0.5.sp),
    )
}

/** The smallest a date or time label shrinks to (from labelLarge's 14 sp), at font scale 1.0. */
private val CHIP_LABEL_MIN = 10.sp

/** Bottom sheet with every metric of one measurement plus the delete action. */
@Composable
fun MeasurementDetailSheet(entry: Entry, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val m = entry.measurement
    val c = entry.composition

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(Fmt.dateTime(m.timestamp), style = MaterialTheme.typography.headlineSmall)
            Text(
                listOfNotNull(
                    stringResource(if (m.source == MeasurementSource.MANUAL) R.string.source_manual else R.string.source_scale),
                    compositionSourceLabel(m),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            InfoRow(stringResource(R.string.metric_weight), Fmt.bodyWeight(m.weightKg))
            InfoRow(
                stringResource(R.string.metric_impedance),
                m.impedance?.let { stringResource(R.string.value_ohm, Fmt.count(it.toLong())) } ?: "—",
            )
            Metric.entries.forEach { metric ->
                val v = metric.extract(c)
                if (metric == Metric.WEIGHT || (metric.optional && v == null)) return@forEach
                val chip = if (v != null) metric.classify(c) else null
                InfoRow(
                    metric.label(),
                    v?.let { Fmt.metric(metric, it) } ?: "—",
                    trailing = chip?.let { status -> @Composable { StatusChip(status) } },
                )
            }
            Classifier.bodyType(c)?.let { InfoRow(stringResource(R.string.body_type), stringResource(it.nameRes)) }
            if (c.fatPercent == null) {
                Text(stringResource(R.string.body_no_composition_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            OutlinedButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_measurement_title),
            text = stringResource(R.string.delete_measurement_text, Fmt.bodyWeight(m.weightKg), Fmt.dateTime(m.timestamp)),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
