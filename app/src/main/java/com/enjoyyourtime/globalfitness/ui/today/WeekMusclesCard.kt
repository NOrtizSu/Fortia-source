package com.enjoyyourtime.globalfitness.ui.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.ui.components.fitsBeside
import com.enjoyyourtime.globalfitness.ui.components.fitsWholeWords
import com.enjoyyourtime.globalfitness.training.data.MuscleMapMode
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.AppIcons
import com.enjoyyourtime.globalfitness.ui.progress.MuscleMapLogic
import com.enjoyyourtime.globalfitness.ui.progress.MuscleRegion
import com.enjoyyourtime.globalfitness.ui.progress.MusclesUiState
import com.enjoyyourtime.globalfitness.ui.progress.WeekSummary
import com.enjoyyourtime.globalfitness.ui.progress.rememberMuscleShadeColors
import com.enjoyyourtime.globalfitness.ui.training.BodyMapPair

/**
 * Hoy's "Muscles this week": a small body map colored by this week's sets and one line naming the
 * muscle groups on track and below their range. The figure is decorative (the line says it);
 * tapping the card opens Progreso → Músculos.
 */
@Composable
fun WeekMusclesCard(muscles: MusclesUiState, female: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = rememberMuscleShadeColors()
    val snapshots = muscles.snapshots
    val title = stringResource(R.string.today_muscles_title)
    val summary = weekSummaryText(MuscleMapLogic.weekSummary(snapshots.mapValues { it.value.volume }))
    val base = LocalTextStyle.current
    val titleStyle = base.merge(MaterialTheme.typography.titleMedium)
    val summaryStyle = base.merge(MaterialTheme.typography.bodyMedium)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val map = @Composable {
        BodyMapPair(
            female = female,
            fill = { m -> colors[snapshots[m]?.let { MuscleMapLogic.shade(MuscleMapMode.WEEKLY_SETS, it) }] },
            modifier = Modifier.width(MAP_WIDTH).clearAndSetSemantics { },
            showCaptions = false,
            shape = muscles.shape.shape,
        )
    }
    val texts = @Composable { modifier: Modifier, lines: Int ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = titleStyle)
            Text(summary, style = summaryStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }
    val chevron = @Composable { Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    AppCard(modifier, onClick = onOpen, onClickLabel = stringResource(R.string.today_muscles_open)) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            val max = constraints.maxWidth
            // The texts beside the figure while their words fit whole there; otherwise (a large font, a
            // narrow phone, a long word) under it, across the card.
            val beside = remember(title, summary, max, measurer, density) {
                with(density) {
                    fitsBeside((MAP_WIDTH + MAP_GAP + CHEVRON_SIZE).roundToPx(), 0, max) { room ->
                        // Only the title must keep its one line: the summary is a sentence and wraps beside
                        // the figures in any script, as it always did.
                        measurer.fitsWholeWords(title, titleStyle, room, aloneWidth = max) &&
                            measurer.fitsWholeWords(summary, summaryStyle, room, SUMMARY_LINES)
                    }
                }
            }
            if (beside) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    map()
                    Spacer(Modifier.width(MAP_GAP))
                    texts(Modifier.weight(1f), SUMMARY_LINES)
                    chevron()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        map()
                        Spacer(Modifier.weight(1f))
                        chevron()
                    }
                    // Across the card the summary shows whole, however many lines it takes.
                    texts(Modifier, Int.MAX_VALUE)
                }
            }
        }
    }
}

private val MAP_WIDTH = 104.dp
private val MAP_GAP = 16.dp
private val CHEVRON_SIZE = 24.dp
private const val SUMMARY_LINES = 3

/** "On track: chest and back · Below target: legs". */
@Composable
private fun weekSummaryText(summary: WeekSummary): String = when (summary) {
    WeekSummary.NoSets -> stringResource(R.string.today_muscles_none)
    WeekSummary.AllOnTrack -> stringResource(R.string.today_muscles_all_on_track)
    is WeekSummary.Mixed -> {
        val onTrack = summary.onTrack.map { stringResource(it.labelRes) }
        val below = summary.below.map { stringResource(it.labelRes) }
        listOfNotNull(
            onTrack.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.today_muscles_on_track, Fmt.list(it)) },
            stringResource(R.string.today_muscles_below, Fmt.list(below)),
        ).joinToString(" · ")
    }
}

@get:StringRes
private val MuscleRegion.labelRes: Int
    get() = when (this) {
        MuscleRegion.CHEST -> R.string.progress_region_chest
        MuscleRegion.BACK -> R.string.progress_region_back
        MuscleRegion.SHOULDERS -> R.string.progress_region_shoulders
        MuscleRegion.ARMS -> R.string.progress_region_arms
        MuscleRegion.CORE -> R.string.progress_region_core
        MuscleRegion.LEGS -> R.string.progress_region_legs
    }
