package com.enjoyyourtime.globalfitness.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.data.Profile
import com.enjoyyourtime.globalfitness.data.ProfileDraft
import com.enjoyyourtime.globalfitness.data.Sex
import com.enjoyyourtime.globalfitness.domain.BodyUnitMath
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.labelRes
import com.enjoyyourtime.globalfitness.ui.components.DatePickerModal
import java.time.LocalDate
import java.time.Period

/**
 * The height and target weight fields of [ProfileForm] in the chosen units: what they start with,
 * accept and save. The values are kept in cm and kg; a field left as it started keeps its value exactly.
 */
internal object ProfileBodyFields {
    val HEIGHT_RANGE_CM = 80.0..250.0
    val TARGET_RANGE_KG = 20.0..300.0

    /** The metric height field: "180", "179,5". */
    fun heightText(cm: Double?, format: (Double, Int) -> String = Fmt::num): String =
        cm?.let { format(it, BodyUnitMath.wholeOrOneDecimal(it)) }.orEmpty()

    /** The feet and the inches fields: "5" and "10,5" (12 inches roll over into a foot). */
    fun feetInchesText(cm: Double?, format: (Double, Int) -> String = Fmt::num): Pair<String, String> {
        val h = cm?.let { BodyUnitMath.feetInches(it) } ?: return "" to ""
        return format(h.feet.toDouble(), 0) to format(h.inches, BodyUnitMath.wholeOrOneDecimal(h.inches))
    }

    /** The target weight field in [units] (one decimal). */
    fun targetText(kg: Double?, units: BodyUnits, format: (Double, Int) -> String = Fmt::num): String =
        kg?.let { BodyUnitMath.massInput(it, units, 1, format) }.orEmpty()

    /** Digits and a decimal separator ("72,5", "72.5", "٧٢٫٥"), at most [max]. */
    fun decimal(input: String, max: Int): String = input.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' || ch == '٫' }.take(max)

    /** Whole feet: one digit. */
    fun feet(input: String): String = input.filter { it.isDigit() }.take(1)

    /** Inches: one decimal at most, so what is typed reads back as typed. */
    fun inches(input: String): String = BodyUnitMath.limitDecimals(decimal(input, 4), BodyUnitMath.INCH_DECIMALS)

    /** The target field in [units]: pounds take one decimal at most. */
    fun target(input: String, units: BodyUnits): String =
        decimal(input, 5).let { if (units == BodyUnits.IMPERIAL) BodyUnitMath.limitDecimals(it, BodyUnitMath.LB_DECIMALS) else it }

    /** The height of the metric field: [initialCm] exactly while it shows its starting text, else as typed. */
    fun heightFromMetric(text: String, initialCm: Double?, format: (Double, Int) -> String = Fmt::num, parse: (String) -> Double? = Fmt::parseDecimal): Double? =
        if (initialCm != null && text == heightText(initialCm, format)) initialCm else parse(text)

    /** The height of the feet and inches fields: [initialCm] exactly while both show their starting text. */
    fun heightFromImperial(
        feet: String,
        inches: String,
        initialCm: Double?,
        format: (Double, Int) -> String = Fmt::num,
        parse: (String) -> Double? = Fmt::parseDecimal,
    ): Double? =
        if (initialCm != null && (feet to inches) == feetInchesText(initialCm, format)) initialCm else BodyUnitMath.cmFromFeetInches(feet, inches, parse)

    /** The target of [text] in [units]: none when empty, [initialKg] exactly while it shows its starting text. */
    fun targetFrom(
        text: String,
        units: BodyUnits,
        initialKg: Double?,
        format: (Double, Int) -> String = Fmt::num,
        parse: (String) -> Double? = Fmt::parseDecimal,
    ): Double? = when {
        text.isBlank() -> null
        initialKg != null && text == targetText(initialKg, units, format) -> initialKg
        else -> BodyUnitMath.parseMass(text, units, parse)
    }

    /**
     * The target text after switching to [to]: the value again in the new unit, or [text] as it is when
     * it is not a number (so Save stays blocked by its error instead of removing the stored target).
     */
    fun targetAfterSwitch(text: String, kg: Double?, to: BodyUnits, format: (Double, Int) -> String = Fmt::num): String =
        if (text.isNotBlank() && kg == null) text else targetText(kg, to, format)

    fun heightOk(cm: Double?): Boolean = cm != null && cm in HEIGHT_RANGE_CM

    fun targetOk(text: String, kg: Double?): Boolean = text.isBlank() || (kg != null && kg in TARGET_RANGE_KG)
}

/**
 * Profile form, shared by the onboarding and the edit dialog. It starts in [initialUnits] (the setting,
 * or a fresh install's suggestion) and [onSubmit] gets the units chosen in it.
 */
@Composable
fun ProfileForm(
    initial: Profile?,
    submitLabel: String,
    onSubmit: (ProfileDraft, BodyUnits) -> Unit,
    onCancel: (() -> Unit)?,
    modifier: Modifier = Modifier,
    initialUnits: BodyUnits = Fmt.bodyUnits,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(initial?.sex ?: Sex.MALE) }
    var birthEpochDay by rememberSaveable { mutableStateOf(initial?.birthDate?.toEpochDay()) }
    var units by rememberSaveable { mutableStateOf(initialUnits) }
    // The values themselves, in cm and kg: switching units shows them again, it never rounds them.
    var heightCm by rememberSaveable { mutableStateOf(initial?.heightCm) }
    var targetKg by rememberSaveable { mutableStateOf(initial?.targetWeightKg) }
    var heightText by rememberSaveable { mutableStateOf(ProfileBodyFields.heightText(initial?.heightCm)) }
    var feetText by rememberSaveable { mutableStateOf(ProfileBodyFields.feetInchesText(initial?.heightCm).first) }
    var inchesText by rememberSaveable { mutableStateOf(ProfileBodyFields.feetInchesText(initial?.heightCm).second) }
    var targetText by rememberSaveable { mutableStateOf(ProfileBodyFields.targetText(initial?.targetWeightKg, initialUnits)) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }

    val birthDate = birthEpochDay?.let { LocalDate.ofEpochDay(it) }
    val height = heightCm
    val nameOk = name.isNotBlank()
    val heightOk = ProfileBodyFields.heightOk(height)
    val targetOk = ProfileBodyFields.targetOk(targetText, targetKg)
    val birthOk = birthDate != null && Period.between(birthDate, LocalDate.now()).years in 5..120
    val draft = if (birthDate != null && height != null && nameOk && heightOk && targetOk && birthOk) {
        ProfileDraft(
            name = name.trim(),
            sex = sex,
            birthDate = birthDate,
            heightCm = height,
            targetWeightKg = if (targetText.isBlank()) null else targetKg,
        )
    } else {
        null
    }
    val imperial = units == BodyUnits.IMPERIAL
    val switchUnits = { to: BodyUnits ->
        if (to != units) {
            units = to
            heightText = ProfileBodyFields.heightText(heightCm)
            val (ft, inches) = ProfileBodyFields.feetInchesText(heightCm)
            feetText = ft
            inchesText = inches
            targetText = ProfileBodyFields.targetAfterSwitch(targetText, targetKg, to)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(30) },
            label = { Text(stringResource(R.string.profile_name)) },
            singleLine = true,
            isError = attempted && !nameOk,
            supportingText = { if (attempted && !nameOk) Text(stringResource(R.string.profile_name_error)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.profile_sex), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Sex.entries.forEachIndexed { i, s ->
                SegmentedButton(
                    selected = sex == s,
                    onClick = { sex = s },
                    shape = SegmentedButtonDefaults.itemShape(i, Sex.entries.size),
                    label = { Text(stringResource(s.labelRes)) },
                )
            }
        }
        Text(stringResource(R.string.profile_birth_date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.DateRange, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                birthDate?.let {
                    val years = Period.between(it, LocalDate.now()).years
                    stringResource(R.string.profile_birth_date_age, Fmt.date(it), pluralStringResource(R.plurals.value_years, years, Fmt.count(years.toLong())))
                } ?: stringResource(R.string.profile_pick_date),
                modifier = Modifier.weight(1f),
            )
        }
        if (attempted && !birthOk) {
            Text(stringResource(R.string.profile_birth_date_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.body_units_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            BodyUnits.entries.forEachIndexed { i, u ->
                val spoken = stringResource(if (u == BodyUnits.IMPERIAL) R.string.body_units_imperial_spoken else R.string.body_units_metric_spoken)
                SegmentedButton(
                    selected = units == u,
                    onClick = { switchUnits(u) },
                    shape = SegmentedButtonDefaults.itemShape(i, BodyUnits.entries.size),
                    label = { Text(stringResource(if (u == BodyUnits.IMPERIAL) R.string.body_units_imperial else R.string.body_units_metric)) },
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        }
        Text(stringResource(R.string.body_units_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val heightError = attempted && !heightOk
        if (imperial) {
            val bounds = BodyUnitMath.heightBoundsInches(ProfileBodyFields.HEIGHT_RANGE_CM)
            val errorText = stringResource(R.string.profile_height_error_range, Fmt.feetInchesOf(bounds.first), Fmt.feetInchesOf(bounds.last))
            val feetField = @Composable { fieldModifier: Modifier ->
                OutlinedTextField(
                    value = feetText,
                    onValueChange = {
                        feetText = ProfileBodyFields.feet(it)
                        heightCm = ProfileBodyFields.heightFromImperial(feetText, inchesText, initial?.heightCm)
                    },
                    label = { Text(stringResource(R.string.profile_height_feet)) },
                    suffix = { Text(stringResource(R.string.unit_ft)) },
                    singleLine = true,
                    isError = heightError,
                    supportingText = { if (heightError) Text(errorText) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = fieldModifier,
                )
            }
            val inchesField = @Composable { fieldModifier: Modifier ->
                OutlinedTextField(
                    value = inchesText,
                    onValueChange = {
                        inchesText = ProfileBodyFields.inches(it)
                        heightCm = ProfileBodyFields.heightFromImperial(feetText, inchesText, initial?.heightCm)
                    },
                    label = { Text(stringResource(R.string.profile_height_inches)) },
                    suffix = { Text(stringResource(R.string.unit_in)) },
                    singleLine = true,
                    isError = heightError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = fieldModifier,
                )
            }
            // Side by side; one under the other at large font sizes, where two labels do not fit in a row.
            if (LocalDensity.current.fontScale > STACK_FONT_SCALE) {
                feetField(Modifier.fillMaxWidth())
                inchesField(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    feetField(Modifier.weight(1f))
                    inchesField(Modifier.weight(1f))
                }
            }
        } else {
            OutlinedTextField(
                value = heightText,
                onValueChange = {
                    heightText = ProfileBodyFields.decimal(it, 5)
                    heightCm = ProfileBodyFields.heightFromMetric(heightText, initial?.heightCm)
                },
                label = { Text(stringResource(R.string.profile_height)) },
                suffix = { Text(stringResource(R.string.unit_cm)) },
                singleLine = true,
                isError = heightError,
                supportingText = {
                    if (heightError) Text(stringResource(R.string.profile_height_error, Fmt.count(80), Fmt.count(250)))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = targetText,
            onValueChange = {
                targetText = ProfileBodyFields.target(it, units)
                targetKg = ProfileBodyFields.targetFrom(targetText, units, initial?.targetWeightKg)
            },
            label = { Text(stringResource(R.string.profile_target_weight)) },
            suffix = { Text(Fmt.bodyWeightUnit(units)) },
            singleLine = true,
            isError = !targetOk,
            supportingText = {
                if (!targetOk) {
                    if (imperial) {
                        val (low, high) = Fmt.bodyWeightBounds(ProfileBodyFields.TARGET_RANGE_KG, units)
                        Text(stringResource(R.string.profile_target_weight_error_range, low, high))
                    } else {
                        Text(stringResource(R.string.profile_target_weight_error, Fmt.count(20), Fmt.count(300)))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        val submit = {
            attempted = true
            draft?.let { onSubmit(it, units) }
        }
        if (onCancel == null) {
            Button(onClick = { submit() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(submitLabel) }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = { submit() }) { Text(submitLabel) }
            }
        }
    }

    if (showDatePicker) {
        DatePickerModal(
            initial = birthDate ?: LocalDate.of(1990, 1, 1),
            onPick = { birthEpochDay = it.toEpochDay() },
            onDismiss = { showDatePicker = false },
        )
    }
}

@Composable
fun ProfileDialog(initial: Profile?, onSubmit: (ProfileDraft, BodyUnits) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 520.dp)
                .imePadding(),
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(if (initial == null) R.string.profile_new else R.string.profile_edit),
                    style = MaterialTheme.typography.headlineSmall,
                )
                ProfileForm(
                    initial = initial,
                    submitLabel = stringResource(R.string.action_save),
                    onSubmit = onSubmit,
                    onCancel = onDismiss,
                )
            }
        }
    }
}

/** Above this font scale the feet and inches fields are stacked. */
private const val STACK_FONT_SCALE = 1.3f
