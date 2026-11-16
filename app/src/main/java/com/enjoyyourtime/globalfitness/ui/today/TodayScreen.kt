package com.enjoyyourtime.globalfitness.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.account.AccountUser
import com.enjoyyourtime.globalfitness.ble.GattSessionInfo
import com.enjoyyourtime.globalfitness.ble.LiveScale
import com.enjoyyourtime.globalfitness.ble.ScaleSuggestion
import com.enjoyyourtime.globalfitness.ble.ScanStatus
import com.enjoyyourtime.globalfitness.cloud.CloudSyncStatus
import com.enjoyyourtime.globalfitness.data.Sex
import com.enjoyyourtime.globalfitness.domain.Metric
import com.enjoyyourtime.globalfitness.domain.TimePoint
import com.enjoyyourtime.globalfitness.domain.Trends
import com.enjoyyourtime.globalfitness.health.HcAvailability
import com.enjoyyourtime.globalfitness.wearable.WearableSummary
import com.enjoyyourtime.globalfitness.ui.BleAccess
import com.enjoyyourtime.globalfitness.ui.Entry
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.MainUiState
import com.enjoyyourtime.globalfitness.ui.label
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.AppIcons
import com.enjoyyourtime.globalfitness.ui.components.ProgressRing
import com.enjoyyourtime.globalfitness.ui.components.SectionTitle
import com.enjoyyourtime.globalfitness.ui.components.Sparkline
import com.enjoyyourtime.globalfitness.ui.components.StatusChip
import com.enjoyyourtime.globalfitness.ui.components.TabPage
import com.enjoyyourtime.globalfitness.ui.components.WholeWordsAutoSize
import com.enjoyyourtime.globalfitness.ui.components.HyphenatedWhereNeededText
import com.enjoyyourtime.globalfitness.ui.components.digitTemplate
import com.enjoyyourtime.globalfitness.ui.components.fitsBeside
import com.enjoyyourtime.globalfitness.ui.components.fitsWholeWords
import com.enjoyyourtime.globalfitness.ui.components.oneLineWidth
import com.enjoyyourtime.globalfitness.ui.components.writtenWithoutSpaces
import com.enjoyyourtime.globalfitness.ui.devices.ScaleSuggestionCard
import com.enjoyyourtime.globalfitness.ui.food.FoodTodayCard
import com.enjoyyourtime.globalfitness.ui.food.FoodTodayUi
import com.enjoyyourtime.globalfitness.ui.food.WaterTodayCard
import com.enjoyyourtime.globalfitness.ui.wearables.wearableStatus
import com.enjoyyourtime.globalfitness.ui.health.HealthDashboard
import com.enjoyyourtime.globalfitness.ui.health.HealthFormat
import com.enjoyyourtime.globalfitness.ui.health.HealthUiState
import com.enjoyyourtime.globalfitness.ui.health.HealthViewModel
import com.enjoyyourtime.globalfitness.ui.progress.MusclesUiState
import com.enjoyyourtime.globalfitness.ui.theme.TabularNumbers
import com.enjoyyourtime.globalfitness.ui.training.TrainingTodayCard
import com.enjoyyourtime.globalfitness.ui.training.music.TodayMusicCard
import com.enjoyyourtime.globalfitness.ui.training.music.musicSuggestions
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.abs

private val HIGHLIGHTS = listOf(Metric.FAT_PERCENT, Metric.MUSCLE, Metric.WATER, Metric.VISCERAL)
private const val SLEEP_GOAL_MINUTES = 8 * 60
private const val SPARKLINE_DAYS = 30

/** The smallest a highlight tile's metric name shrinks to (labelLarge is 14 sp). */
private val TILE_LABEL_MIN = 11.sp

/** The smallest a ring's caption shrinks to (labelSmall is 11 sp). */
private val RING_CAPTION_MIN = 9.sp

/** A ring's size on Hoy (ProgressRing's own default), and the gap between rings that wrap. */
private val RING_SIZE = 96.dp
private val RING_GAP = 8.dp

/** The weight card's 30-day line, the gap before it, and the gaps in its weight and trend lines. */
private val SPARKLINE_WIDTH = 112.dp
private val SPARKLINE_GAP = 16.dp
private val WEIGHT_UNIT_GAP = 4.dp
private val TREND_ICON = 18.dp
private val TREND_GAP = 6.dp

/**
 * Everything Hoy shows that does not come from the measurements. Each value is read where it is shown,
 * so a change (the live weight, several times a second while weighing) recomposes the card that shows
 * it, not the whole page.
 */
@Stable
class TodayStatus(
    private val scanState: State<ScanStatus>,
    private val liveState: State<LiveScale>,
    private val sessionsState: State<Map<String, GattSessionInfo>>,
    private val healthState: State<HealthUiState>,
    private val dashboardState: State<HealthDashboard?>,
    private val userState: State<AccountUser?>,
    private val cloudState: State<CloudSyncStatus>,
    private val wearableState: State<WearableSummary?>,
    private val suggestionState: State<ScaleSuggestion?>,
) {
    val scanStatus: ScanStatus get() = scanState.value
    val live: LiveScale get() = liveState.value
    val sessions: Map<String, GattSessionInfo> get() = sessionsState.value
    val health: HealthUiState get() = healthState.value
    val dashboard: HealthDashboard? get() = dashboardState.value
    val user: AccountUser? get() = userState.value
    val cloud: CloudSyncStatus get() = cloudState.value
    val wearable: WearableSummary? get() = wearableState.value

    /** A nearby scale waiting for "Is this your scale?" (same as in Devices). */
    val suggestion: ScaleSuggestion? get() = suggestionState.value
}

/**
 * Today: greeting with today's rings (Health Connect), quick status chips, the weighing in progress,
 * today's workout, music and this week's muscles (once the user has trained), the latest weight
 * with its 30-day trend and body composition highlights.
 */
@Composable
fun TodayScreen(
    state: MainUiState,
    status: TodayStatus,
    muscles: MusclesUiState,
    /** The food card, null while hidden (nothing logged, no goal set). */
    food: FoodTodayUi?,
    /** Today, for the water card; null while it is hidden. */
    waterDate: LocalDate?,
    onOpenFood: () -> Unit,
    access: BleAccess,
    onRetryScan: () -> Unit,
    onConnectHealth: () -> Unit,
    onInstallHealth: () -> Unit,
    onOpenMetric: (Metric) -> Unit,
    onAddWeight: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenBand: () -> Unit,
    onOpenTraining: () -> Unit,
    onOpenMuscles: () -> Unit,
    onOpenSubPage: (route: String) -> Unit,
    onAcceptSuggestion: () -> Unit,
    onDeclineSuggestion: () -> Unit,
) {
    // Keeps relative times and the visibility of a failed session fresh. Read only by the items that
    // show a time: the tick does not recompose the page.
    val clock = rememberClock()
    val entries = state.entries
    val music = musicSuggestions()
    // The list changes shape only when these change, not on every status update.
    val conflict by remember(status) {
        derivedStateOf { status.user != null && (status.cloud.conflict != null || status.cloud.deletionPending) }
    }
    val scaleVisible by remember(status) {
        derivedStateOf { scaleCardVisible(status.scanStatus, status.live, visibleSession(status.sessions, clock.value)) }
    }
    val latestComposition = remember(entries) { entries.lastOrNull { it.composition.fatPercent != null } }

    TabPage(title = stringResource(R.string.nav_today)) {
        item(key = "hero") {
            HeroCard(
                name = state.profile?.name,
                health = status.health,
                dashboard = status.dashboard,
                onConnect = onConnectHealth,
                onInstall = onInstallHealth,
                onOpenActivity = onOpenActivity,
            )
        }
        if (conflict) {
            item(key = "conflict") {
                AppCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    onClick = onOpenAccount,
                    onClickLabel = stringResource(R.string.today_open_account),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.today_cloud_paused_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                            Text(
                                stringResource(R.string.today_cloud_paused_text),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
        item(key = "chips") {
            StatusChips(
                status = status,
                onOpenAccount = onOpenAccount,
                onOpenDevices = onOpenDevices,
                onOpenBand = onOpenBand,
            )
        }
        status.suggestion?.let { s ->
            item(key = "scale-suggestion") { ScaleSuggestionCard(s, onAccept = onAcceptSuggestion, onDecline = onDeclineSuggestion) }
        }
        if (scaleVisible) {
            item(key = "scale") {
                ScaleLiveCard(status.scanStatus, status.live, visibleSession(status.sessions, clock.value), access, onRetryScan)
            }
        }
        // Only for people who train (any workout, the one in progress included): a scale-only user
        // keeps the weight near the top. Below the cloud, suggestion and weighing cards, which need
        // to be seen right away (the user may be standing on the scale).
        if (muscles.hasWorkouts) {
            item(key = "training") { TrainingTodayCard(onOpenTraining = onOpenTraining, onOpen = onOpenSubPage) }
            music?.let { suggestions -> item(key = "music") { TodayMusicCard(suggestions) } }
            item(key = "muscles") {
                WeekMusclesCard(muscles, female = state.profile?.sex == Sex.FEMALE, onOpen = onOpenMuscles)
            }
        }
        // Only once the user logs food or set a goal: Hoy stays as it was for everyone else.
        food?.let { f -> item(key = "food") { FoodTodayCard(f, onOpen = onOpenFood) } }
        waterDate?.let { d -> item(key = "water") { WaterTodayCard(d, onOpen = onOpenFood) } }
        item(key = "weight") { WeightCard(entries, clock.value, onOpen = { onOpenMetric(Metric.WEIGHT) }, onAddWeight = onAddWeight) }
        if (entries.isNotEmpty()) {
            val latest = latestComposition
            item(key = "composition-title") {
                Column {
                    SectionTitle(stringResource(R.string.body_composition))
                    if (latest != null && latest != entries.last()) {
                        Text(
                            stringResource(R.string.today_last_composition, Fmt.relative(latest.measurement.timestamp, clock.value)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
            if (latest == null) {
                item(key = "composition-empty") {
                    // "Keine Körperzusammensetzung: …" at a large font: hyphenated rather than split.
                    HyphenatedWhereNeededText(
                        stringResource(R.string.body_no_composition_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else {
                HIGHLIGHTS.chunked(2).forEachIndexed { index, row ->
                    item(key = "composition-$index") {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { metric ->
                                HighlightTile(metric, latest, onClick = { onOpenMetric(metric) }, modifier = Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }
            }
        }
        item(key = "disclaimer") {
            Text(
                stringResource(R.string.common_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * The greeting [text] with the user's [name] in it, the space between the name and a Chinese or
 * Japanese neighbour (the honorific in "こんにちは、QA さん") made a no-break space, so the name and
 * its honorific never go to different lines. Spaces next to text in other scripts ("Hallo, QA") stay.
 * Only when the name and what it is joined to [fitsOneLine] (measured in the greeting's style and
 * width): a long name ("Christopher さん" at a large font on a narrow phone) keeps its normal space,
 * so the name itself is never split to stay with its honorific.
 */
internal fun greetingKeepingName(text: String, name: String, fitsOneLine: (String) -> Boolean): String {
    val at = text.indexOf(name)
    if (name.isEmpty() || at < 0) return text
    val end = at + name.length
    val joinAfter = end + 1 < text.length && text[end] == ' ' && isUnspaced(text, end + 1)
    val joinBefore = at >= 2 && text[at - 1] == ' ' && isUnspaced(text, at - 2)
    if (!joinAfter && !joinBefore) return text
    var from = at
    if (joinBefore) {
        from = at - 1
        while (from > 0 && isUnspaced(text, from - 1)) from--
    }
    var to = end
    if (joinAfter) {
        to = end + 1
        while (to < text.length && isUnspaced(text, to)) to++
    }
    val chars = text.toCharArray()
    if (joinAfter) chars[end] = NO_BREAK_SPACE
    if (joinBefore) chars[at - 1] = NO_BREAK_SPACE
    val joined = String(chars)
    return if (fitsOneLine(joined.substring(from, to))) joined else text
}

private fun isUnspaced(text: String, index: Int): Boolean = writtenWithoutSpaces(text.substring(index, index + 1))

private const val NO_BREAK_SPACE = ' '

/** The time now, moved on every 30 seconds while Hoy is shown. */
@Composable
private fun rememberClock(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        delay(30_000)
        value = System.currentTimeMillis()
    }
}

@Composable
private fun HeroCard(
    name: String?,
    health: HealthUiState,
    dashboard: HealthDashboard?,
    onConnect: () -> Unit,
    onInstall: () -> Unit,
    onOpenActivity: () -> Unit,
) {
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                val style = LocalTextStyle.current.merge(MaterialTheme.typography.headlineSmall)
                val measurer = rememberTextMeasurer()
                BoxWithConstraints {
                    val max = constraints.maxWidth
                    val greeting = name?.let { n ->
                        val text = stringResource(R.string.today_greeting_name, n)
                        remember(text, n, style, max, measurer) {
                            greetingKeepingName(text, n) { part -> measurer.oneLineWidth(part, style) <= max }
                        }
                    } ?: stringResource(R.string.today_greeting)
                    Text(
                        greeting,
                        style = style,
                        color = onContainer,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                Text(Fmt.longDate(LocalDate.now()), style = MaterialTheme.typography.bodyMedium, color = onContainer)
            }
            val connected = health.availability == HcAvailability.AVAILABLE && health.canRead
            when {
                connected -> Rings(dashboard, onOpenActivity)
                health.availability == HcAvailability.AVAILABLE -> HeroCallToAction(
                    text = stringResource(R.string.today_hc_connect_text),
                    action = stringResource(R.string.action_connect_health_connect),
                    onClick = onConnect,
                )
                health.availability == HcAvailability.NOT_INSTALLED || health.availability == HcAvailability.UPDATE_REQUIRED ->
                    HeroCallToAction(
                        text = stringResource(R.string.today_hc_install_text),
                        action = stringResource(
                            if (health.availability == HcAvailability.NOT_INSTALLED) R.string.action_install_health_connect else R.string.action_update_health_connect,
                        ),
                        onClick = onInstall,
                    )
                else -> Unit
            }
        }
    }
}

@Composable
private fun HeroCallToAction(text: String, action: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Button(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

@Composable
private fun Rings(d: HealthDashboard?, onOpenActivity: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val track = scheme.onPrimaryContainer.copy(alpha = 0.14f)
    val steps = d?.todaySummary?.steps
    val sleep = d?.lastNight?.asleepMinutes
    val resting = d?.todaySummary?.restingHr ?: d?.restingTrend?.current?.average?.let { Math.round(it).toInt() }
    val labels = listOf(stringResource(R.string.today_steps), stringResource(R.string.today_sleep), stringResource(R.string.today_resting_hr))
    val captions = listOf(
        stringResource(R.string.today_goal_of, HealthFormat.count(HealthViewModel.STEPS_GOAL)),
        stringResource(R.string.today_sleep_goal),
        stringResource(R.string.unit_bpm),
    )
    val base = LocalTextStyle.current
    val labelStyle = base.merge(MaterialTheme.typography.labelLarge)
    val captionStyle = base.merge(MaterialTheme.typography.labelSmall)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val max = constraints.maxWidth
        // How the three rings share the card ([ringLayout]): each with its label and caption on one line
        // while they fit at their natural widths; else three equal columns, the texts wrapped between
        // words (at 360 dp and 1.0 a long label such as "Пульс в покое"); else, a large font or a narrow
        // phone, wrapped 2 + 1, centred and RING_GAP apart, each text at most half the card wide. A ring
        // is always at its full size, so its value is never cut.
        val layout = remember(labels, captions, max, measurer, density) {
            with(density) {
                val ring = RING_SIZE.roundToPx()
                val natural = labels.indices.map { i ->
                    maxOf(ring, measurer.oneLineWidth(labels[i], labelStyle), measurer.oneLineWidth(captions[i], captionStyle))
                }
                val third = max / labels.size
                val fitsAtThird = labels.indices.map { i ->
                    measurer.fitsWholeWords(labels[i], labelStyle, third, aloneWidth = max) &&
                        measurer.fitsWholeWords(captions[i], captionStyle, third, aloneWidth = max)
                }
                when (ringLayout(max, ring, natural, fitsAtThird)) {
                    RingLayout.NATURAL -> null
                    RingLayout.THIRDS -> RingColumns(List(labels.size) { third.toDp() }, wrap = false)
                    RingLayout.WRAP -> {
                        val half = (max - RING_GAP.roundToPx()) / 2
                        RingColumns(
                            labels.indices.map { i ->
                                val unspaced = writtenWithoutSpaces(labels[i]) || writtenWithoutSpaces(captions[i])
                                wrappedRingColumnWidth(natural[i], ring, half, max, unspaced).toDp()
                            },
                            wrap = true,
                        )
                    }
                }
            }
        }
        val widths = layout?.widths
        val rings = @Composable {
            RingColumn(labels[0], captions[0], labelStyle, captionStyle, widths?.get(0)) {
                ProgressRing(
                    progress = steps?.let { it.toFloat() / HealthViewModel.STEPS_GOAL },
                    value = steps?.let { HealthFormat.count(it) } ?: "—",
                    unit = "",
                    color = scheme.primary,
                    trackColor = track,
                    description = steps?.let {
                        stringResource(R.string.today_steps_desc, HealthFormat.count(it), HealthFormat.count(HealthViewModel.STEPS_GOAL))
                    } ?: stringResource(R.string.today_steps_desc_none),
                )
            }
            RingColumn(labels[1], captions[1], labelStyle, captionStyle, widths?.get(1)) {
                ProgressRing(
                    progress = sleep?.let { it.toFloat() / SLEEP_GOAL_MINUTES },
                    value = sleep?.let { HealthFormat.hoursMinutes(it) } ?: "—",
                    unit = if (sleep != null) stringResource(R.string.unit_hours_short) else "",
                    color = scheme.tertiary,
                    trackColor = track,
                    description = sleep?.let { stringResource(R.string.today_sleep_desc, HealthFormat.minutes(it)) }
                        ?: stringResource(R.string.today_sleep_desc_none),
                )
            }
            RingColumn(labels[2], captions[2], labelStyle, captionStyle, widths?.get(2)) {
                // Scale: a full ring is 100 bpm, the upper end of the normal resting range.
                ProgressRing(
                    progress = resting?.let { it / 100f },
                    value = resting?.let { Fmt.count(it.toLong()) } ?: "—",
                    unit = "",
                    color = scheme.secondary,
                    trackColor = track,
                    description = resting?.let { pluralStringResource(R.plurals.today_resting_hr_desc, it, it) }
                        ?: stringResource(R.string.today_resting_hr_desc_none),
                )
            }
        }
        if (layout == null || !layout.wrap) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { rings() }
        } else {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RING_GAP, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { rings() }
        }
    }
    if (d != null && !d.hasData) {
        Text(
            stringResource(R.string.today_hc_no_data),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onPrimaryContainer,
        )
    }
    FilledTonalButton(
        onClick = onOpenActivity,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = scheme.surfaceContainerLowest,
            contentColor = scheme.primary,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text(stringResource(R.string.today_view_activity)) }
}

/** The rings' column widths when they do not keep their natural ones, in one row or [wrap]ped. */
private data class RingColumns(val widths: List<Dp>, val wrap: Boolean)

/**
 * A ring's column width when the rings wrap: its [natural] width (ring or one-line text), at most
 * [half] the card so two share a line, at least the [ring]. A label or caption written without
 * spaces ([unspaced]: Chinese, Japanese) that fits one line in the whole row ([max]) keeps its
 * natural width instead (that ring takes a line of its own): "安静時心拍数" is not cut into
 * "安静時心拍" / "数" to share a line.
 */
internal fun wrappedRingColumnWidth(natural: Int, ring: Int, half: Int, max: Int, unspaced: Boolean): Int =
    if (unspaced && natural <= max) maxOf(ring, natural) else maxOf(ring, minOf(natural, half))

/** How Hoy's three activity rings share the card. */
internal enum class RingLayout { NATURAL, THIRDS, WRAP }

/**
 * The rings' layout in a card [max] px wide: at their [natural] widths (the ring or its one-line
 * label or caption, whichever is widest) while those fit; else in three equal columns, if a third is
 * at least the [ring]'s size and every ring's label and caption keeps its words whole there
 * ([fitsAtThird]); else wrapped onto two lines.
 */
internal fun ringLayout(max: Int, ring: Int, natural: List<Int>, fitsAtThird: List<Boolean>): RingLayout = when {
    natural.sum() <= max + RING_ROW_TOLERANCE_PX -> RingLayout.NATURAL
    max / natural.size >= ring - RING_THIRD_TOLERANCE_PX && fitsAtThird.all { it } -> RingLayout.THIRDS
    else -> RingLayout.WRAP
}

// Margins and paddings are rounded to whole px one by one: at 360 dp and a fractional density the card
// can be a px or two short of three rings (945 px at 2.625: 755 px for 3 x 252). The row then squeezes
// the last ring by that px, as it always did, instead of wrapping.
private const val RING_ROW_TOLERANCE_PX = 2
private const val RING_THIRD_TOLERANCE_PX = 1

/**
 * One ring with its label and caption. [width] null: as wide as its content, the texts on one line
 * (they fit: [Rings] measured them). Otherwise at most [width], the texts wrapped between words and,
 * for a word too wide even so, a little smaller ([WholeWordsAutoSize]).
 */
@Composable
private fun RingColumn(label: String, caption: String, labelStyle: TextStyle, captionStyle: TextStyle, width: Dp?, ring: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(
        if (width != null) Modifier.width(width) else Modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ring()
        if (width == null) {
            Text(label, style = labelStyle, color = color, textAlign = TextAlign.Center)
            Text(caption, style = captionStyle, color = color)
        } else {
            BasicText(
                label,
                style = labelStyle.copy(color = color, textAlign = TextAlign.Center),
                autoSize = WholeWordsAutoSize(min = TILE_LABEL_MIN, max = labelStyle.fontSize),
            )
            BasicText(
                caption,
                style = captionStyle.copy(color = color, textAlign = TextAlign.Center),
                autoSize = WholeWordsAutoSize(min = RING_CAPTION_MIN, max = captionStyle.fontSize),
            )
        }
    }
}

@Composable
private fun StatusChips(
    status: TodayStatus,
    onOpenAccount: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenBand: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val scale = when (status.scanStatus) {
            is ScanStatus.Scanning -> R.string.chip_scale_listening
            ScanStatus.Starting -> R.string.chip_scale_starting
            ScanStatus.MissingPermission -> R.string.chip_scale_permission
            ScanStatus.BluetoothOff -> R.string.chip_bluetooth_off
            ScanStatus.NoBluetoothLe -> R.string.chip_no_ble
            ScanStatus.Stopped -> R.string.chip_scale_paused
            is ScanStatus.Failed -> R.string.chip_scale_error
        }
        StatusAssistChip(stringResource(scale), AppIcons.Bluetooth, onOpenDevices)
        if (status.user != null) {
            val cloud = status.cloud
            val text = when {
                cloud.conflict != null || cloud.deletionPending -> stringResource(R.string.chip_cloud_paused)
                cloud.syncing || cloud.deleting -> stringResource(R.string.chip_cloud_syncing)
                cloud.error != null -> stringResource(R.string.chip_cloud_error)
                cloud.pendingUpload -> stringResource(R.string.chip_cloud_pending)
                cloud.lastSyncAt != null -> stringResource(R.string.chip_cloud_synced, Fmt.relative(cloud.lastSyncAt))
                else -> stringResource(R.string.chip_cloud_connected)
            }
            StatusAssistChip(text, AppIcons.Cloud, onOpenAccount)
        }
        status.wearable?.let { StatusAssistChip(stringResource(R.string.chip_wearable, it.device.name, wearableStatus(it)), AppIcons.Watch, onOpenBand) }
    }
}

@Composable
private fun StatusAssistChip(text: String, icon: ImageVector, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        // One line ending in "…" when the chip is wider than the page; TalkBack still reads all of it.
        label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
    )
}

@Composable
private fun WeightCard(entries: List<Entry>, now: Long, onOpen: () -> Unit, onAddWeight: () -> Unit) {
    val latest = entries.lastOrNull()
    if (latest == null) {
        AppCard {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.body_no_measurements_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.today_no_measurements_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(onClick = onAddWeight, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_add_manual_weight))
                }
            }
        }
        return
    }
    val m = latest.measurement
    val points = remember(entries) { entries.map { TimePoint(it.measurement.timestamp, it.measurement.weightKg) } }
    val weekly = remember(points) { Trends.weeklyTrend(Trends.movingAverage(points)) }
    val recent = remember(points, now) { points.filter { it.t >= now - SPARKLINE_DAYS * Trends.DAY_MS }.map { it.v } }
    val base = LocalTextStyle.current
    val labelStyle = base.merge(MaterialTheme.typography.labelLarge)
    val numberStyle = base.merge(MaterialTheme.typography.displaySmall.merge(TabularNumbers))
    val unitStyle = base.merge(MaterialTheme.typography.titleMedium)
    val trendStyle = base.merge(MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    val timeStyle = base.merge(MaterialTheme.typography.bodySmall)
    val captionStyle = base.merge(MaterialTheme.typography.labelSmall)
    val label = stringResource(R.string.metric_weight)
    val number = Fmt.bodyWeightNumber(m.weightKg)
    val unit = Fmt.bodyWeightUnit()
    val (icon, trend) = when {
        weekly == null -> AppIcons.TrendFlat to stringResource(R.string.today_weekly_change_none)
        abs(weekly) < 0.1 -> AppIcons.TrendFlat to
            stringResource(R.string.today_weekly_stable, Fmt.bodyWeightChange(weekly, 2))
        else -> (if (weekly > 0) AppIcons.TrendUp else AppIcons.TrendDown) to
            stringResource(R.string.today_weekly_change, Fmt.bodyWeightChange(weekly, 2))
    }
    val time = Fmt.relative(m.timestamp, now)
    val caption = pluralStringResource(R.plurals.common_days, SPARKLINE_DAYS, SPARKLINE_DAYS)
    val details = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = labelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val spokenWeight = Fmt.bodyWeightSpoken(m.weightKg)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.clearAndSetSemantics { contentDescription = spokenWeight }) {
                Text(number, style = numberStyle)
                Spacer(Modifier.width(WEIGHT_UNIT_GAP))
                Text(unit, style = unitStyle, modifier = Modifier.padding(bottom = 6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(TREND_ICON), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(TREND_GAP))
                Text(trend, style = trendStyle)
            }
            Text(time, style = timeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val sparkline = @Composable { alignment: Alignment.Horizontal ->
        Column(horizontalAlignment = alignment) {
            Sparkline(recent, MaterialTheme.colorScheme.primary, Modifier.width(SPARKLINE_WIDTH).height(56.dp))
            Text(caption, style = captionStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    AppCard(onClick = onOpen, onClickLabel = stringResource(R.string.today_view_weight_trend)) {
        val padding = Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp)
        if (recent.size < 2) {
            Row(padding, verticalAlignment = Alignment.CenterVertically) { details(Modifier.weight(1f)) }
        } else {
            // The 30-day line beside the weight while every text there keeps whole words, else under it.
            BoxWithConstraints(padding) {
                val max = constraints.maxWidth
                // Measured with every digit as "0": a new weight or the clock never flips the layout by its figures alone.
                val numberShape = digitTemplate(number)
                val trendShape = digitTemplate(trend)
                val timeShape = digitTemplate(time)
                val beside = remember(label, numberShape, unit, trendShape, timeShape, caption, max, measurer, density) {
                    with(density) {
                        val sparkWidth = maxOf(SPARKLINE_WIDTH.roundToPx(), measurer.oneLineWidth(caption, captionStyle))
                        fitsBeside(sparkWidth, SPARKLINE_GAP.roundToPx(), max) { room ->
                            val trendIcon = (TREND_ICON + TREND_GAP).roundToPx()
                            measurer.fitsWholeWords(label, labelStyle, room, aloneWidth = max) &&
                                measurer.oneLineWidth(numberShape, numberStyle) + WEIGHT_UNIT_GAP.roundToPx() + measurer.oneLineWidth(unit, unitStyle) <= room &&
                                measurer.fitsWholeWords(trendShape, trendStyle, room - trendIcon, aloneWidth = max - trendIcon) &&
                                measurer.fitsWholeWords(timeShape, timeStyle, room, aloneWidth = max)
                        }
                    }
                }
                if (beside) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        details(Modifier.weight(1f))
                        Spacer(Modifier.width(SPARKLINE_GAP))
                        sparkline(Alignment.End)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        details(Modifier)
                        sparkline(Alignment.Start)
                    }
                }
            }
        }
        // Straight to the dialog: no trip through Progreso → Cuerpo.
        FilledTonalButton(
            onClick = onAddWeight,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp).heightIn(min = 48.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_add_manual_weight))
        }
    }
}

@Composable
private fun HighlightTile(metric: Metric, latest: Entry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = latest.composition
    val value = metric.extract(c)
    AppCard(modifier, onClick = onClick, onClickLabel = stringResource(R.string.common_view_trend)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Long names ("Viszeralfett", "Висцеральный жир") and large text take two lines, broken between
            // words: a word too long for the tile shrinks a little instead of being split.
            val labelStyle = MaterialTheme.typography.labelLarge
            BasicText(
                metric.label(),
                style = labelStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = WholeWordsAutoSize(min = TILE_LABEL_MIN, max = labelStyle.fontSize),
            )
            Text(
                value?.let { Fmt.metric(metric, it) } ?: "—",
                style = MaterialTheme.typography.titleLarge.merge(TabularNumbers),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (value != null) metric.classify(c)?.let { StatusChip(it) }
        }
    }
}


