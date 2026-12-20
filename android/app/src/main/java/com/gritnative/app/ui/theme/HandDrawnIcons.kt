package com.gritnative.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Panadoro skin does not use the Material Symbols font at all. Every glyph
 * is drawn here on a 24-unit grid with slightly wandering lines, round caps
 * and the same marker ink as the cards. Keeping the set in one place means a
 * button, a tab, a badge and the habit icon picker all speak the same visual
 * language instead of inheriting a polished Material glyph.
 */
@Composable
fun HandDrawnSymbol(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = LocalContentColor.current,
    filled: Boolean = false
) {
    val palette = LocalPanadoro.current
    Canvas(modifier.size(size)) {
        val side = this.size.minDimension
        val inset = side * 0.006f
        val unit = (side - inset * 2f) / 24f
        val wantedStroke = (1.15f + size.value * 0.038f).dp.toPx()
        val stroke = (wantedStroke / unit).coerceIn(1.3f, 2.3f)
        withTransform({
            translate(inset, inset)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            // A black ink underlay gives every coloured glyph the same
            // sticker outline as the video's sun, leaf and trophy. When the
            // glyph itself is already ink there is nothing extra to add.
            if (palette != null && color != palette.ink) {
                Doodle(
                    scope = this,
                    color = palette.ink,
                    filled = false,
                    strokeWidth = stroke + 1.15f,
                    seed = name.hashCode(),
                    detailed = size.value >= 26f
                ).draw(name)
            }
            Doodle(
                scope = this,
                color = color,
                filled = filled,
                strokeWidth = stroke,
                seed = name.hashCode(),
                detailed = size.value >= 26f
            ).draw(name)
        }
    }
}

private class Doodle(
    private val scope: DrawScope,
    private val color: Color,
    private val filled: Boolean,
    strokeWidth: Float,
    val seed: Int,
    private val detailed: Boolean
) {
    private val random = Random(seed)
    private val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val thick = Stroke(width = strokeWidth * 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    private fun jitter(amount: Float) = (random.nextFloat() * 2f - 1f) * amount

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        path(x1, y1, x2, y2)

    fun path(vararg xy: Float, close: Boolean = false) {
        if (xy.size < 4) return
        val p = Path()
        var i = 0
        p.moveTo(xy[i] + jitter(0.10f), xy[i + 1] + jitter(0.10f))
        i += 2
        while (i + 1 < xy.size) {
            val ax = xy[i - 2]
            val ay = xy[i - 1]
            val bx = xy[i]
            val by = xy[i + 1]
            val mx = (ax + bx) / 2f + jitter(0.20f)
            val my = (ay + by) / 2f + jitter(0.20f)
            p.quadraticTo(mx, my, bx + jitter(0.09f), by + jitter(0.09f))
            i += 2
        }
        if (close) p.close()
        scope.drawPath(p, color, style = stroke)
    }

    fun circle(cx: Float, cy: Float, radius: Float) {
        val p = Path()
        val segments = 22
        val start = -2.6f
        val sweep = (PI * 2.0 - 0.24).toFloat()
        for (i in 0..segments) {
            val t = i / segments.toFloat()
            val angle = start + sweep * t
            val wobble = sin(angle * 3f + seed * 0.013f) * 0.11f +
                sin(angle * 5f + 1.4f) * 0.05f
            val r = radius + wobble
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        scope.drawPath(p, color, style = stroke)
    }

    fun dot(cx: Float, cy: Float, radius: Float = 1.25f) =
        scope.drawCircle(color, radius, Offset(cx, cy))

    fun arc(cx: Float, cy: Float, radius: Float, start: Float, sweep: Float) {
        scope.drawArc(
            color = color,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f),
            style = stroke
        )
    }

    fun box(x1: Float, y1: Float, x2: Float, y2: Float) {
        path(x1, y1, x2, y1, x2, y2, x1, y2, close = true)
    }

    fun bar(x: Float, top: Float, bottom: Float, width: Float = 2.6f) {
        scope.drawLine(
            color = color,
            start = Offset(x, top),
            end = Offset(x, bottom),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
    }

    fun thickLine(x1: Float, y1: Float, x2: Float, y2: Float) {
        scope.drawLine(color, Offset(x1, y1), Offset(x2, y2), strokeWidth = stroke.width * 1.8f, cap = StrokeCap.Round)
    }

    fun check(cx: Float, cy: Float, radius: Float = 4.5f) {
        path(
            cx - radius, cy,
            cx - radius * 0.25f, cy + radius * 0.75f,
            cx + radius, cy - radius * 0.7f
        )
    }

    fun cross(cx: Float, cy: Float, radius: Float = 4f) {
        line(cx - radius, cy - radius, cx + radius, cy + radius)
        line(cx + radius, cy - radius, cx - radius, cy + radius)
    }

    fun arrowHead(x: Float, y: Float, angle: Float, length: Float = 4f) {
        val left = angle + PI.toFloat() * 0.78f
        val right = angle - PI.toFloat() * 0.78f
        line(x, y, x + cos(left) * length, y + sin(left) * length)
        line(x, y, x + cos(right) * length, y + sin(right) * length)
    }

    fun star(cx: Float, cy: Float, radius: Float, points: Int = 4) {
        val p = Path()
        for (i in 0 until points * 2) {
            val angle = -PI.toFloat() / 2f + i * PI.toFloat() / points
            val r = if (i % 2 == 0) radius else radius * 0.34f
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        scope.drawPath(p, color, style = stroke)
    }

    fun fill(vararg xy: Float, alpha: Float = if (filled) 0.20f else 0.12f) {
        if (xy.size < 6) return
        val p = Path()
        p.moveTo(xy[0], xy[1])
        var i = 2
        while (i + 1 < xy.size) {
            p.lineTo(xy[i], xy[i + 1])
            i += 2
        }
        p.close()
        scope.drawPath(p, color.copy(alpha = alpha))
    }

    fun draw(name: String) {
        when (name) {
            "wb_sunny", "sunny", "light_mode" -> sun()
            "checklist" -> checklist()
            "psychiatry", "mindfulness" -> tomato()
            "monitoring", "insights", "graphic_eq" -> chart()
            "emoji_events" -> trophy()
            "settings" -> gear()
            "arrow_back" -> arrowBack()
            "arrow_forward" -> arrowForward()
            "chevron_right" -> chevronRight()
            "expand_more" -> chevronDown()
            "expand_less" -> chevronUp()
            "add" -> plus()
            "add_task" -> addTask()
            "close" -> cross(12f, 12f, 7f)
            "remove" -> line(5f, 12f, 19f, 12f)
            "check" -> check(12f, 12f, 6.4f)
            "done_all" -> doneAll()
            "check_circle", "task_alt", "verified" -> checkedCircle()
            "check_box" -> checkedBox(false)
            "indeterminate_check_box" -> checkedBox(true)
            "radio_button_unchecked", "circle" -> circle(12f, 12f, 7.5f)
            "floating_bubble" -> floatingBubble()
            "delete", "delete_forever" -> trash(name == "delete_forever")
            "do_not_disturb_on" -> noEntry()
            "edit" -> pencil()
            "edit_note" -> editNote()
            "notes" -> noteLines()
            "label" -> label()
            "apps" -> apps()
            "tune" -> sliders()
            "flag" -> flag()
            "priority_high" -> priority()
            "error" -> errorMark()
            "warning" -> warning()
            "celebration" -> celebration()
            "auto_awesome" -> sparkles()
            "local_fire_department" -> flame()
            "favorite" -> heart()
            "person" -> person()
            "inbox" -> inbox()
            "key" -> key()
            "power" -> power()
            "sync", "refresh", "restart_alt" -> refresh()
            "cloud", "cloud_done", "cloud_off", "cloud_sync", "cloud_upload", "sync_problem" -> cloud(name)
            "database", "dns" -> database()
            "settings_ethernet" -> network()
            "translate" -> translate()
            "palette" -> palette()
            "brush" -> brush()
            "font_download" -> fontDownload()
            "contrast" -> contrast()
            "dark_mode", "nightlight", "bedtime" -> moon()
            "tab" -> tab()
            "date_range", "event", "today", "calendar_month" -> calendar()
            "schedule" -> clock()
            "timer", "timelapse" -> stopwatch()
            "alarm" -> alarm()
            "history" -> history()
            "hourglass_empty" -> hourglass()
            "visibility" -> eye()
            "link" -> link()
            "open_in_new" -> openInNew()
            "download", "file_download" -> download()
            "upload" -> upload()
            "repeat" -> repeat()
            "play_arrow" -> play()
            "pause" -> pause()
            "skip_next" -> skipNext()
            "coffee" -> coffee()
            "self_improvement" -> meditation()
            "spa" -> lotus()
            "savings" -> savings()
            "straighten" -> ruler()
            "fitness_center" -> dumbbell()
            "menu_book" -> book()
            "water_drop" -> droplet()
            "bed" -> bed()
            "code" -> code()
            "music_note" -> music()
            "restaurant", "local_dining" -> cutlery()
            "directions_run" -> run()
            "medication" -> medication()
            "work" -> briefcase()
            "school" -> school()
            "psychology", "neurology" -> head()
            "wallpaper" -> wallpaper()
            "notifications" -> bell()
            "filter_list" -> filter()
            "bolt" -> bolt()
            "casino" -> dice()
            "content_copy" -> copy()
            "sports_esports" -> gamepad()
            "battery_alert" -> battery()
            else -> sparkles()
        }
    }

    private fun sun() {
        circle(12f, 12f, 4.4f)
        val eight = listOf(
            -PI.toFloat() / 2f, -PI.toFloat() / 4f, 0f, PI.toFloat() / 4f,
            PI.toFloat() / 2f, 3f * PI.toFloat() / 4f, PI.toFloat(), -3f * PI.toFloat() / 4f
        )
        eight.forEach { angle ->
            line(
                12f + cos(angle) * 6.6f,
                12f + sin(angle) * 6.6f,
                12f + cos(angle) * 8.8f,
                12f + sin(angle) * 8.8f
            )
        }
    }

    private fun checklist() {
        path(8f, 2.9f, 16f, 2.9f, 16f, 5f, 8f, 5f, close = true)
        path(4.4f, 4.7f, 19.6f, 4.7f, 19.6f, 21f, 4.4f, 21f, close = true)
        check(7.8f, 10.2f, 2.3f)
        line(12f, 10.4f, 17.4f, 10.4f)
        check(7.8f, 15.9f, 2.3f)
        line(12f, 16.1f, 17.4f, 16.1f)
    }

    /** A little cluster of three floating bubbles. */
    private fun floatingBubble() {
        if (filled) {
            fill(
                9.2f, 8.5f, 12.8f, 9.8f, 14.7f, 12.6f, 14.9f, 15.8f, 12.6f, 18.5f,
                9.2f, 19.9f, 5.8f, 18.5f, 3.7f, 15.7f, 3.9f, 12.4f, 5.9f, 9.9f,
                alpha = 0.20f
            )
        }
        circle(9.2f, 14.2f, 5.7f)
        circle(17.3f, 8.0f, 3.6f)
        dot(18.4f, 17.2f, 1.6f)
    }

    private fun tomato() {
        circle(12f, 13.4f, 7.4f)
        // The five-lobed stem is what makes this read as a tomato rather than
        // an anonymous circle, even at picker size.
        path(12f, 6.6f, 9.1f, 3.9f, 9.8f, 6.8f)
        path(12f, 6.4f, 11.3f, 3f, 12.6f, 6.3f)
        path(12.2f, 6.5f, 15f, 4.4f, 14.5f, 7.1f)
        path(11.7f, 6.7f, 9.2f, 5.4f, 10.2f, 7.8f)
        path(12.4f, 6.7f, 14.9f, 5.7f, 13.9f, 7.9f)
        line(12f, 4.4f, 12.4f, 2.9f)
        if (detailed) {
            dot(10.1f, 13.4f, 0.85f)
            dot(13.9f, 13.3f, 0.85f)
            path(10.2f, 16.2f, 12f, 17.3f, 13.8f, 16.2f)
        }
    }

    private fun chart() {
        line(3.5f, 20.2f, 20.8f, 20.2f)
        bar(6.3f, 13.7f, 19.7f, 2.4f)
        bar(10.5f, 9.2f, 19.7f, 2.4f)
        bar(14.7f, 12.1f, 19.7f, 2.4f)
        bar(18.7f, 5.8f, 19.7f, 2.4f)
    }

    private fun trophy() {
        path(
            5.8f, 4.2f, 18.2f, 4.2f, 17.6f, 10f, 15f, 13.4f, 12f, 14.5f,
            9f, 13.4f, 6.4f, 10f, close = true
        )
        arc(6.1f, 7.5f, 3.1f, 80f, 200f)
        arc(17.9f, 7.5f, 3.1f, -100f, 200f)
        line(12f, 14.5f, 12f, 18.2f)
        line(8.2f, 20.4f, 15.8f, 20.4f)
        path(9.7f, 18.2f, 14.3f, 18.2f)
        if (detailed) {
            line(8.7f, 7.5f, 9.1f, 10.2f)
            line(15.3f, 7.5f, 14.9f, 10.2f)
        }
    }

    private fun gear() {
        circle(12f, 12f, 3f)
        circle(12f, 12f, 6.7f)
        for (i in 0 until 8) {
            val angle = i * PI.toFloat() / 4f
            line(
                12f + cos(angle) * 6.9f,
                12f + sin(angle) * 6.9f,
                12f + cos(angle) * 9.1f,
                12f + sin(angle) * 9.1f
            )
        }
    }

    private fun arrowBack() {
        line(20f, 12f, 5f, 12f)
        arrowHead(5f, 12f, PI.toFloat())
    }

    private fun arrowForward() {
        line(4f, 12f, 19f, 12f)
        arrowHead(19f, 12f, 0f)
    }

    private fun chevronRight() = path(8.8f, 4.8f, 15.5f, 12f, 8.8f, 19.2f)
    private fun chevronDown() = path(4.8f, 8.8f, 12f, 15.5f, 19.2f, 8.8f)
    private fun chevronUp() = path(4.8f, 15.2f, 12f, 8.5f, 19.2f, 15.2f)

    private fun plus() {
        line(12f, 3.8f, 12f, 20.2f)
        line(3.8f, 12f, 20.2f, 12f)
    }

    private fun addTask() {
        path(3.6f, 3.8f, 14.4f, 3.8f, 14.4f, 20.2f, 3.6f, 20.2f, close = true)
        line(6.6f, 8f, 11.4f, 8f)
        line(6.6f, 12f, 10.2f, 12f)
        line(6.6f, 16f, 8.8f, 16f)
        line(18f, 11.4f, 18f, 19.8f)
        line(13.8f, 15.6f, 22.2f, 15.6f)
    }

    private fun doneAll() {
        check(8.2f, 12.4f, 4.5f)
        check(14.8f, 10.8f, 4.5f)
    }

    private fun checkedCircle() {
        circle(12f, 12f, 8.4f)
        check(12f, 12.3f, 4.8f)
    }

    private fun checkedBox(dash: Boolean) {
        path(4f, 3.8f, 20f, 3.8f, 20f, 20.2f, 4f, 20.2f, close = true)
        if (dash) line(7.6f, 12f, 16.4f, 12f) else check(12f, 12f, 5.3f)
    }

    private fun trash(withCross: Boolean) {
        line(4.5f, 7f, 19.5f, 7f)
        path(6.2f, 7f, 7.2f, 20.2f, 16.8f, 20.2f, 17.8f, 7f)
        path(9f, 7f, 9f, 4.2f, 15f, 4.2f, 15f, 7f)
        line(10.5f, 10.5f, 10.7f, 16.8f)
        line(13.5f, 10.5f, 13.3f, 16.8f)
        if (withCross) cross(12f, 13.6f, 2.5f)
    }

    private fun noEntry() {
        circle(12f, 12f, 8.1f)
        line(5.5f, 5.5f, 18.5f, 18.5f)
    }

    private fun pencil() {
        path(4f, 20f, 5.6f, 14.5f, 16.1f, 4f, 20f, 7.9f, 9.6f, 18.4f, close = true)
        line(5.6f, 14.5f, 9.6f, 18.4f)
        line(14.9f, 5.2f, 18.8f, 9.1f)
    }

    private fun editNote() {
        path(4f, 20f, 6f, 14.5f, 13.5f, 7f, 17f, 10.5f, 9.5f, 18f, close = true)
        line(15.9f, 8.6f, 19.4f, 5.1f)
        line(14.5f, 22f, 20.5f, 22f)
    }

    private fun noteLines() {
        line(5f, 7f, 19f, 7f)
        line(5f, 12f, 17.5f, 12f)
        line(5f, 17f, 14.5f, 17f)
        dot(21f, 7f, 0.8f)
    }

    private fun label() {
        path(4f, 4f, 12.4f, 4f, 20f, 11.6f, 12.4f, 19.2f, 4f, 11.6f, close = true)
        circle(8.2f, 8.2f, 1.4f)
    }

    private fun apps() {
        listOf(4f to 4f, 13.2f to 4f, 4f to 13.2f, 13.2f to 13.2f).forEach { (x, y) ->
            path(x, y, x + 6.8f, y, x + 6.8f, y + 6.8f, x, y + 6.8f, close = true)
        }
    }

    private fun sliders() {
        line(4f, 7f, 20f, 7f)
        circle(8.4f, 7f, 1.9f)
        line(4f, 12f, 20f, 12f)
        circle(15.4f, 12f, 1.9f)
        line(4f, 17f, 20f, 17f)
        circle(10.6f, 17f, 1.9f)
    }

    private fun flag() {
        line(6f, 3f, 6f, 21f)
        path(6f, 4.5f, 11f, 3.8f, 16f, 6f, 20f, 5.2f, 19f, 9.2f, 14.5f, 8.4f, 10.5f, 10.3f, 6f, 9.4f, close = true)
    }

    private fun priority() {
        line(12f, 4f, 12f, 14.5f)
        dot(12f, 19f, 1.35f)
    }

    private fun errorMark() {
        circle(12f, 12f, 8.2f)
        priority()
    }

    private fun warning() {
        path(12f, 3f, 21.2f, 20f, 2.8f, 20f, close = true)
        line(12f, 8.5f, 12f, 14f)
        dot(12f, 17f, 1.05f)
    }

    private fun celebration() {
        path(3.8f, 20.4f, 6.2f, 12.8f, 11.3f, 17.8f, close = true)
        line(6.2f, 12.8f, 11.3f, 17.8f)
        star(16.5f, 5.5f, 2.3f, 4)
        star(20f, 11f, 1.4f, 4)
        dot(13.2f, 9f, 0.8f)
        dot(17.2f, 15.5f, 0.8f)
    }

    private fun sparkles() {
        star(8.5f, 9f, 3.3f, 4)
        star(17.5f, 6.5f, 2f, 4)
        star(16.3f, 16.2f, 2.7f, 4)
        dot(7f, 18f, 0.85f)
    }

    private fun flame() {
        val outer = Path()
        outer.moveTo(12.2f, 2.6f)
        outer.cubicTo(10.9f, 6.1f, 7.4f, 8.2f, 7.1f, 13.1f)
        outer.cubicTo(6.9f, 17.1f, 9.1f, 20.6f, 12f, 20.6f)
        outer.cubicTo(15.1f, 20.6f, 17.4f, 17.7f, 17.4f, 13.8f)
        outer.cubicTo(17.4f, 10.1f, 15.3f, 7.6f, 13.7f, 5.3f)
        outer.cubicTo(13.7f, 8f, 12.8f, 9.5f, 11.7f, 10.4f)
        outer.cubicTo(11.8f, 7.7f, 12.1f, 5.1f, 12.2f, 2.6f)
        outer.close()
        scope.drawPath(outer, color, style = stroke)

        val inner = Path()
        inner.moveTo(12f, 12.3f)
        inner.cubicTo(11f, 13.9f, 10.3f, 15.3f, 10.4f, 16.9f)
        inner.cubicTo(10.4f, 18.6f, 11.1f, 19.5f, 12f, 19.5f)
        inner.cubicTo(13f, 19.5f, 13.7f, 18.5f, 13.7f, 16.9f)
        inner.cubicTo(13.7f, 15.4f, 13f, 13.9f, 12f, 12.3f)
        inner.close()
        scope.drawPath(inner, color, style = stroke)
        if (filled) {
            scope.drawPath(inner, color.copy(alpha = 0.22f))
        }
    }

    private fun heart() {
        path(
            12f, 20.4f, 3.8f, 11.7f, 3.8f, 7.6f, 6.7f, 4.4f, 10.5f, 5.8f,
            12f, 8.5f, 13.5f, 5.8f, 17.3f, 4.4f, 20.2f, 7.6f, 20.2f, 11.7f,
            close = true
        )
        if (filled) fill(12f, 18.8f, 5.2f, 11.2f, 5.2f, 7.7f, 7.2f, 6.1f, 10.2f, 7.2f, 12f, 10.4f, 13.8f, 7.2f, 16.8f, 6.1f, 18.8f, 7.7f, 18.8f, 11.2f)
    }

    private fun person() {
        circle(12f, 7.2f, 3.6f)
        path(4.3f, 20.5f, 5.4f, 15.2f, 8.9f, 13.6f, 15.1f, 13.6f, 18.6f, 15.2f, 19.7f, 20.5f)
    }

    private fun inbox() {
        path(4f, 13f, 8.3f, 13f, 9.6f, 16f, 14.4f, 16f, 15.7f, 13f, 20f, 13f)
        path(4f, 13f, 4f, 20f, 20f, 20f, 20f, 13f)
        line(12f, 3.5f, 12f, 10.5f)
        arrowHead(12f, 10.5f, PI.toFloat() / 2f)
    }

    private fun key() {
        circle(8.2f, 8.2f, 3.5f)
        path(10.6f, 10.6f, 19.8f, 19.8f)
        line(16.3f, 16.3f, 18.1f, 14.5f)
        line(17.4f, 17.4f, 19.1f, 15.7f)
    }

    private fun power() {
        arc(12f, 12.4f, 7f, -42f, 264f)
        line(12f, 3.5f, 12f, 11f)
    }

    private fun refresh() {
        arc(12f, 12f, 7.2f, -55f, 285f)
        arrowHead(
            12f + cos((-55f * PI.toFloat() / 180f)) * 7.2f,
            12f + sin((-55f * PI.toFloat() / 180f)) * 7.2f,
            -55f * PI.toFloat() / 180f + PI.toFloat() / 2f
        )
    }

    private fun cloud(name: String) {
        path(
            6f, 17.5f, 4.2f, 15.1f, 5.1f, 11.8f, 8.1f, 10.6f,
            9.2f, 7.4f, 12.9f, 5.4f, 16.4f, 7.8f, 19.5f, 8.6f,
            20.4f, 11.8f, 18.9f, 15.2f, 16f, 16.4f,
            14.4f, 17.7f, 8.5f, 17.7f, 6f, 17.5f, close = true
        )
        when (name) {
            "cloud_off" -> line(4f, 4f, 20f, 20f)
            "cloud_done" -> check(12.6f, 14.4f, 3.1f)
            "cloud_sync" -> {
                arc(12.6f, 13.6f, 3.2f, -60f, 250f)
                arrowHead(15.8f, 12.1f, 0.4f, 2.5f)
            }
            "sync_problem" -> {
                priority()
            }
            "cloud_upload" -> {
                line(12f, 18f, 12f, 12f)
                arrowHead(12f, 12f, -90f, 3f)
            }
        }
    }

    private fun database() {
        val top = Path()
        top.addOval(
            androidx.compose.ui.geometry.Rect(Offset(4.8f, 4.5f), Size(14.4f, 4.2f))
        )
        scope.drawPath(top, color, style = stroke)
        path(4.8f, 7.2f, 4.8f, 18f)
        path(19.2f, 7.2f, 19.2f, 18f)
        arc(12f, 17.9f, 7.2f, 0f, 180f)
        arc(12f, 11.7f, 7.2f, 0f, 180f)
        path(6.4f, 4.7f, 6.4f, 11.9f, close = true)
        line(10.4f, 6.8f, 13.6f, 6.8f)
    }

    private fun network() {
        circle(5.2f, 18.8f, 2.2f)
        circle(18.8f, 18.8f, 2.2f)
        circle(12f, 5.2f, 2.2f)
        line(6.8f, 17.3f, 10.6f, 7.3f)
        line(17.2f, 17.3f, 13.4f, 7.3f)
    }

    private fun translate() {
        path(3.5f, 4.4f, 12f, 4.4f, 10.5f, 10f, 8f, 13f, 5f, 9.8f, 7.6f, 9.8f, 7.6f, 13.5f, 4.2f, 13.5f)
        line(6f, 7.7f, 10.5f, 7.7f)
        path(12.5f, 20f, 15.3f, 12.6f, 17.8f, 12.6f, 20.5f, 20f)
        line(13.6f, 17.4f, 19.4f, 17.4f)
        path(12.2f, 13f, 10.3f, 11.2f)
    }

    private fun palette() {
        path(
            12f, 3.8f, 17.4f, 5.4f, 20.2f, 10.2f, 19f, 15.2f, 14.4f, 20f,
            9f, 19.2f, 4.7f, 15.4f, 4.2f, 9.8f, 7.2f, 5.2f, close = true
        )
        circle(16.5f, 10.6f, 1.6f)
        circle(7.5f, 9f, 1.2f)
        circle(9.5f, 15.5f, 1.2f)
        path(14.3f, 21f, 15.2f, 17.7f, 18.4f, 18.2f)
    }

    private fun brush() {
        line(19.5f, 4.2f, 10.2f, 13.5f)
        path(10.2f, 13.5f, 8.2f, 12.1f, 7f, 15.7f, 5.2f, 18.6f)
        path(7f, 15.7f, 9.4f, 16.2f, 10.2f, 13.5f)
        path(19.5f, 4.2f, 20.5f, 5.6f, 16.8f, 9.4f, 15.4f, 7.8f, close = true)
    }

    private fun fontDownload() {
        path(4.5f, 17f, 9.2f, 4.5f, 13.6f, 17f)
        line(6.6f, 12.2f, 11.8f, 12.2f)
        line(15.4f, 8f, 15.4f, 18.5f)
        arrowHead(15.4f, 18.5f, PI.toFloat() / 2f, 3.3f)
    }

    private fun contrast() {
        circle(12f, 12f, 8f)
        path(12f, 4f, 12f, 20f)
        if (filled) fill(12f, 4.6f, 16.8f, 8.6f, 18.3f, 12.2f, 16.4f, 16.5f, 12f, 19.4f)
    }

    private fun moon() {
        val p = Path()
        p.moveTo(15.7f, 3.7f)
        p.cubicTo(10.1f, 4.1f, 7f, 8.1f, 7f, 12f)
        p.cubicTo(7f, 16.2f, 10.2f, 19.9f, 15.8f, 20.3f)
        p.cubicTo(12.4f, 18.1f, 10.4f, 15.2f, 10.4f, 12f)
        p.cubicTo(10.4f, 8.9f, 12.3f, 6f, 15.7f, 3.7f)
        p.close()
        scope.drawPath(p, color, style = stroke)
        star(19f, 6.2f, 1.8f, 4)
        dot(18.3f, 17.8f, 0.8f)
    }

    private fun tab() {
        path(4f, 8f, 4f, 19.8f, 20f, 19.8f, 20f, 8f, 12.2f, 8f, 10f, 4.2f, 4f, 4.2f, close = true)
        line(7f, 4.2f, 7f, 8f)
    }

    private fun calendar() {
        path(4.2f, 5.2f, 19.8f, 5.2f, 19.8f, 20.2f, 4.2f, 20.2f, close = true)
        line(4.2f, 9.2f, 19.8f, 9.2f)
        line(8.2f, 2.8f, 8.2f, 6.5f)
        line(15.8f, 2.8f, 15.8f, 6.5f)
        dot(8f, 12.6f, 0.85f)
        dot(12f, 12.6f, 0.85f)
        dot(16f, 12.6f, 0.85f)
        dot(8f, 16.6f, 0.85f)
        dot(12f, 16.6f, 0.85f)
    }

    private fun clock() {
        circle(12f, 12f, 8f)
        line(12f, 12f, 12f, 6.6f)
        line(12f, 12f, 15.9f, 14.4f)
    }

    private fun stopwatch() {
        circle(12f, 13f, 7.4f)
        line(12f, 13f, 12f, 8.8f)
        line(12f, 5.6f, 12f, 3.5f)
        line(9.7f, 2.8f, 14.3f, 2.8f)
        line(17.2f, 7.2f, 19.1f, 5.3f)
        line(12f, 13f, 14.9f, 11f)
    }

    private fun alarm() {
        circle(12f, 13f, 7.6f)
        line(12f, 13f, 12f, 8.6f)
        line(12f, 13f, 15.2f, 14.8f)
        path(5.4f, 7f, 2.6f, 3.8f, 1.2f, 6.5f, 4.3f, 8.4f)
        path(18.6f, 7f, 21.4f, 3.8f, 22.8f, 6.5f, 19.7f, 8.4f)
        line(6.7f, 20f, 4.8f, 22.3f)
        line(17.3f, 20f, 19.2f, 22.3f)
    }

    private fun history() {
        circle(12f, 12f, 7.8f)
        line(12f, 12f, 12f, 7.4f)
        line(12f, 12f, 15.2f, 13.7f)
        arc(12f, 12f, 10f, 170f, 100f)
        arrowHead(2.1f, 9.2f, -1.2f, 2.9f)
    }

    private fun hourglass() {
        line(5f, 3.2f, 19f, 3.2f)
        line(5f, 20.8f, 19f, 20.8f)
        path(7f, 3.2f, 7.5f, 8f, 11.2f, 13.4f, 12f, 14.4f, 12.8f, 13.4f, 16.5f, 8f, 17f, 3.2f)
        path(7f, 20.8f, 7.5f, 16f, 11.2f, 10.6f, 12f, 9.6f, 12.8f, 10.6f, 16.5f, 16f, 17f, 20.8f)
        fill(9.5f, 17.5f, 14.5f, 17.5f, 12f, 14f)
    }

    private fun eye() {
        path(2.6f, 12f, 6.8f, 7f, 12f, 5.4f, 17.2f, 7f, 21.4f, 12f, 17.2f, 17f, 12f, 18.6f, 6.8f, 17f, close = true)
        circle(12f, 12f, 2.8f)
        dot(12f, 12f, 1.1f)
    }

    private fun link() {
        arc(8.3f, 8.3f, 3.6f, 20f, 220f)
        arc(15.7f, 15.7f, 3.6f, 200f, 220f)
        line(7.9f, 12.1f, 11.9f, 12.1f)
        line(12.1f, 11.9f, 16.1f, 11.9f)
    }

    private fun openInNew() {
        path(4.3f, 8.5f, 4.3f, 19.7f, 15.5f, 19.7f, 15.5f, 14.5f)
        line(10.2f, 13.8f, 20.3f, 3.7f)
        arrowHead(20.3f, 3.7f, -PI.toFloat() / 4f, 3.2f)
        path(14.1f, 3.6f, 20.4f, 3.6f, 20.4f, 9.9f)
    }

    private fun download() {
        line(12f, 4f, 12f, 15.3f)
        arrowHead(12f, 15.3f, PI.toFloat() / 2f, 4f)
        path(4.6f, 18.2f, 4.6f, 20.2f, 19.4f, 20.2f, 19.4f, 18.2f)
    }

    private fun upload() {
        line(12f, 15.6f, 12f, 4.3f)
        arrowHead(12f, 4.3f, -PI.toFloat() / 2f, 4f)
        path(4.6f, 18.2f, 4.6f, 20.2f, 19.4f, 20.2f, 19.4f, 18.2f)
    }

    private fun repeat() {
        arc(12f, 12f, 7.2f, 35f, 140f)
        arrowHead(6.1f, 7.3f, -2.2f, 3f)
        arc(12f, 12f, 7.2f, 215f, 140f)
        arrowHead(17.9f, 16.7f, 0.94f, 3f)
    }

    private fun play() {
        path(8f, 4.8f, 19.2f, 12f, 8f, 19.2f, close = true)
        fill(9.2f, 6.2f, 17.8f, 12f, 9.2f, 17.8f, alpha = if (filled) 0.3f else 0.14f)
    }

    private fun pause() {
        path(7.2f, 4.8f, 9.8f, 4.8f, 9.8f, 19.2f, 7.2f, 19.2f, close = true)
        path(14.2f, 4.8f, 16.8f, 4.8f, 16.8f, 19.2f, 14.2f, 19.2f, close = true)
    }

    private fun skipNext() {
        path(5f, 5f, 15f, 12f, 5f, 19f, close = true)
        line(18.5f, 5f, 18.5f, 19f)
    }

    private fun coffee() {
        path(4.8f, 8f, 17f, 8f, 16f, 19.4f, 6.4f, 19.4f, close = true)
        arc(17f, 12.4f, 3.1f, -80f, 200f)
        path(8f, 5.5f, 7.2f, 3.2f)
        path(11.4f, 5.6f, 12.2f, 3f)
        path(14.8f, 5.5f, 15.6f, 3.1f)
        line(7f, 21.2f, 16.2f, 21.2f)
    }

    private fun meditation() {
        circle(12f, 5.7f, 2.3f)
        path(12f, 8.2f, 10.2f, 12.6f, 7.2f, 15.7f)
        path(12f, 8.2f, 13.8f, 12.6f, 16.8f, 15.7f)
        path(12f, 11.4f, 7.2f, 14.4f, 4.2f, 18.1f, 12f, 16.8f, 19.8f, 18.1f, 16.8f, 14.4f, close = true)
        path(5f, 20.3f, 9.2f, 18.6f, 12f, 19.2f, 14.8f, 18.6f, 19f, 20.3f)
    }

    private fun lotus() {
        path(12f, 19f, 7f, 15.6f, 5f, 10.4f, 9.2f, 11.6f, 12f, 15.2f)
        path(12f, 19f, 17f, 15.6f, 19f, 10.4f, 14.8f, 11.6f, 12f, 15.2f)
        path(12f, 18.8f, 9.1f, 13f, 12f, 6.8f, 14.9f, 13f, close = true)
        path(4.5f, 17.8f, 8.4f, 17.2f, 12f, 19.6f, 15.6f, 17.2f, 19.5f, 17.8f)
    }

    private fun savings() {
        circle(12f, 12f, 7.6f)
        line(12f, 7.4f, 12f, 16.6f)
        path(9.6f, 9.5f, 12f, 7.6f, 14.2f, 9.5f, 12f, 12f, 9.8f, 14.4f, 12f, 16.3f, 14f, 14.4f)
    }

    private fun ruler() {
        path(2.8f, 9f, 21.2f, 9f, 21.2f, 15f, 2.8f, 15f, close = true)
        line(6f, 9f, 6f, 11.6f)
        line(9.6f, 9f, 9.6f, 12.3f)
        line(13.2f, 9f, 13.2f, 11.6f)
        line(16.8f, 9f, 16.8f, 12.3f)
    }

    private fun dumbbell() {
        line(6f, 12f, 18f, 12f)
        path(3.3f, 8f, 6.2f, 8f, 6.2f, 16f, 3.3f, 16f, close = true)
        path(17.8f, 8f, 20.7f, 8f, 20.7f, 16f, 17.8f, 16f, close = true)
        line(5f, 6.7f, 5f, 17.3f)
        line(19f, 6.7f, 19f, 17.3f)
    }

    private fun book() {
        path(2.8f, 5.2f, 8.5f, 4.4f, 12f, 6.4f, 15.5f, 4.4f, 21.2f, 5.2f, 21.2f, 18.8f, 15.5f, 18.1f, 12f, 20f, 8.5f, 18.1f, 2.8f, 18.8f, close = true)
        line(12f, 6.4f, 12f, 20f)
        line(5.2f, 8.2f, 9.3f, 7.6f)
        line(5.2f, 11.4f, 9.3f, 10.8f)
        line(14.7f, 7.6f, 18.8f, 8.2f)
        line(14.7f, 10.8f, 18.8f, 11.4f)
    }

    private fun droplet() {
        path(12f, 3f, 5.8f, 11.4f, 5.2f, 15.2f, 7.5f, 19.4f, 12f, 20.6f, 16.5f, 19.4f, 18.8f, 15.2f, 18.2f, 11.4f, close = true)
        path(9.4f, 16.4f, 10.2f, 13.8f, 12.4f, 12.6f)
    }

    private fun bed() {
        line(3f, 6f, 3f, 20f)
        line(3f, 12.2f, 21f, 12.2f)
        path(5f, 12.2f, 5f, 9.2f, 10f, 9.2f, 10f, 12.2f)
        path(11f, 12.2f, 11f, 9.2f, 16.4f, 9.2f, 16.4f, 12.2f)
        path(3.5f, 16.8f, 3.5f, 20f, 21f, 20f, 21f, 16.8f)
        circle(7.3f, 7.1f, 2.1f)
    }

    private fun code() {
        path(8.4f, 6.6f, 3.4f, 12f, 8.4f, 17.4f)
        path(15.6f, 6.6f, 20.6f, 12f, 15.6f, 17.4f)
        line(13.7f, 4.8f, 10.3f, 19.2f)
    }

    private fun music() {
        circle(8.2f, 17.7f, 2.8f)
        line(10.9f, 17.4f, 10.9f, 4.6f)
        path(10.9f, 4.6f, 19.1f, 6.5f, 19.1f, 11.2f)
        circle(16.4f, 13.5f, 2.8f)
    }

    private fun cutlery() {
        path(7f, 3f, 4.6f, 9.6f, 7f, 11.2f, 9.4f, 9.6f, 7f, 3f)
        line(7f, 9.2f, 7f, 21f)
        path(16.8f, 3f, 14.6f, 5.4f, 14.6f, 12.8f, 16.8f, 12f, 19f, 12.8f, 19f, 5.4f, close = true)
        line(16.8f, 12.4f, 16.8f, 21f)
    }

    private fun run() {
        circle(16.8f, 4.5f, 2.3f)
        path(13f, 8.2f, 10.4f, 12f, 12.6f, 15.2f)
        path(13f, 8.2f, 16.5f, 11.2f, 20.2f, 9.2f)
        path(12.6f, 15.2f, 8.4f, 19f, 4.2f, 18.2f)
        path(12.6f, 15.2f, 16f, 20.2f)
        path(8.6f, 10.2f, 4.6f, 13.2f)
    }

    private fun medication() {
        path(5f, 18.2f, 14.8f, 6.8f, 18.2f, 9.8f, 8.4f, 21.2f, close = true)
        line(9.9f, 10.9f, 15.2f, 15.6f)
        line(17.8f, 4.5f, 17.8f, 10.5f)
        line(14.8f, 7.5f, 20.8f, 7.5f)
    }

    private fun briefcase() {
        path(3.8f, 8f, 20.2f, 8f, 20.2f, 19.8f, 3.8f, 19.8f, close = true)
        path(9f, 8f, 9f, 4.6f, 15f, 4.6f, 15f, 8f)
        line(3.8f, 13f, 20.2f, 13f)
        line(12f, 12f, 12f, 15.6f)
    }

    private fun school() {
        path(12f, 4f, 21.2f, 8.4f, 12f, 13f, 2.8f, 8.4f, close = true)
        path(6f, 10.6f, 6f, 15.8f, 12f, 19.2f, 18f, 15.8f, 18f, 10.6f)
        line(20f, 9.6f, 20f, 15.2f)
    }

    private fun head() {
        path(13f, 21f, 8f, 21f, 5.4f, 16.8f, 5.6f, 11.2f, 8.2f, 5.6f, 13.6f, 3.2f, 18f, 5.4f, 19.4f, 10f)
        path(19.4f, 10f, 16.2f, 12.2f, 16.6f, 15.4f, 14.2f, 15.8f)
        path(10.3f, 9f, 12.5f, 7.8f, 14.2f, 9.6f, 12.2f, 11.6f, 10.4f, 13.2f)
        dot(11.2f, 17.5f, 0.8f)
        dot(13.6f, 18.2f, 0.8f)
    }

    private fun wallpaper() {
        path(3.8f, 4.4f, 20.2f, 4.4f, 20.2f, 19.6f, 3.8f, 19.6f, close = true)
        circle(8f, 9f, 1.8f)
        path(4.5f, 17.5f, 9.2f, 12f, 12.4f, 15.2f, 15f, 12.6f, 19.5f, 17.4f)
    }

    private fun bell() {
        path(12f, 3.2f, 6.8f, 6.2f, 5.4f, 13.4f, 4.2f, 16.6f, 19.8f, 16.6f, 18.6f, 13.4f, 17.2f, 6.2f, close = true)
        path(9.6f, 19f, 10.3f, 21f, 12f, 21.8f, 13.7f, 21f, 14.4f, 19f)
        line(12f, 2.2f, 12f, 3.5f)
    }

    private fun filter() {
        line(4f, 7f, 20f, 7f)
        line(7f, 12f, 17f, 12f)
        line(10f, 17f, 14f, 17f)
    }

    private fun bolt() {
        path(13.4f, 2.6f, 5.4f, 13.4f, 11.2f, 13.4f, 9.6f, 21.4f, 18.4f, 9.8f, 12.4f, 9.8f, close = true)
        fill(12f, 4.8f, 8.4f, 12f, 11.2f, 12f, 10.7f, 17.5f, 15.6f, 11.2f, 12.3f, 11.2f)
    }

    private fun dice() {
        path(4.2f, 4.2f, 19.8f, 4.2f, 19.8f, 19.8f, 4.2f, 19.8f, close = true)
        dot(8.2f, 8.2f, 1.1f)
        dot(12f, 12f, 1.1f)
        dot(15.8f, 15.8f, 1.1f)
    }

    private fun copy() {
        path(8.2f, 3.8f, 20.2f, 3.8f, 20.2f, 15.8f, 8.2f, 15.8f, close = true)
        path(4f, 8f, 4f, 20f, 16f, 20f, 16f, 16f)
    }

    private fun gamepad() {
        path(2.8f, 10f, 3.4f, 17.6f, 5.3f, 20.2f, 8f, 18f, 16f, 18f, 18.7f, 20.2f, 20.6f, 17.6f, 21.2f, 10f)
        path(2.8f, 10f, 7f, 5.2f, 12f, 6.6f, 17f, 5.2f, 21.2f, 10f)
        line(7.2f, 11.4f, 10.2f, 11.4f)
        line(8.7f, 9.9f, 8.7f, 12.9f)
        dot(15.6f, 10.3f, 1.05f)
        dot(18f, 12.6f, 1.05f)
    }

    private fun battery() {
        path(3.2f, 7f, 17.8f, 7f, 17.8f, 17f, 3.2f, 17f, close = true)
        path(18.2f, 9.6f, 21f, 9.6f, 21f, 14.4f, 18.2f, 14.4f)
        line(7.4f, 9.5f, 7.4f, 14.5f)
        dot(7.4f, 16f, 0.9f)
    }
}
