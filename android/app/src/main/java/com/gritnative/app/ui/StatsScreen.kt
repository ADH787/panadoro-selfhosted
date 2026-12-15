package com.gritnative.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.gritnative.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.gritnative.app.data.BestDay
import com.gritnative.app.data.DayTagFocus
import com.gritnative.app.data.HeatCell
import com.gritnative.app.data.HabitStat
import com.gritnative.app.data.Store
import com.gritnative.app.data.Tag
import com.gritnative.app.data.TagSegment
import com.gritnative.app.data.TagStat
import com.gritnative.app.data.activeTags
import com.gritnative.app.data.bestFocusDay
import com.gritnative.app.data.breakRatio
import com.gritnative.app.data.dailyFocusSeries
import com.gritnative.app.data.dailyTagFocusSeries
import com.gritnative.app.data.dateKey
import com.gritnative.app.data.focusHeatmapWeeks
import com.gritnative.app.data.habitHeatmapWeeks
import com.gritnative.app.data.focusMinutesInRange
import com.gritnative.app.data.focusStreak
import com.gritnative.app.data.formatMinutesShort
import com.gritnative.app.data.habitStats
import com.gritnative.app.data.relativeDay
import com.gritnative.app.data.sessionsInRange
import com.gritnative.app.data.tagFocusSeries
import com.gritnative.app.data.tagGoalProgress
import com.gritnative.app.data.tagPercent
import com.gritnative.app.data.tagStats
import com.gritnative.app.data.tagStreak
import com.gritnative.app.data.tagTodayMinutes
import com.gritnative.app.data.timeOfDayStats
import com.gritnative.app.data.TimeOfDayStat
import com.gritnative.app.data.allTimeDays
import com.gritnative.app.data.STATS_SECTION_IDS
import com.gritnative.app.ui.components.CardHeader
import com.gritnative.app.ui.components.DonutSlice
import com.gritnative.app.ui.components.Flame
import com.gritnative.app.ui.components.FocusDonut
import com.gritnative.app.ui.components.FocusHeatmap
import com.gritnative.app.ui.components.FormChip
import com.gritnative.app.ui.components.GritPanel
import com.gritnative.app.ui.components.ProgressLine
import com.gritnative.app.ui.components.SegmentOption
import com.gritnative.app.ui.components.SegmentedSelector
import com.gritnative.app.ui.components.ShapeBadge
import com.gritnative.app.ui.components.StaggeredEntry
import com.gritnative.app.ui.components.ZoomableRhythmChart
import com.gritnative.app.ui.theme.Grit
import com.gritnative.app.ui.theme.LocalPanadoro
import com.gritnative.app.ui.theme.Symbol
import com.gritnative.app.ui.theme.panadoroDropShadow
import com.gritnative.app.ui.theme.panadoroShape
import com.gritnative.app.ui.theme.lerpColor
import com.gritnative.app.ui.theme.tagColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The "All time" choice in the stats range selector. */
private const val RANGE_ALL_TIME = -1

private data class TagCardSnapshot(
    val percent: Float,
    val streak: Int,
    val todayMinutes: Int,
    val goalProgress: Float
)

/**
 * Every expensive stats aggregate is computed once per store/range change,
 * never again on drag frames or range-selector recompositions.
 */
private data class StatsSnapshot(
    val rangeDays: Int,
    val focusMinutes: Int,
    val sessionCount: Int,
    val averageMinutes: Int,
    val bestDay: BestDay,
    val breakMinutes: Int,
    val dayStreak: Int,
    val tags: List<TagStat>,
    val habits: List<HabitStat>,
    val dayParts: List<TimeOfDayStat>,
    val tagSeries: List<DayTagFocus>,
    val breakSeries: List<DayTagFocus>,
    val tagChartDays: Int,
    val dayPartMax: Long,
    val heatCells: List<HeatCell>,
    val tagCardInfo: Map<String, TagCardSnapshot>
)

/**
 * Stats mirrors the desktop report: a rhythm chart, the split between tags, the
 * hours you actually sit down, twelve weeks of heat, then a page per tag. The
 * range selector is shared by every card so the numbers always agree.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    store: Store,
    weekStartMonday: Boolean,
    sectionOrder: List<String> = emptyList(),
    onSectionOrderChange: (List<String>) -> Unit = {},
    tagOrder: List<String> = emptyList(),
    onTagOrderChange: (List<String>) -> Unit = {}
) {
    // The selector works on ids: 1 day, 7, 30 or -1 for everything recorded.
    var rangeId by rememberSaveable { mutableStateOf(7) }
    var chartMode by rememberSaveable { mutableStateOf("tags") }
    var rhythmTagId by rememberSaveable { mutableStateOf("") }
    val statsSectionOrder = remember(sectionOrder) {
        sectionOrder.filter { it in STATS_SECTION_IDS }.distinct()
            .let { picked -> picked + STATS_SECTION_IDS.filterNot { it in picked } }
    }

    val allTimeDays = remember(store) { store.allTimeDays() }
    val rangeDays = when (rangeId) {
        RANGE_ALL_TIME -> allTimeDays
        else -> rangeId
    }
    val rangeLabel = when (rangeId) {
        1 -> "today"
        7 -> "this week"
        30 -> "this month"
        RANGE_ALL_TIME -> "all time"
        else -> "$rangeId days"
    }
    val activeTags = store.activeTags
    val snapshot = remember(store, rangeDays, weekStartMonday) {
        val dayParts = store.timeOfDayStats(rangeDays)
        val focusSeries = store.dailyFocusSeries(rangeDays)
        val tagCardInfo = store.activeTags.associate { tag ->
            tag.id to TagCardSnapshot(
                percent = store.tagPercent(tag.id, rangeDays),
                streak = store.tagStreak(tag.id),
                todayMinutes = store.tagTodayMinutes(tag.id),
                goalProgress = store.tagGoalProgress(tag).coerceAtLeast(0f)
            )
        }
        StatsSnapshot(
            rangeDays = rangeDays,
            focusMinutes = store.focusMinutesInRange(rangeDays),
            sessionCount = store.sessionsInRange(rangeDays, "focus").size,
            averageMinutes = (store.focusMinutesInRange(rangeDays).toFloat() / rangeDays.coerceAtLeast(1)).roundToInt(),
            bestDay = store.bestFocusDay(rangeDays),
            breakMinutes = (store.breakRatio(rangeDays).second / 60.0).roundToInt(),
            dayStreak = store.focusStreak(),
            tags = store.tagStats(rangeDays),
            habits = store.habitStats(rangeDays, dateKey(), weekStartMonday),
            dayParts = dayParts,
            tagSeries = store.dailyTagFocusSeries(rangeDays),
            breakSeries = focusSeries.map { day ->
                DayTagFocus(
                    date = day.date,
                    label = day.label,
                    total = day.breaks,
                    segments = if (day.breaks > 0) {
                        listOf(TagSegment("__breaks", null, day.breaks))
                    } else {
                        emptyList()
                    }
                )
            },
            tagChartDays = rangeDays.coerceIn(1, 730),
            dayPartMax = (dayParts.maxOfOrNull { it.seconds } ?: 0L).coerceAtLeast(1L),
            heatCells = store.focusHeatmapWeeks(12, monday = weekStartMonday),
            tagCardInfo = tagCardInfo
        )
    }
    val focusMinutes = snapshot.focusMinutes
    val sessionCount = snapshot.sessionCount
    val averageMinutes = snapshot.averageMinutes
    val bestDay = snapshot.bestDay
    val breakMinutes = snapshot.breakMinutes
    val dayStreak = snapshot.dayStreak
    val tags = snapshot.tags
    val habits = snapshot.habits
    val dayParts = snapshot.dayParts
    val tagSeries = snapshot.tagSeries
    val breakSeries = snapshot.breakSeries
    val tagChartDays = snapshot.tagChartDays
    val dayPartMax = snapshot.dayPartMax
    val heatCells = snapshot.heatCells
    val tagCardInfo = snapshot.tagCardInfo
    val focusSlices = tags
        .filter { it.seconds > 0 }
        .map { stat ->
            DonutSlice(
                name = stat.name,
                value = stat.seconds,
                color = tagColors(stat.tag).accent
            )
        }

    val listState = rememberLazyListState()
    val blockBounds = remember { mutableStateMapOf<String, Rect>() }
    val sectionHeights = remember { mutableMapOf<String, Float>() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val settleAnim = remember { Animatable(0f) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var settlingId by remember { mutableStateOf<String?>(null) }
    // Live reorder preview: the dragged card follows the finger while the
    // other cards glide to their new slots. The committed order changes on drop.
    var previewOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var dragOverlayTop by remember { mutableFloatStateOf(0f) }
    var slotTopBias by remember { mutableFloatStateOf(0f) }
    val visibleOrder = statsSectionOrder.filter { it != "heat" || rangeId != 1 }
    val shownOrder = if (draggingId != null || settlingId != null) previewOrder else statsSectionOrder
    val density = LocalDensity.current
    val topInset = LocalTopBarInset.current
    val handleGrabOffset = with(density) { 12.dp.toPx() }
    val sectionSpacing = with(density) { 4.dp.toPx() }

    // ── Tag card drag state (inside "Consistency by tag") ───────────────
    val tagSettleAnim = remember { Animatable(0f) }
    var tagDraggingId by remember { mutableStateOf<String?>(null) }
    var tagSettlingId by remember { mutableStateOf<String?>(null) }
    var tagPreviewOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var tagDragWindowTop by remember { mutableFloatStateOf(0f) }
    var tagHeights by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var tagListWindowTop by remember { mutableFloatStateOf(0f) }
    val tagCardBounds = remember { mutableStateMapOf<String, Rect>() }
    val allTagIds = remember(activeTags) { activeTags.map { it.id } }
    val baseTagOrder = remember(tagOrder, allTagIds) {
        val picked = tagOrder.filter { it in allTagIds }.distinct()
        picked + allTagIds.filterNot { it in picked }
    }
    val shownTagOrder = if (tagDraggingId != null || tagSettlingId != null) tagPreviewOrder else baseTagOrder
    val orderedTagsById = remember(activeTags) { activeTags.associateBy { it.id } }

    fun sectionLayoutRawTop(id: String): Float? {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return null
        return (item.offset - info.viewportStartOffset).toFloat()
    }

    /** Slot window-Y for every section in [order], bridging unseen items. */
    fun sectionSlotTops(order: List<String>): Map<String, Float> {
        val info = listState.layoutInfo
        val actual = HashMap<String, Float>()
        for (item in info.visibleItemsInfo) {
            val key = item.key as? String ?: continue
            if (key in STATS_SECTION_IDS) {
                actual[key] = (item.offset - info.viewportStartOffset).toFloat() + slotTopBias
                sectionHeights[key] = item.size.toFloat()
            }
        }
        val tops = HashMap<String, Float>(order.size)
        val anchor = order.indexOfFirst { it in actual }
        if (anchor < 0) {
            var top = blockBounds[order.firstOrNull()]?.top ?: 0f
            for (id in order) {
                tops[id] = top
                top += (sectionHeights[id] ?: 260f) + sectionSpacing
            }
            return tops
        }
        for (i in anchor until order.size) {
            val id = order[i]
            val estimate = if (i == anchor) 0f else {
                val prev = order[i - 1]
                (tops[prev] ?: 0f) + (sectionHeights[prev] ?: 260f) + sectionSpacing
            }
            tops[id] = actual[id] ?: estimate
        }
        for (i in anchor - 1 downTo 0) {
            val next = order[i + 1]
            val id = order[i]
            tops[id] = actual[id] ?: ((tops[next] ?: 0f) - sectionSpacing - (sectionHeights[id] ?: 260f))
        }
        return tops
    }

    fun currentTranslation(section: String): Float = when (section) {
        draggingId -> dragOverlayTop - ((sectionLayoutRawTop(section) ?: 0f) + slotTopBias)
        settlingId -> settleAnim.value
        else -> 0f
    }

    fun refreshPreview() {
        val id = draggingId ?: return
        val order = previewOrder
        val from = order.indexOf(id)
        if (from < 0) return
        val tops = sectionSlotTops(order)
        val centerY = dragOverlayTop + (sectionHeights[id] ?: 0f) / 2f
        var target = 0
        for (item in order) {
            if (item == id) continue
            val top = tops[item] ?: continue
            val height = sectionHeights[item] ?: 0f
            if (centerY > top + height / 2f) target++
        }
        target = target.coerceIn(0, (order.size - 1).coerceAtLeast(0))
        if (target != from) {
            val next = order.toMutableList()
            next.removeAt(from)
            next.add(target, id)
            previewOrder = next
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun startDrag(id: String) {
        if (draggingId != null || tagDraggingId != null) return
        settlingId = null
        for ((key, bounds) in blockBounds) sectionHeights[key] = bounds.height
        val windowTop = blockBounds[id]?.top ?: 0f
        val raw = sectionLayoutRawTop(id)
        slotTopBias = if (raw != null) windowTop - raw else 0f
        dragOverlayTop = windowTop
        previewOrder = visibleOrder
        draggingId = id
    }

    fun updateDrag(delta: Float) {
        if (draggingId == null) return
        dragOverlayTop += delta
        refreshPreview()
    }

    fun settle(id: String, from: Float) {
        scope.launch {
            settleAnim.snapTo(from)
            settleAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f)
            )
            if (settlingId == id) settlingId = null
        }
    }

    fun finishDrag(commit: Boolean) {
        val id = draggingId ?: return
        val oldOrder = visibleOrder
        val nextOrder = previewOrder
        val from = currentTranslation(id)
        draggingId = null
        if (commit) {
            if (nextOrder != oldOrder) {
                val merged = statsSectionOrder.toMutableList()
                val slots = statsSectionOrder.indices.filter { statsSectionOrder[it] in oldOrder }
                slots.zip(nextOrder).forEach { (slot, value) -> merged[slot] = value }
                onSectionOrderChange(merged)
            }
            settlingId = id
            settle(id, from)
        } else {
            previewOrder = oldOrder
            settlingId = null
            scope.launch { settleAnim.snapTo(0f) }
        }
    }

    LaunchedEffect(draggingId) {
        val id = draggingId ?: return@LaunchedEffect
        val edge = with(density) { 86.dp.toPx() }
        val bottomGuard = with(density) { 168.dp.toPx() }
        val maxStep = with(density) { 15.dp.toPx() }
        val topGuard = with(density) { topInset.toPx() } + edge / 2f
        while (true) {
            if (draggingId != id) break
            val grabY = dragOverlayTop + handleGrabOffset
            val viewport = listState.layoutInfo.viewportSize.height.toFloat()
            if (viewport > 0f) {
                val raw = when {
                    grabY < topGuard -> -(topGuard - grabY) * 0.22f
                    grabY > viewport - bottomGuard -> (grabY - (viewport - bottomGuard)) * 0.22f
                    else -> 0f
                }
                val step = raw.coerceIn(-maxStep, maxStep)
                if (step != 0f) {
                    val consumed = listState.scrollBy(step)
                    if (consumed != 0f) refreshPreview()
                }
            }
            withFrameMillis { }
        }
    }

    fun tagSlotWindowTop(id: String, order: List<String>): Float {
        var top = tagListWindowTop
        for (item in order) {
            if (item == id) return top
            top += (tagHeights[item] ?: 0f) + sectionSpacing
        }
        return top
    }

    fun currentTagTranslation(tagId: String): Float = when (tagId) {
        tagDraggingId -> tagDragWindowTop - tagSlotWindowTop(tagId, tagPreviewOrder)
        tagSettlingId -> tagSettleAnim.value
        else -> 0f
    }

    fun refreshTagPreview() {
        val id = tagDraggingId ?: return
        val order = tagPreviewOrder
        val from = order.indexOf(id)
        if (from < 0) return
        val centerY = tagDragWindowTop + (tagHeights[id] ?: 0f) / 2f
        var top = tagListWindowTop
        var target = 0
        for (item in order) {
            val height = tagHeights[item] ?: 0f
            if (item != id && centerY > top + height / 2f) target++
            top += height + sectionSpacing
        }
        target = target.coerceIn(0, (order.size - 1).coerceAtLeast(0))
        if (target != from) {
            val next = order.toMutableList()
            next.removeAt(from)
            next.add(target, id)
            tagPreviewOrder = next
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun startTagDrag(id: String) {
        if (tagDraggingId != null || draggingId != null) return
        tagSettlingId = null
        val order = baseTagOrder
        tagHeights = order.associateWith { tagCardBounds[it]?.height ?: 0f }
        tagPreviewOrder = order
        tagDragWindowTop = tagCardBounds[id]?.top ?: tagListWindowTop
        tagDraggingId = id
    }

    fun updateTagDrag(delta: Float) {
        if (tagDraggingId == null) return
        tagDragWindowTop += delta
        refreshTagPreview()
    }

    fun settleTag(id: String, from: Float) {
        scope.launch {
            tagSettleAnim.snapTo(from)
            tagSettleAnim.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 460f))
            if (tagSettlingId == id) tagSettlingId = null
        }
    }

    fun finishTagDrag(commit: Boolean) {
        val id = tagDraggingId ?: return
        val oldOrder = baseTagOrder
        val nextOrder = tagPreviewOrder
        val visualTop = tagDragWindowTop
        val previewTop = tagSlotWindowTop(id, nextOrder)
        tagDraggingId = null
        if (commit) {
            if (nextOrder != oldOrder) onTagOrderChange(nextOrder)
            tagSettlingId = id
            settleTag(id, visualTop - previewTop)
        } else {
            val oldTop = tagSlotWindowTop(id, oldOrder)
            tagPreviewOrder = oldOrder
            tagSettlingId = id
            settleTag(id, visualTop - oldTop)
        }
    }

    LaunchedEffect(tagDraggingId) {
        val id = tagDraggingId ?: return@LaunchedEffect
        val edge = with(density) { 86.dp.toPx() }
        val bottomGuard = with(density) { 168.dp.toPx() }
        val maxStep = with(density) { 15.dp.toPx() }
        val topGuard = with(density) { topInset.toPx() } + edge / 2f
        while (true) {
            if (tagDraggingId != id) break
            val grabY = tagDragWindowTop + handleGrabOffset
            val viewport = listState.layoutInfo.viewportSize.height.toFloat()
            if (viewport > 0f) {
                val raw = when {
                    grabY < topGuard -> -(topGuard - grabY) * 0.22f
                    grabY > viewport - bottomGuard -> (grabY - (viewport - bottomGuard)) * 0.22f
                    else -> 0f
                }
                val step = raw.coerceIn(-maxStep, maxStep)
                if (step != 0f) {
                    val consumed = listState.scrollBy(step)
                    if (consumed != 0f) refreshTagPreview()
                }
            }
            withFrameMillis { }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item(key = "selector") {
                SegmentedSelector(
                    options = listOf(
                        SegmentOption(1, "Daily"),
                        SegmentOption(7, "Week"),
                        SegmentOption(30, "Month"),
                        SegmentOption(RANGE_ALL_TIME, "All time")
                    ),
                    selected = rangeId,
                    onSelect = { rangeId = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(shownOrder, key = { it }) { section ->
                val draggingSection = draggingId == section
                val settlingSection = settlingId == section
                val movingSection = draggingSection || settlingSection
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (movingSection) 2f else 0f)
                        .then(if (movingSection) Modifier else Modifier.animateItem())
                        .graphicsLayer {
                            translationY = if (movingSection) currentTranslation(section) else 0f
                            val lift = if (draggingSection) 1.012f else 1f
                            scaleX = lift
                            scaleY = lift
                        }
                        .onGloballyPositioned {
                            blockBounds[section] = it.boundsInWindow()
                            sectionHeights[section] = it.size.height.toFloat()
                        }
                ) {
                    when (section) {
                        "rhythm" -> {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                val rhythmTag = activeTags.firstOrNull { it.id == rhythmTagId }
                                    ?: tags.firstOrNull { it.tag != null }?.tag
                                    ?: activeTags.firstOrNull()
                                val rhythmColors = tagColors(rhythmTag)
                                val selectedSeries = remember(store, chartMode, rhythmTag?.id, tagChartDays) {
                                    if (chartMode == "breaks") {
                                        breakSeries
                                    } else if (rhythmTag != null) {
                                        store.tagFocusSeries(rhythmTag.id, tagChartDays)
                                    } else {
                                        tagSeries
                                    }
                                }
                                val rhythmSessions = remember(store, chartMode, rhythmTag?.id, tagChartDays) {
                                    if (chartMode == "breaks") {
                                        store.sessionsInRange(tagChartDays, "break").size
                                    } else {
                                        store.sessionsInRange(tagChartDays, "focus")
                                            .count { rhythmTag == null || it.tagId == rhythmTag.id }
                                    }
                                }
                                val rhythmStreak = rhythmTag?.let { tagCardInfo[it.id]?.streak } ?: 0
                                val peak = selectedSeries.maxByOrNull { it.total }

                                GritPanel(animateEntrance = false) {
                                    CardHeader(
                                        title = "Focus rhythm",
                                        subtitle = when {
                                            chartMode == "breaks" -> "Breaks between focus sessions"
                                            rhythmTag != null -> "${rhythmTag.name} · pinch to zoom, drag to pan"
                                            else -> "Create a focus tag to give each rhythm its own chart"
                                        }
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FormChip(
                                            label = "Focus",
                                            selected = chartMode == "tags",
                                            onClick = { chartMode = "tags" },
                                            symbol = "psychiatry",
                                            accent = rhythmColors.accent
                                        )
                                        FormChip(
                                            label = "Breaks",
                                            selected = chartMode == "breaks",
                                            onClick = { chartMode = "breaks" },
                                            symbol = "coffee",
                                            accent = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    if (chartMode == "tags" && activeTags.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            activeTags.forEach { tag ->
                                                val colors = tagColors(tag)
                                                FormChip(
                                                    label = tag.name,
                                                    selected = rhythmTag?.id == tag.id,
                                                    onClick = { rhythmTagId = tag.id },
                                                    symbol = tag.icon,
                                                    accent = colors.accent
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    AnimatedContent(
                                        targetState = rhythmTag?.id to chartMode,
                                        transitionSpec = {
                                            (fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 6 })
                                                .togetherWith(fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 8 })
                                        },
                                        label = "rhythm-card"
                                    ) { (shownTagId, shownMode) ->
                                        val shownTag = activeTags.firstOrNull { it.id == shownTagId }
                                        val breaks = shownMode == "breaks"
                                        val shownSeries = remember(store, shownTagId, shownMode, tagChartDays) {
                                            when {
                                                breaks -> breakSeries
                                                shownTag != null -> store.tagFocusSeries(shownTag.id, tagChartDays)
                                                else -> tagSeries
                                            }
                                        }
                                        val shownColors = tagColors(shownTag)
                                        val shownSeconds = shownSeries.sumOf { it.total }
                                        val shownPeak = shownSeries.maxByOrNull { it.total }
                                        val shownGoal = (shownTag?.dailyGoalMinutes ?: 0).coerceAtLeast(0)
                                        val shownToday = shownTag?.let { tagCardInfo[it.id]?.todayMinutes } ?: 0
                                        val shownProgress = shownTag?.let { tagCardInfo[it.id]?.goalProgress } ?: 0f
                                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = formatMinutesShort((shownSeconds / 60.0).roundToInt()),
                                                        color = shownColors.accent,
                                                        fontSize = 24.sp,
                                                        lineHeight = 28.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = if (breaks) {
                                                            "break time · $rangeLabel"
                                                        } else {
                                                            "focused · $rangeLabel · " +
                                                                if (shownPeak != null && shownPeak.total > 0) {
                                                                    "best ${relativeDay(shownPeak.date)}"
                                                                } else {
                                                                    "no sessions yet"
                                                                }
                                                        },
                                                        color = Grit.colors.subtext,
                                                        fontSize = 10.sp,
                                                        lineHeight = 13.sp
                                                    )
                                                }
                                                if (shownTag != null && !breaks) {
                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text(
                                                            text = "${(shownProgress * 100).roundToInt()}%",
                                                            color = shownColors.accent,
                                                            fontSize = 18.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Text(
                                                            text = if (shownGoal > 0) {
                                                                "${formatMinutesShort(shownToday)} / ${formatMinutesShort(shownGoal)} today"
                                                            } else {
                                                                "no daily goal"
                                                            },
                                                            color = Grit.colors.subtext,
                                                            fontSize = 9.sp
                                                        )
                                                    }
                                                }
                                            }
                                            if (shownTag != null && shownGoal > 0 && !breaks) {
                                                ProgressLine(
                                                    progress = if (shownToday <= 0) 0f else shownProgress,
                                                    color = shownColors.accent,
                                                    height = 6.dp,
                                                    minFraction = 0.02f
                                                )
                                            }
                                            // A single day does not need a seven-bar rhythm chart.
                                            if (rangeId != 1) {
                                                ZoomableRhythmChart(
                                                    series = shownSeries,
                                                    chartHeight = 158.dp,
                                                    fallbackColor = if (breaks) MaterialTheme.colorScheme.tertiary
                                                    else shownColors.accent,
                                                    goalSeconds = if (breaks || shownGoal <= 0) 0L else shownGoal * 60L,
                                                    visibleDays = 14,
                                                    showDayLabels = false
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(9.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MiniPill(
                                            symbol = "timelapse",
                                            text = "$rhythmSessions sessions",
                                            color = rhythmColors.accent
                                        )
                                        MiniPill(
                                            symbol = "local_fire_department",
                                            text = "$rhythmStreak day streak",
                                            color = rhythmColors.accent
                                        )
                                        if (peak != null && peak.total > 0) {
                                            MiniPill(
                                                symbol = "emoji_events",
                                                text = "peak ${relativeDay(peak.date)}",
                                                color = rhythmColors.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        "split" -> {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                GritPanel(animateEntrance = false) {
                                    CardHeader(
                                        title = "Focus split",
                                        subtitle = "Focused time divided between tags"
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    if (focusSlices.isEmpty()) {
                                        Text(
                                            text = "No focus time in this range yet.",
                                            color = Grit.colors.subtext,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        )
                                    } else {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            FocusDonut(
                                                slices = focusSlices,
                                                centerValue = formatMinutesShort(focusMinutes),
                                                centerLabel = "focused",
                                                modifier = Modifier.size(148.dp),
                                                thickness = 20.dp
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                tags.filter { it.seconds > 0 }.forEach { stat ->
                                                    val color = tagColors(stat.tag).accent
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Box(
                                                            Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(color)
                                                        )
                                                        Text(
                                                            text = stat.name,
                                                            modifier = Modifier.weight(1f),
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${(stat.percent * 100).roundToInt()}%",
                                                            color = color,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Text(
                                                            text = formatMinutesShort((stat.seconds / 60.0).roundToInt()),
                                                            color = Grit.colors.subtext,
                                                            fontSize = 10.sp
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "time-of-day" -> {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                GritPanel(animateEntrance = false) {
                                    CardHeader(title = "When you focus")
                                    Spacer(Modifier.height(10.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        dayParts.forEach { part ->
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${part.label}  ${part.range}",
                                                        modifier = Modifier.weight(1f),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    Text(
                                                        text = formatMinutesShort((part.seconds / 60.0).roundToInt()),
                                                        color = Grit.colors.subtext,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                ProgressLine(
                                                    progress = part.seconds.toFloat() / dayPartMax.toFloat(),
                                                    color = MaterialTheme.colorScheme.tertiary,
                                                    height = 7.dp,
                                                    minFraction = 0.025f
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "heat" -> if (rangeId != 1) {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                GritPanel(animateEntrance = false) {
                                    CardHeader(
                                        title = "Twelve weeks of consistency",
                                        subtitle = "Each column is a week · darker means more focus"
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    FocusHeatmap(
                                        values = heatCells,
                                        modifier = Modifier.fillMaxWidth(),
                                        accent = MaterialTheme.colorScheme.primary,
                                        cellSize = null,
                                        cellGap = 3.dp,
                                        showLabels = true,
                                        mondayStart = weekStartMonday
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Quieter", color = Grit.colors.subtext, fontSize = 9.sp)
                                        Spacer(Modifier.width(5.dp))
                                        repeat(5) { index ->
                                            Box(
                                                Modifier
                                                    .padding(horizontal = 1.5.dp)
                                                    .size(9.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(
                                                        if (index == 0) Grit.colors.field
                                                        else lerpColor(
                                                            Grit.colors.field,
                                                            MaterialTheme.colorScheme.primary,
                                                            0.2f + index * 0.16f
                                                        )
                                                    )
                                            )
                                        }
                                        Spacer(Modifier.width(5.dp))
                                        Text("More focus", color = Grit.colors.subtext, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                        "habits" -> {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                GritPanel(animateEntrance = false) {
                                    CardHeader(
                                        title = "Habit consistency",
                                        subtitle = "Each habit has its own expandable heatmap"
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    if (habits.isEmpty()) {
                                        Text(
                                            text = "Add a habit to see its consistency here.",
                                            color = Grit.colors.subtext,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            habits.forEachIndexed { index, stat ->
                                                var heatOpen by rememberSaveable(stat.habit.id) { mutableStateOf(false) }
                                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        ShapeBadge(
                                                            symbol = stat.habit.icon,
                                                            shapeName = "Cookie4Sided",
                                                            container = MaterialTheme.colorScheme.primaryContainer,
                                                            content = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            size = 30.dp,
                                                            iconSize = 15.dp
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = stat.name,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = if (stat.due > 0) "${stat.done}/${stat.due} due" else "Not scheduled",
                                                                color = Grit.colors.subtext,
                                                                fontSize = 9.5.sp,
                                                                maxLines = 1
                                                            )
                                                        }
                                                        Box(Modifier.width(58.dp)) {
                                                            ProgressLine(
                                                                progress = stat.rate,
                                                                color = if (stat.rate >= 1f) Grit.colors.success
                                                                else MaterialTheme.colorScheme.primary,
                                                                height = 7.dp,
                                                                minFraction = 0.06f
                                                            )
                                                        }
                                                        Flame(
                                                            count = stat.streak,
                                                            color = MaterialTheme.colorScheme.tertiary,
                                                            iconSize = 12.dp
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        FormChip(
                                                            label = if (heatOpen) "Hide heatmap" else "Heatmap",
                                                            selected = heatOpen,
                                                            onClick = { heatOpen = !heatOpen },
                                                            symbol = if (heatOpen) "expand_less" else "expand_more",
                                                            accent = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(
                                                            text = "Last 12 weeks",
                                                            color = Grit.colors.subtext,
                                                            fontSize = 10.sp,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    AnimatedVisibility(
                                                        visible = heatOpen,
                                                        enter = expandVertically(tween(220)) + fadeIn(tween(160)),
                                                        exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
                                                    ) {
                                                        val heatValues = remember(store.habits, store.entries, stat.habit.id, weekStartMonday) {
                                                            store.habitHeatmapWeeks(
                                                                weeks = 12,
                                                                habitId = stat.habit.id,
                                                                monday = weekStartMonday
                                                            )
                                                        }
                                                        FocusHeatmap(
                                                            values = heatValues,
                                                            modifier = Modifier.fillMaxWidth(),
                                                            accent = MaterialTheme.colorScheme.primary,
                                                            cellSize = null,
                                                            cellGap = 2.dp,
                                                            showLabels = true,
                                                            mondayStart = weekStartMonday
                                                        )
                                                    }
                                                }
                                                if (index != habits.lastIndex) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .height(1.dp)
                                                            .background(Grit.colors.outline.copy(alpha = 0.35f))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "by-tag" -> {
                            StatsSectionBlock(
                                id = section,
                                dragging = draggingId == section,
                                onDragStart = { startDrag(it) },
                                onDrag = { updateDrag(it) },
                                onDragEnd = { finishDrag(it) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Consistency by tag",
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (baseTagOrder.isEmpty()) {
                                        Text(
                                            text = "Create a focus tag to see its consistency here.",
                                            color = Grit.colors.subtext,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        )
                                    } else {
                                        LookaheadScope {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onGloballyPositioned { tagListWindowTop = it.boundsInWindow().top },
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                shownTagOrder.forEach { tagId ->
                                                    val tag = orderedTagsById[tagId] ?: return@forEach
                                                    val stat = tags.firstOrNull { it.tagId == tag.id }
                                                    val seconds = stat?.seconds ?: 0L
                                                    val info = tagCardInfo[tag.id]
                                                    val percent = info?.percent ?: 0f
                                                    val streak = info?.streak ?: 0
                                                    val goalMinutes = tag.dailyGoalMinutes.coerceAtLeast(0)
                                                    val todayMinutes = info?.todayMinutes ?: 0
                                                    val goalProgress = info?.goalProgress ?: 0f
                                                    val colors = tagColors(tag)
                                                    val hand = LocalPanadoro.current
                                                    val cardShape = panadoroShape(24.dp, seed = tag.id.hashCode())
                                                    key(tag.id) {
                                                        TagCardBlock(
                                                            id = tag.id,
                                                            lookaheadScope = this@LookaheadScope,
                                                            dragging = tagDraggingId == tag.id,
                                                            moving = tagDraggingId == tag.id || tagSettlingId == tag.id,
                                                            translationProvider = { currentTagTranslation(tag.id) },
                                                            bounds = tagCardBounds,
                                                            onDragStart = { startTagDrag(it) },
                                                            onDrag = { updateTagDrag(it) },
                                                            onDragEnd = { commit -> finishTagDrag(commit) }
                                                        ) {
                                                            var graphsOpen by rememberSaveable(tag.id) { mutableStateOf(false) }
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .then(
                                                                        if (hand != null) {
                                                                            Modifier.panadoroDropShadow(cardShape, offsetY = 3.dp, alpha = 0.28f)
                                                                        } else {
                                                                            Modifier
                                                                        }
                                                                    )
                                                                    .background(
                                                                        lerpColor(MaterialTheme.colorScheme.surfaceContainerLow, colors.accent, 0.055f),
                                                                        cardShape
                                                                    )
                                                                    .then(
                                                                        if (hand != null) Modifier.border(2.4.dp, hand.cream, cardShape) else Modifier
                                                                    )
                                                                    .clip(cardShape)
                                                                    .padding(14.dp),
                                                                verticalArrangement = Arrangement.spacedBy(9.dp)
                                                            ) {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                ) {
                                                                    ShapeBadge(
                                                                        symbol = tag.icon,
                                                                        shapeName = tag.shape,
                                                                        container = colors.accent,
                                                                        content = colors.onSolid,
                                                                        size = 38.dp,
                                                                        iconSize = 18.dp
                                                                    )
                                                                    Column(modifier = Modifier.weight(1f)) {
                                                                        Text(
                                                                            text = tag.name,
                                                                            color = MaterialTheme.colorScheme.onSurface,
                                                                            fontSize = 13.sp,
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                        Text(
                                                                            text = "${(percent * 100).roundToInt()}% of focus · ${formatMinutesShort((seconds / 60.0).roundToInt())}",
                                                                            color = Grit.colors.subtext,
                                                                            fontSize = 10.sp,
                                                                            maxLines = 1
                                                                        )
                                                                    }
                                                                    Flame(count = streak, color = colors.accent, iconSize = 12.dp, showZero = true)
                                                                    Text(
                                                                        text = if (streak == 1) "day" else "days",
                                                                        color = Grit.colors.subtext,
                                                                        fontSize = 10.sp
                                                                    )
                                                                }

                                                                if (rangeId != 1) {
                                                                    Row(
                                                                        modifier = Modifier.fillMaxWidth(),
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                    ) {
                                                                        FormChip(
                                                                            label = if (graphsOpen) "Hide graphs" else "Show graphs",
                                                                            selected = graphsOpen,
                                                                            onClick = { graphsOpen = !graphsOpen },
                                                                            symbol = if (graphsOpen) "expand_less" else "expand_more",
                                                                            accent = colors.accent
                                                                        )
                                                                        Text(
                                                                            text = "Rhythm & last 12 weeks",
                                                                            color = Grit.colors.subtext,
                                                                            fontSize = 10.sp,
                                                                            modifier = Modifier.weight(1f)
                                                                        )
                                                                    }
                                                                    AnimatedVisibility(
                                                                        visible = graphsOpen,
                                                                        enter = expandVertically(tween(220)) + fadeIn(tween(160)),
                                                                        exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
                                                                    ) {
                                                                        val tagSeriesValues = remember(store, tag.id, tagChartDays) {
                                                                            store.tagFocusSeries(tag.id, tagChartDays)
                                                                        }
                                                                        val tagHeatValues = remember(store, tag.id, weekStartMonday) {
                                                                            store.focusHeatmapWeeks(12, tagId = tag.id, monday = weekStartMonday)
                                                                        }
                                                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                                                Text(
                                                                                    text = "Rhythm",
                                                                                    color = Grit.colors.subtext,
                                                                                    fontSize = 10.sp,
                                                                                    fontWeight = FontWeight.SemiBold
                                                                                )
                                                                                ZoomableRhythmChart(
                                                                                    series = tagSeriesValues,
                                                                                    chartHeight = 94.dp,
                                                                                    fallbackColor = colors.accent,
                                                                                    goalSeconds = if (goalMinutes > 0) goalMinutes * 60L else 0L,
                                                                                    visibleDays = 14,
                                                                                    showDayLabels = false
                                                                                )
                                                                            }
                                                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                                Text(
                                                                                    text = "Last 12 weeks",
                                                                                    color = Grit.colors.subtext,
                                                                                    fontSize = 10.sp,
                                                                                    fontWeight = FontWeight.SemiBold
                                                                                )
                                                                                FocusHeatmap(
                                                                                    values = tagHeatValues,
                                                                                    modifier = Modifier.fillMaxWidth(),
                                                                                    accent = colors.accent,
                                                                                    cellSize = null,
                                                                                    cellGap = 2.dp,
                                                                                    showLabels = false,
                                                                                    mondayStart = weekStartMonday
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                }

                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                ) {
                                                                    Text(
                                                                        text = if (goalMinutes > 0) {
                                                                            "${formatMinutesShort(todayMinutes)} / ${formatMinutesShort(goalMinutes)} today"
                                                                        } else {
                                                                            "No daily goal"
                                                                        },
                                                                        color = Grit.colors.subtext,
                                                                        fontSize = 10.sp,
                                                                        maxLines = 1
                                                                    )
                                                                    if (goalMinutes > 0) {
                                                                        Box(Modifier.weight(1f)) {
                                                                            ProgressLine(
                                                                                progress = goalProgress,
                                                                                color = colors.accent,
                                                                                height = 6.dp,
                                                                                minFraction = 0.04f
                                                                            )
                                                                        }
                                                                        Text(
                                                                            text = "${(goalProgress * 100).roundToInt()}%",
                                                                            color = colors.accent,
                                                                            fontSize = 10.sp,
                                                                            fontWeight = FontWeight.Bold
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "footer") {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun TagCardBlock(
    id: String,
    lookaheadScope: LookaheadScope,
    dragging: Boolean,
    moving: Boolean,
    translationProvider: () -> Float,
    bounds: MutableMap<String, Rect>,
    onDragStart: (String) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (moving) 2f else 0f)
            .then(if (moving) Modifier else Modifier.animateBounds(lookaheadScope))
            .graphicsLayer {
                translationY = if (moving) translationProvider() else 0f
                val lift = if (dragging) 1.018f else 1f
                scaleX = lift
                scaleY = lift
            }
            .onGloballyPositioned { bounds[id] = it.boundsInWindow() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 9.dp)
        ) {
            content()
        }
        StatsDragHandle(
            dragging = dragging,
            onDragStart = { onDragStart(id) },
            onDrag = onDrag,
            onDragEnd = { onDragEnd(true) },
            onDragCancel = { onDragEnd(false) },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun StatsSectionBlock(
    id: String,
    dragging: Boolean,
    onDragStart: (String) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 9.dp)
        ) {
            content()
        }
        StatsDragHandle(
            dragging = dragging,
            onDragStart = { onDragStart(id) },
            onDrag = onDrag,
            onDragEnd = { onDragEnd(true) },
            onDragCancel = { onDragEnd(false) },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun StatsDragHandle(
    dragging: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPanadoro.current
    val haptics = LocalHapticFeedback.current
    val shape = CircleShape
    val currentStart by rememberUpdatedState(onDragStart)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val currentCancel by rememberUpdatedState(onDragCancel)
    val pillColor = when {
        dragging -> MaterialTheme.colorScheme.primary
        palette != null -> palette.creamDim
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val dotColor = when {
        dragging -> MaterialTheme.colorScheme.onPrimary
        palette != null -> palette.ink
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 24.dp)
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentStart()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentDrag(dragAmount.y)
                    },
                    onDragEnd = { currentEnd() },
                    onDragCancel = { currentCancel() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 42.dp, height = 12.dp)
                .clip(shape)
                .background(pillColor)
                .then(
                    if (palette != null) Modifier.border(1.6.dp, palette.ink, shape) else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) {
                    Box(
                        Modifier
                            .size(2.dp)
                            .background(dotColor.copy(alpha = 0.75f), CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPill(symbol: String, text: String, color: Color) {
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Symbol(symbol, size = 11.dp, color = color, filled = true)
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
