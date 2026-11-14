package com.enjoyyourtime.globalfitness.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Constraints

/**
 * Whether [text] in [style], laid out at most [maxWidth] px wide, fits in [maxLines] lines whole (no
 * ellipsis) and breaks only between words ([breaksBetweenWords]): no word is too wide for the room
 * and split in the middle. Chinese and Japanese may break between any characters; Korean, which
 * puts spaces between its words, only at them.
 *
 * [aloneWidth] is the room the text would have alone (the whole row, when a layout decides whether
 * something shares the row with it). Chinese or Japanese text that fits on one line there is not
 * taken as fitting [maxWidth] on more lines ([wrapsOnlyToShareTheRow]): "今日の食" / "事" cuts a
 * word just the same, only the script does not show it with a space.
 */
fun TextMeasurer.fitsWholeWords(
    text: String,
    style: TextStyle,
    maxWidth: Int,
    maxLines: Int = Int.MAX_VALUE,
    aloneWidth: Int = maxWidth,
): Boolean {
    if (maxWidth <= 0) return false
    val layout = measure(text, style, maxLines = maxLines, constraints = Constraints(maxWidth = maxWidth))
    if (layout.hasVisualOverflow) return false
    val ends = (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }
    if (!breaksBetweenWords(text, ends, hangulBreaksAnywhere = false)) return false
    if (aloneWidth <= maxWidth || layout.lineCount == 1 || !writtenWithoutSpaces(text)) return true
    val alone = measure(text, style, maxLines = maxLines, constraints = Constraints(maxWidth = aloneWidth))
    return !wrapsOnlyToShareTheRow(text, linesInRoom = layout.lineCount, linesAlone = alone.lineCount)
}

/**
 * Whether [text], written in a script without spaces between words (Chinese, Japanese), would be
 * wrapped only because something shares its row: [linesInRoom] lines there, one line alone. A text
 * that needs more than one line even alone wraps as it always did.
 */
internal fun wrapsOnlyToShareTheRow(text: String, linesInRoom: Int, linesAlone: Int): Boolean =
    writtenWithoutSpaces(text) && linesInRoom > 1 && linesAlone == 1

/** Whether [text] has Han, Hiragana or Katakana in it (Korean puts spaces between words: not). */
internal fun writtenWithoutSpaces(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        if (Character.UnicodeScript.of(cp) in CJ_SCRIPTS) return true
        i += Character.charCount(cp)
    }
    return false
}

private val CJ_SCRIPTS = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)

/** [text] with every digit as "0": a decision measured on it does not change with the figures (tabular digits are equally wide). */
fun digitTemplate(text: String): String = buildString(text.length) { text.forEach { append(if (it in '1'..'9') '0' else it) } }

/** The width in px of [text] in [style] on one line. */
fun TextMeasurer.oneLineWidth(text: String, style: TextStyle): Int =
    measure(text, style, maxLines = 1, softWrap = false).size.width

/**
 * Whether something [besideWidth] px wide (its natural width), [gap] px apart, leaves the rest of a
 * row [max] px wide to a text that [fitsIn] that room with whole words: side by side when true,
 * otherwise one under the other. The text takes what is left, as `Modifier.weight(1f)` in a Row.
 */
internal fun fitsBeside(besideWidth: Int, gap: Int, max: Int, fitsIn: (room: Int) -> Boolean): Boolean {
    val room = max - gap - besideWidth
    return room > 0 && fitsIn(room)
}

/**
 * [text] as a [Text] in [style], hyphenated only where a word would otherwise be split in the middle
 * ("Körperzusammensetz" / "ung" at a large font on a narrow phone): wherever its words fit, it looks
 * exactly as it always did. Decided from the text's own layout (no subcomposition, so it also works
 * where a parent asks for intrinsic sizes, as the input dialogs do): laid out as usual first, and
 * only if that splits a word, at that width, laid out again with hyphenation.
 */
@Composable
fun HyphenatedWhereNeededText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val merged = LocalTextStyle.current.merge(style)
    // The width at which hyphenation is on (-1: off).
    var hyphenatedAt by remember(text, merged) { mutableIntStateOf(-1) }
    Text(
        text,
        modifier = modifier,
        style = if (hyphenatedAt >= 0) merged.copy(hyphens = Hyphens.Auto) else merged,
        color = color,
        onTextLayout = { layout ->
            val width = layout.layoutInput.constraints.maxWidth
            if (hyphenatedAt < 0) {
                val ends = (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }
                if (!breaksBetweenWords(text, ends)) hyphenatedAt = width
            } else if (width != hyphenatedAt) {
                hyphenatedAt = -1
            }
        },
    )
}
