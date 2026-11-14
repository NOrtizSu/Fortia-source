package com.enjoyyourtime.globalfitness.ui.food

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.AppIcons
import com.enjoyyourtime.globalfitness.ui.components.WholeWordsAutoSize
import com.enjoyyourtime.globalfitness.ui.components.digitTemplate
import com.enjoyyourtime.globalfitness.ui.components.fitsBeside
import com.enjoyyourtime.globalfitness.ui.components.fitsWholeWords
import com.enjoyyourtime.globalfitness.ui.components.oneLineWidth
import com.enjoyyourtime.globalfitness.ui.theme.TabularNumbers

/** Hoy's "Food today · 1,250 / 2,300 kcal" card with its progress; opens the Comida tab. */
@Composable
fun FoodTodayCard(state: FoodTodayUi, onOpen: () -> Unit) {
    val eaten = FoodFormat.kcal(state.kcal)
    val text = state.goalKcal?.let { stringResource(R.string.foodlog_today_of, eaten, FoodFormat.kcal(it)) } ?: stringResource(R.string.value_kcal, eaten)
    val title = stringResource(R.string.foodlog_today_title)
    val description = stringResource(R.string.foodlog_label_value, title, text)
    AppCard(onClick = onOpen, onClickLabel = stringResource(R.string.foodlog_today_open)) {
        Column(
            Modifier.padding(16.dp).clearAndSetSemantics { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TodayTitleAndValue(AppIcons.Restaurant, title, text)
            val goal = state.goalKcal
            if (goal != null && goal > 0) {
                LinearProgressIndicator(
                    progress = { (state.kcal / goal).toFloat().coerceIn(0f, 1f) },
                    color = if (state.kcal > goal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        }
    }
}

/**
 * The icon, title and value line of Hoy's food and water cards ("Food today · 537 / 2,400 kcal").
 * The value is never split; the title wraps between words. They share the line when the title fits
 * with whole words in the room the value leaves; otherwise (a large font, a narrow phone, a long
 * word such as "Ernährung") the value goes under the title. Measured, not decided by language or
 * font scale. A title word too wide even for the whole line shrinks a little ([WholeWordsAutoSize]).
 */
@Composable
internal fun TodayTitleAndValue(icon: ImageVector, title: String, value: String) {
    val base = LocalTextStyle.current
    val titleStyle = base.merge(MaterialTheme.typography.titleMedium)
    val valueStyle = base.merge(MaterialTheme.typography.titleSmall.merge(TabularNumbers))
    val measurer = rememberTextMeasurer()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        BoxWithConstraints(Modifier.weight(1f)) {
            val max = constraints.maxWidth
            // The value measured with every digit as "0" (tabular digits are equally wide): the line does
            // not flip with each glass or food, only when the value gets a digit more or less.
            val valueShape = digitTemplate(value)
            val beside = remember(title, valueShape, titleStyle, valueStyle, max, measurer) {
                fitsBeside(measurer.oneLineWidth(valueShape, valueStyle), gap = 0, max = max) { room ->
                    measurer.fitsWholeWords(title, titleStyle, room, aloneWidth = max)
                }
            }
            val titleText = @Composable { modifier: Modifier ->
                BasicText(
                    title,
                    modifier = modifier,
                    style = titleStyle.copy(color = LocalContentColor.current),
                    autoSize = WholeWordsAutoSize(min = TITLE_MIN, max = titleStyle.fontSize),
                )
            }
            if (beside) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    titleText(Modifier.weight(1f))
                    Text(value, style = valueStyle)
                }
            } else {
                Column {
                    titleText(Modifier)
                    Text(value, style = valueStyle)
                }
            }
        }
    }
}

/** The smallest a card title shrinks to (at font scale 1.0; titleMedium is 16 sp). */
private val TITLE_MIN = 12.sp
