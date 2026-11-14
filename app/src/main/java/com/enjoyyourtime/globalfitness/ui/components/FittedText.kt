package com.enjoyyourtime.globalfitness.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * The title of a top app bar, readable in every language: one line in the bar's own style, a few
 * steps smaller when it is a little too long ("Entraînement en cours"), and on two lines at the
 * size of the smaller title style when even that does not fit (a long exercise name such as
 * "Développé couché à la barre"). An ellipsis only past two lines.
 */
@Composable
fun TopBarTitle(text: String, modifier: Modifier = Modifier) {
    // The bar provides its title style (titleLarge) and colour.
    val style = LocalTextStyle.current
    BasicText(
        text,
        modifier = modifier,
        // The line height follows the size, so two smaller lines stay within the bar's height.
        style = style.copy(color = LocalContentColor.current, lineHeight = relativeLineHeight(style)),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = TopBarTitleSize(style.fontSize.takeIf { it.isSpecified } ?: TOP_BAR_TITLE_SIZE),
    )
}

/** One line from [max] down to [TOP_BAR_ONE_LINE_MIN], else two lines at [TOP_BAR_TWO_LINES]. */
private data class TopBarTitleSize(val max: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        var size = max.value
        while (size >= TOP_BAR_ONE_LINE_MIN.value) {
            val layout = performLayout(constraints, text, size.sp)
            if (layout.lineCount == 1 && !layout.hasVisualOverflow) return size.sp
            size -= TOP_BAR_STEP
        }
        return TOP_BAR_TWO_LINES
    }
}

private fun relativeLineHeight(style: TextStyle): TextUnit =
    if (style.lineHeight.isSpecified && style.fontSize.isSpecified) {
        (style.lineHeight.value / style.fontSize.value).em
    } else {
        style.lineHeight
    }

/** M3 titleLarge, the small top app bar's title size, should the bar not provide one. */
private val TOP_BAR_TITLE_SIZE = 22.sp

/** The smallest one-line title: a few steps below titleLarge, still clearly a title. */
private val TOP_BAR_ONE_LINE_MIN = 18.sp

/** Two lines at titleMedium's size fit the 64 dp bar. */
private val TOP_BAR_TWO_LINES = 16.sp
private const val TOP_BAR_STEP = 1f

/**
 * Auto-size for short labels in narrow columns (a table's headers): the largest size from [max]
 * down to [min] at which the text fits in the text's maxLines with every line break between words,
 * so a word too long for its column ("Подход", "المجموعة") shrinks instead of being split in the
 * middle. Chinese, Japanese and Korean text, which breaks between characters, keeps [max].
 *
 * The rule: the text never splits a word, and it is never smaller than it would be at font scale
 * 1.0 in the same space. [min] is the smallest size at scale 1.0; at a larger scale the floor is
 * [normalScaleFloor] of it (the same size on screen), as [min] in sp would not fit where it fits at
 * 1.0. Only a text that reached [min] still splitting a word or overflowing gets below [min].
 */
data class WholeWordsAutoSize(val min: TextUnit, val max: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val floor = normalScaleFloor(min).value
        return largestFitting(max.value, floor, WHOLE_WORDS_STEP) { size ->
            val layout = performLayout(constraints, text, size.sp)
            !layout.hasVisualOverflow && breaksBetweenWords(text.text, layout.lineEnds())
        }.sp
    }
}

/**
 * The smallest size a shrinking label may take: [min] at font scale 1.0 and below; at a larger
 * scale, the size in sp that is as large on screen as [min] is at 1.0 ([min]'s value in dp, through
 * the non-linear scaling of Android 14+). A label that fits at 1.0 then fits at any scale.
 */
fun Density.normalScaleFloor(min: TextUnit): TextUnit = normalScaleFloor(min.value, min.value.dp.toSp().value).sp

/** [normalScaleFloor] on plain values: [minSp] and the same value in dp converted to sp. */
internal fun normalScaleFloor(minSp: Float, minDpAsSp: Float): Float = minOf(minSp, minDpAsSp)

/**
 * The largest of the sizes [max], [max] − [step], … above [floor] for which [fits] holds, else
 * [floor]. A binary search: it takes [fits] to be true from some size down (a smaller text does not
 * fit worse), so it lays the text out about log2 of the steps times instead of once per step.
 */
internal fun largestFitting(max: Float, floor: Float, step: Float, fits: (Float) -> Boolean): Float {
    var count = 0
    while (max - count * step > floor) count++
    // Smallest index (largest size) that fits, among 0 until count; count stands for the floor.
    var low = 0
    var high = count
    while (low < high) {
        val mid = (low + high) ushr 1
        if (fits(max - mid * step)) high = mid else low = mid + 1
    }
    return if (low < count) max - low * step else floor
}

private const val WHOLE_WORDS_STEP = 0.5f

private fun TextLayoutResult.lineEnds(): List<Int> = (0 until lineCount - 1).map { getLineEnd(it) }

/**
 * Whether every line break of [text] (each line's end offset in [lineEnds]) falls between words:
 * at a space or a hyphen, or between characters of scripts written without spaces. A break next to
 * a combining mark (a Devanagari vowel sign or virama), a zero-width joiner or non-joiner, or a
 * no-break space is inside a word, and so is one inside a number ("2.|410"). With [hangulBreaksAnywhere]
 * false, Korean, which separates its words with spaces, must break at them too.
 */
internal fun breaksBetweenWords(text: String, lineEnds: List<Int>, hangulBreaksAnywhere: Boolean = true): Boolean = lineEnds.all { end ->
    if (end <= 0 || end >= text.length) return@all true
    val before = text.codePointBefore(end)
    val after = text.codePointAt(end)
    if (before in NO_BREAK_SPACES || after in NO_BREAK_SPACES) return@all false
    if (insideNumber(text, end)) return@all false
    !(isWordCharacter(before) && isWordCharacter(after)) ||
        breaksBetweenCharacters(before, hangulBreaksAnywhere) || breaksBetweenCharacters(after, hangulBreaksAnywhere)
}

private fun isWordCharacter(codePoint: Int): Boolean =
    Character.isLetterOrDigit(codePoint) || codePoint == ZWNJ || codePoint == ZWJ || Character.getType(codePoint).toByte() in COMBINING_MARKS

/** A break right after the "." or "," of "2.410" / "1,5". */
private fun insideNumber(text: String, end: Int): Boolean {
    if (end < 2) return false
    val separator = text[end - 1]
    return (separator == '.' || separator == ',') && text[end - 2].isDigit() && text[end].isDigit()
}

private fun breaksBetweenCharacters(codePoint: Int, hangulBreaksAnywhere: Boolean): Boolean {
    val script = Character.UnicodeScript.of(codePoint)
    return script in UNSPACED_SCRIPTS || (hangulBreaksAnywhere && script == Character.UnicodeScript.HANGUL)
}

private val UNSPACED_SCRIPTS = setOf(
    Character.UnicodeScript.HAN,
    Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA,
)

private val COMBINING_MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK)
private const val ZWNJ = 0x200C
private const val ZWJ = 0x200D
private val NO_BREAK_SPACES = setOf(0x00A0, 0x2007, 0x202F, 0x2060)
