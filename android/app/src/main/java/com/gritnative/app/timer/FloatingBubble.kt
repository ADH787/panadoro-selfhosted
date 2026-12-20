package com.gritnative.app.timer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.gritnative.app.AppForeground
import com.gritnative.app.MainActivity
import com.gritnative.app.R
import com.gritnative.app.data.AppSettings
import com.gritnative.app.data.Store
import com.gritnative.app.data.StoreRepository
import com.gritnative.app.data.computeSecondsLeft
import com.gritnative.app.data.formatClock
import com.gritnative.app.ui.Aod
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the floating bubble needs to paint one frame of the timer. */
internal data class BubbleData(
    val text: String,
    /** Remaining fraction of the phase, matching the in-app ring. */
    val progress: Float,
    val running: Boolean,
    val breakPhase: Boolean,
    val theme: BubbleThemePalette,
    val tagAccent: String,
    val tagColor: String
)

/**
 * Owns the system overlay window for the floating timer bubble.
 *
 * The window is a chat-head style circle docked to the left or right edge.
 * A tap opens it into a pill with play/pause and skip; dragging lets it follow
 * the finger and release-snaps it to the nearest edge. Only the timer service
 * calls into this object, and every window operation is marshalled to main.
 */
object FloatingBubbleWindow {
    private const val TAG = "PanadoroBubble"
    private const val PREFS = "grit_floating_bubble"
    private const val PREF_LEFT = "dock_left"
    private const val PREF_Y = "dock_y_fraction"
    private const val DEFAULT_Y_FRACTION = 0.58f

    private val main = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var bubbleView: FloatingBubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private var bounds: ScreenBounds? = null

    private var dockLeft = false
    private var yFraction = DEFAULT_Y_FRACTION
    private var expanded = false

    private var snapAnimator: ValueAnimator? = null
    // Old bubble/pill windows kept for a frame after a state handoff so the
    // new window is on screen before the old one leaves — no blank flash.
    private val retiredViews = mutableListOf<FloatingBubbleView>()

    // The X target that appears at bottom center while the bubble is dragged.
    private var dismissView: BubbleDismissTargetView? = null
    private var dismissCenterX = 0f
    private var dismissCenterY = 0f
    private var dismissThresholdPx = 0f

    // Drag bookkeeping for the collapsed bubble. All values are raw screen px.
    private var dragDownRawX = 0f
    private var dragDownRawY = 0f
    private var dragStartX = 0
    private var dragStartY = 0

    /**
     * True while the overlay should be alive: the setting is on, Android has
     * granted "display over other apps", and a phase is running or paused
     * partway through (so the pill's play button can resume it).
     */
    fun isWanted(
        context: Context,
        store: Store = StoreRepository.currentStore,
        settings: AppSettings = StoreRepository.currentSettings
    ): Boolean {
        if (!settings.floatingBubble) return false
        if (!Settings.canDrawOverlays(context)) return false
        val timer = store.timer ?: return false
        return timer.running || timer.accumulatedSec > 0.0
    }

    /**
     * Pushes fresh timer data into the overlay. Safe to call from the timer
     * service's background loop; the snapshot is taken before hopping to main.
     */
    fun sync(
        context: Context,
        store: Store = StoreRepository.currentStore,
        settings: AppSettings = StoreRepository.currentSettings
    ) {
        val app = context.applicationContext
        val timer = store.timer
        val data = if (isWanted(app, store, settings) && timer != null) {
            val remaining = computeSecondsLeft(timer)
            val total = timer.durationSec.coerceAtLeast(1).toFloat()
            val tag = store.tags.firstOrNull { it.id == timer.tagId }
            BubbleData(
                text = formatClock(remaining),
                progress = (remaining / total).coerceIn(0f, 1f),
                running = timer.running,
                breakPhase = timer.phase != "focus",
                theme = BubbleTheme.get(app),
                tagAccent = tag?.accent ?: "primary",
                tagColor = tag?.color.orEmpty()
            )
        } else {
            null
        }
        onMain { applyState(app, data) }
    }

    /** Removes the overlay immediately (the service is stopping or destroyed). */
    fun dismiss() {
        onMain { removeWindow() }
    }

    /** Re-docks the bubble after a rotation or any other display-size change. */
    fun onConfigurationChanged(context: Context) {
        val app = context.applicationContext
        onMain { refreshBounds(app) }
    }

    private fun applyState(app: Context, data: BubbleData?) {
        if (data == null ||
            // The bubble is for other apps: while Panadoro itself is on screen
            // the in-app timer owns the countdown, so the overlay stays hidden.
            AppForeground.isForeground ||
            Aod.active ||
            AodOverlayWindow.isShowing ||
            CompletionAlarm.active.value != null ||
            !Settings.canDrawOverlays(app)
        ) {
            removeWindow()
            return
        }
        val view = bubbleView
        if (view == null) {
            attachWindow(app, data)
        } else {
            view.setBubbleData(data)
            refreshBounds(app)
        }
    }

    private fun attachWindow(app: Context, data: BubbleData) {
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        dockLeft = prefs.getBoolean(PREF_LEFT, false)
        yFraction = prefs.getFloat(PREF_Y, DEFAULT_Y_FRACTION).coerceIn(0f, 1f)

        val screen = readBounds(app, wm)
        bounds = screen
        windowManager = wm

        val view = FloatingBubbleView(app).apply {
            setDockSide(dockLeft)
            setBubbleData(data, force = true)
            listener = bubbleListener
        }
        val width = view.bubbleWindowWidth
        val height = view.windowHeight
        val lp = overlayParams(
            width,
            height,
            if (dockLeft) screen.safeLeft else screen.safeRight - width,
            yFor(screen, height, yFraction),
            "Panadoro timer bubble"
        )
        bubbleView = view
        params = lp
        expanded = false
        runCatching { wm.addView(view, lp) }
            .onFailure {
                Log.w(TAG, "Could not add the floating timer bubble", it)
                bubbleView = null
                params = null
                windowManager = null
                bounds = null
            }
    }

    private fun overlayParams(
        width: Int,
        height: Int,
        posX: Int,
        posY: Int,
        title: String,
        extraFlags: Int = 0
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                extraFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = posX
            y = posY
            setTitle(title)
        }
    }

    private fun removeWindow() {
        removeDismissTarget()
        snapAnimator?.cancel()
        snapAnimator = null
        val wm = windowManager
        if (retiredViews.isNotEmpty()) {
            retiredViews.forEach { retired ->
                retired.stopAnimations()
                runCatching { wm?.removeView(retired) }
            }
            retiredViews.clear()
        }
        val view = bubbleView ?: return
        bubbleView = null
        params = null
        bounds = null
        windowManager = null
        expanded = false
        view.stopAnimations()
        runCatching { wm?.removeView(view) }
            .onFailure { Log.w(TAG, "Could not remove the floating timer bubble", it) }
    }

    private fun refreshBounds(app: Context) {
        val wm = windowManager ?: return
        val fresh = readBounds(app, wm)
        if (fresh == bounds) return
        bounds = fresh
        // A rotation mid-drag moves the dismiss target; the next drag event
        // brings it back centred on the new screen.
        removeDismissTarget()
        val view = bubbleView ?: return
        val lp = params ?: return
        val width = lp.width
        lp.x = if (dockLeft) fresh.safeLeft else fresh.safeRight - width
        lp.y = yFor(fresh, lp.height, yFraction)
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun readBounds(app: Context, wm: WindowManager): ScreenBounds {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val rect = metrics.bounds
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val safeLeft = rect.left + insets.left
            val safeRight = max(safeLeft + 1, rect.right - insets.right)
            val safeTop = rect.top + insets.top
            val safeBottom = max(safeTop + 1, rect.bottom - insets.bottom)
            return ScreenBounds(safeLeft, safeTop, safeRight, safeBottom)
        }
        @Suppress("DEPRECATION")
        val dm = DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
        val res = app.resources
        val statusId = res.getIdentifier("status_bar_height", "dimen", "android")
        val status = if (statusId > 0) res.getDimensionPixelSize(statusId) else 0
        val landscape = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val navId = res.getIdentifier(
            if (landscape) "navigation_bar_height_landscape" else "navigation_bar_height",
            "dimen",
            "android"
        )
        val nav = if (navId > 0) res.getDimensionPixelSize(navId) else 0
        return if (landscape) {
            ScreenBounds(0, status, max(1, dm.widthPixels - nav), dm.heightPixels)
        } else {
            ScreenBounds(0, status, dm.widthPixels, max(status + 1, dm.heightPixels - nav))
        }
    }

    private fun yFor(screen: ScreenBounds, height: Int, fraction: Float): Int {
        val travel = max(0, screen.safeBottom - screen.safeTop - height)
        return screen.safeTop + (fraction.coerceIn(0f, 1f) * travel).roundToInt()
    }

    private fun fractionFor(y: Int, screen: ScreenBounds, height: Int): Float {
        val travel = max(0, screen.safeBottom - screen.safeTop - height)
        if (travel == 0) return 0f
        return ((y - screen.safeTop).toFloat() / travel).coerceIn(0f, 1f)
    }

    private fun saveDock(app: Context) {
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_LEFT, dockLeft)
            .putFloat(PREF_Y, yFraction)
            .apply()
    }

    /**
     * Swaps the round bubble for a fresh pill-width window at the same edge
     * anchor and grows the pill inside that fixed window. The old bubble stays
     * underneath for a frame, so the window resize can never make the bubble
     * jump inward and snap back while the click is expanding it.
     */
    private fun expand() {
        val oldView = bubbleView ?: return
        val oldParams = params ?: return
        val wm = windowManager ?: return
        val screen = bounds ?: return
        if (expanded) return
        snapAnimator?.cancel()
        snapAnimator = null
        val width = oldView.pillWindowWidth
        val height = oldView.windowHeight
        val posX = if (dockLeft) screen.safeLeft else screen.safeRight - width
        val posY = oldParams.y.coerceIn(screen.safeTop, max(screen.safeTop, screen.safeBottom - height))
        val pill = FloatingBubbleView(oldView.context).apply {
            setDockSide(dockLeft)
            setBubbleData(oldView.snapshotData(), force = true)
            listener = bubbleListener
        }
        val lp = overlayParams(width, height, posX, posY, "Panadoro timer bubble")
        runCatching { wm.addView(pill, lp) }
            .onSuccess {
                retireView(oldView, wm)
                bubbleView = pill
                params = lp
                expanded = true
                pill.setExpanded(true, animate = true)
            }
            .onFailure { Log.w(TAG, "Could not expand the timer bubble", it) }
    }

    private fun collapse(animated: Boolean) {
        if (!expanded) return
        expanded = false
        snapAnimator?.cancel()
        snapAnimator = null
        removeDismissTarget()
        val view = bubbleView ?: return
        if (animated) {
            view.setExpanded(false, animate = true)
        } else {
            swapToBubbleWindow()
        }
    }

    /**
     * Replaces the pill-width window with a fresh round bubble window once the
     * shrink animation has finished. Both draw the identical bubble on the
     * edge for a frame, so the handoff has no jump or gap.
     */
    private fun swapToBubbleWindow() {
        val oldView = bubbleView ?: return
        val oldParams = params ?: return
        val wm = windowManager ?: return
        val screen = bounds ?: return
        val width = oldView.bubbleWindowWidth
        val height = oldView.windowHeight
        val posX = if (dockLeft) screen.safeLeft else screen.safeRight - width
        val posY = oldParams.y.coerceIn(screen.safeTop, max(screen.safeTop, screen.safeBottom - height))
        val bubble = FloatingBubbleView(oldView.context).apply {
            setDockSide(dockLeft)
            setBubbleData(oldView.snapshotData(), force = true)
            listener = bubbleListener
        }
        val lp = overlayParams(width, height, posX, posY, "Panadoro timer bubble")
        runCatching { wm.addView(bubble, lp) }
            .onSuccess {
                retireView(oldView, wm)
                bubbleView = bubble
                params = lp
                expanded = false
            }
            .onFailure { Log.w(TAG, "Could not collapse the timer bubble", it) }
    }

    private fun retireView(view: FloatingBubbleView, wm: WindowManager) {
        retiredViews.add(view)
        view.listener = null
        view.stopAnimations()
        main.postDelayed({
            if (retiredViews.remove(view)) {
                view.stopAnimations()
                runCatching { wm.removeView(view) }
            }
        }, 48L)
    }

    private fun snapToEdge(targetLeft: Boolean) {
        val view = bubbleView ?: return
        val lp = params ?: return
        val wm = windowManager ?: return
        val screen = bounds ?: return
        val targetX = if (targetLeft) screen.safeLeft else screen.safeRight - lp.width
        val startX = lp.x
        snapAnimator?.cancel()
        if (startX == targetX) {
            snapAnimator = null
            return
        }
        val animator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 190L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                val current = params ?: return@addUpdateListener
                current.x = anim.animatedValue as Int
                runCatching { wm.updateViewLayout(view, current) }
            }
        }
        snapAnimator = animator
        animator.start()
    }

    /** Shows the chat-head X target at bottom center while a drag is active. */
    private fun showDismissTarget() {
        if (dismissView != null) return
        val view = bubbleView ?: return
        val wm = windowManager ?: return
        val screen = bounds ?: return
        val target = BubbleDismissTargetView(view.context)
        val size = target.windowSize
        val density = view.resources.displayMetrics.density
        val lp = overlayParams(
            size,
            size,
            (screen.safeLeft + screen.safeRight) / 2 - size / 2,
            max(screen.safeTop, screen.safeBottom - size - (10f * density).roundToInt()),
            "Panadoro bubble dismiss target",
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        )
        runCatching { wm.addView(target, lp) }
            .onSuccess {
                dismissView = target
                dismissCenterX = lp.x + size / 2f
                dismissCenterY = lp.y + size / 2f
                dismissThresholdPx = 46f * density
            }
            .onFailure {
                target.stop()
                Log.w(TAG, "Could not add the bubble dismiss target", it)
            }
    }

    private fun removeDismissTarget() {
        val target = dismissView ?: return
        val wm = windowManager
        dismissView = null
        target.stop()
        runCatching { wm?.removeView(target) }
    }

    private fun isOverDismissTarget(lp: WindowManager.LayoutParams): Boolean {
        if (dismissView == null) return false
        val cx = lp.x + lp.width / 2f
        val cy = lp.y + lp.height / 2f
        return hypot(cx - dismissCenterX, cy - dismissCenterY) <= dismissThresholdPx
    }

    private val bubbleListener = object : FloatingBubbleView.Listener {
        override fun onExpandRequested() {
            expand()
        }

        override fun onCollapseRequested() {
            collapse(animated = true)
        }

        override fun onToggleRequested() {
            collapse(animated = true)
            StoreRepository.ensureTimer()
            StoreRepository.toggleTimer()
        }

        override fun onSkipRequested() {
            collapse(animated = true)
            StoreRepository.skipTimer()
        }

        override fun onCollapseAnimationEnd() {
            if (!expanded) swapToBubbleWindow()
        }

        override fun onOpenAppRequested() {
            val view = bubbleView ?: return
            removeDismissTarget()
            val intent = Intent(view.context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching { view.context.startActivity(intent) }
                .onFailure { Log.w(TAG, "Could not open Panadoro from the bubble", it) }
        }

        override fun onBubbleTouchDown(rawX: Float, rawY: Float) {
            val view = bubbleView ?: return
            val lp = params ?: return
            // Never start a drag against the old pill frame while the window is
            // still shrinking back to a bubble.
            if (lp.width != view.bubbleWindowWidth) return
            snapAnimator?.cancel()
            snapAnimator = null
            dragDownRawX = rawX
            dragDownRawY = rawY
            dragStartX = lp.x
            dragStartY = lp.y
        }

        override fun onBubbleDrag(rawX: Float, rawY: Float) {
            val view = bubbleView ?: return
            val lp = params ?: return
            val wm = windowManager ?: return
            val screen = bounds ?: return
            if (lp.width != view.bubbleWindowWidth) return
            showDismissTarget()
            val width = lp.width
            val height = lp.height
            lp.x = (dragStartX + (rawX - dragDownRawX)).roundToInt()
                .coerceIn(screen.safeLeft, max(screen.safeLeft, screen.safeRight - width))
            lp.y = (dragStartY + (rawY - dragDownRawY)).roundToInt()
                .coerceIn(screen.safeTop, max(screen.safeTop, screen.safeBottom - height))
            runCatching { wm.updateViewLayout(view, lp) }
            dismissView?.setArmed(isOverDismissTarget(lp))
        }

        override fun onBubbleRelease(velocityX: Float, wasTap: Boolean) {
            val view = bubbleView ?: return
            val lp = params ?: return
            val screen = bounds ?: return
            if (lp.width != view.bubbleWindowWidth) {
                removeDismissTarget()
                return
            }
            // Dropping the bubble on the bottom-center X dismisses it and turns
            // the floating-bubble option off until it is switched on again.
            if (isOverDismissTarget(lp)) {
                removeDismissTarget()
                removeWindow()
                StoreRepository.setFloatingBubble(false)
                return
            }
            removeDismissTarget()
            val screenCenter = (screen.safeLeft + screen.safeRight) / 2f
            val viewCenter = lp.x + lp.width / 2f
            val flingThreshold = max(500f * view.resources.displayMetrics.density, 1f)
            dockLeft = if (abs(velocityX) > flingThreshold) {
                velocityX < 0f
            } else {
                viewCenter < screenCenter
            }
            yFraction = fractionFor(lp.y, screen, lp.height)
            saveDock(view.context)
            view.setDockSide(dockLeft)
            if (!wasTap) snapToEdge(dockLeft)
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            main.post(block)
        }
    }

    private data class ScreenBounds(
        val safeLeft: Int,
        val safeTop: Int,
        val safeRight: Int,
        val safeBottom: Int
    )
}

/**
 * The bottom-center X that fades in while the bubble is being dragged. It is
 * a separate, non-touchable overlay window so the bubble can travel anywhere
 * on the screen; the bubble window keeps receiving the drag events and turns
 * this target "armed" when the bubble hovers over it.
 */
@SuppressLint("ViewConstructor")
internal class BubbleDismissTargetView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    val windowSize: Int = dp(68f).roundToInt()
    private val circleRadius = dp(26f)
    private val crossHalf = dp(6.5f)
    private val crossStroke = dp(3.4f)

    private val theme = BubbleTheme.get(context)
    private val bgColor = if (theme.panadoro) COLOR_RED else theme.error
    private val fgColor = if (theme.panadoro) COLOR_CREAM else theme.onError

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var appear = 0f
    private var appearAnimator: ValueAnimator? = null
    private var armed = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 160L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                appear = it.animatedValue as Float
                invalidate()
            }
        }
        appearAnimator = animator
        animator.start()
    }

    fun setArmed(value: Boolean) {
        if (armed == value) return
        armed = value
        invalidate()
    }

    fun stop() {
        val running = appearAnimator
        appearAnimator = null
        running?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val t = appear.coerceIn(0f, 1f)
        val alpha = (t * 255f).roundToInt().coerceIn(0, 255)
        val scale = (0.72f + 0.28f * t) * (if (armed) 1.16f else 1f)

        bgPaint.color = if (armed) blend(bgColor, fgColor, 0.15f) else bgColor
        bgPaint.alpha = alpha
        canvas.drawCircle(cx, cy, circleRadius * scale, bgPaint)

        val arm = crossHalf * scale
        crossPaint.color = fgColor
        crossPaint.alpha = alpha
        crossPaint.strokeWidth = crossStroke * scale
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, crossPaint)
        canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, crossPaint)
    }

    private companion object {
        const val COLOR_RED = 0xFFEF4B33.toInt()
        const val COLOR_CREAM = 0xFFFFF0D8.toInt()

        fun blend(from: Int, to: Int, amount: Float): Int {
            val t = amount.coerceIn(0f, 1f)
            return Color.rgb(
                (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt(),
                (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt(),
                (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
            )
        }
    }
}

/**
 * Draws the bubble and pill and turns touches into drag, dock, expand and
 * button events. Kept as a plain View so the overlay has no Compose/lifecycle
 * dependencies and stays cheap while another app is in front.
 */
@SuppressLint("ViewConstructor")
internal class FloatingBubbleView(context: Context) : View(context) {

    interface Listener {
        fun onExpandRequested()
        fun onCollapseRequested()
        fun onToggleRequested()
        fun onSkipRequested()
        fun onCollapseAnimationEnd()
        fun onOpenAppRequested()
        fun onBubbleTouchDown(rawX: Float, rawY: Float)
        fun onBubbleDrag(rawX: Float, rawY: Float)
        fun onBubbleRelease(velocityX: Float, wasTap: Boolean)
    }

    private enum class Hit { NONE, RING, PLAY, SKIP }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics
    )

    // Window geometry. The 4 dp inset keeps the circle clear of the touch
    // window's edge and gives it a little breathing room from the screen side.
    val bubbleWindowWidth: Int = dp(68f).roundToInt()
    val windowHeight: Int = dp(68f).roundToInt()
    val pillWindowWidth: Int = dp(168f).roundToInt()
    private val pad = dp(4f)
    private val visualHeight = dp(60f)
    private val ringOffset = dp(34f)
    private val playOffset = dp(84f)
    private val skipOffset = dp(132f)
    private val buttonRadius = dp(20f)

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val doubleTapSlop = touchSlop * 2.4f
    private val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = loadTimeTypeface(context)
    }
    private val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()
    private val iconPath = Path()
    private val ringTrackPath = Path()
    private val ringArcPath = Path()

    private var data = BubbleData(
        "25:00", 1f, false, false,
        BubbleTheme.get(context), "primary", ""
    )
    private var dockLeft = false

    private var expanded = false
    private var expandAnim = 0f
    private var expandAnimator: ValueAnimator? = null

    // 0 = calm round ring (paused), 1 = wavy squiggle (running). It morphs
    // between the two over 420 ms, matching the focus stage's ring.
    private var waveAmount = 0f
    private var waveAnimator: ValueAnimator? = null

    // Collapsed-bubble gesture state.
    private var collapsedDownRawX = 0f
    private var collapsedDownRawY = 0f
    private var dragging = false
    private var bubblePressed = false
    private var velocityTracker: VelocityTracker? = null
    // Touches are swallowed while the pill shrinks back to a bubble so a second
    // tap cannot start a drag against the stale pill frame and make it twitch.
    private var suppressGesture = false
    private var pendingSingleTap = false
    private var secondTapCandidate = false
    private var lastTapUpTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private val singleTapRunnable = Runnable {
        if (!pendingSingleTap) return@Runnable
        pendingSingleTap = false
        if (!expanded) listener?.onExpandRequested()
    }

    // Expanded-pill press state.
    private var downHit = Hit.NONE
    private var pressedHit = Hit.NONE

    init {
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun snapshotData(): BubbleData = data

    fun setDockSide(left: Boolean) {
        if (dockLeft == left) return
        dockLeft = left
        invalidate()
    }

    fun setBubbleData(value: BubbleData, force: Boolean = false) {
        if (!force && data == value) return
        val runningChanged = data.running != value.running
        data = value
        contentDescription = buildContentDescription(value)
        if (force) {
            waveAnimator?.cancel()
            waveAnimator = null
            waveAmount = if (value.running) 1f else 0f
        } else if (runningChanged) {
            animateWave(if (value.running) 1f else 0f)
        }
        invalidate()
    }

    private fun animateWave(target: Float) {
        val from = waveAmount
        val previous = waveAnimator
        waveAnimator = null
        previous?.cancel()
        if (from == target) return
        val animator = ValueAnimator.ofFloat(from, target).apply {
            duration = 420L
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener {
                waveAmount = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animation !== waveAnimator) return
                    waveAmount = target
                    waveAnimator = null
                    invalidate()
                }
            })
        }
        waveAnimator = animator
        animator.start()
    }

    /** True while the pill is shrinking back to the round bubble. */
    val isCollapsing: Boolean get() = expandAnimator != null && !expanded

    fun setExpanded(expanded: Boolean, animate: Boolean) {
        this.expanded = expanded
        contentDescription = buildContentDescription(data)
        cancelPendingTap()
        secondTapCandidate = false
        downHit = Hit.NONE
        pressedHit = Hit.NONE
        bubblePressed = false
        val from = expandAnim
        val to = if (expanded) 1f else 0f
        // Detach first: cancelling an animator fires onAnimationEnd, and the
        // old animation must never resize the window or finish the new state.
        val previous = expandAnimator
        expandAnimator = null
        previous?.cancel()
        if (!animate || from == to) {
            expandAnim = to
            invalidate()
            return
        }
        val animator = ValueAnimator.ofFloat(from, to).apply {
            duration = if (expanded) 190L else 145L
            interpolator = DecelerateInterpolator(1.7f)
            addUpdateListener {
                expandAnim = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animation !== expandAnimator) return
                    expandAnim = to
                    expandAnimator = null
                    invalidate()
                    if (!this@FloatingBubbleView.expanded) {
                        listener?.onCollapseAnimationEnd()
                    }
                }
            })
        }
        expandAnimator = animator
        animator.start()
    }

    fun stopAnimations() {
        val running = expandAnimator
        expandAnimator = null
        running?.cancel()
        val wave = waveAnimator
        waveAnimator = null
        wave?.cancel()
        cancelPendingTap()
        secondTapCandidate = false
        suppressGesture = false
        recycleVelocity()
    }

    private fun cancelPendingTap() {
        pendingSingleTap = false
        removeCallbacks(singleTapRunnable)
    }

    private fun buildContentDescription(value: BubbleData): String {
        val phase = if (value.breakPhase) "Break" else "Focus"
        val state = if (value.running) "running" else "paused"
        return if (expanded) {
            "Timer ${value.text}, $phase $state. Play or pause, skip, or tap the timer to collapse."
        } else {
            "Timer ${value.text}, $phase $state. Tap to show controls, double tap to open Panadoro, drag to move."
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimations()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rawColors = styleFor(data)
        val colors = if (!expanded && bubblePressed) {
            rawColors.copy(background = blend(rawColors.background, rawColors.primaryButton, 0.14f))
        } else {
            rawColors
        }
        val w = width.toFloat()
        if (w <= 0f) return
        val t = expandAnim.coerceIn(0f, 1f)
        val circleWidth = visualHeight
        val pillVisualWidth = pillWindowWidth - pad * 2f
        val visualWidth = circleWidth + (pillVisualWidth - circleWidth) * t
        val pillLeft: Float
        val pillRight: Float
        if (dockLeft) {
            pillLeft = pad
            pillRight = pad + visualWidth
        } else {
            pillRight = w - pad
            pillLeft = pillRight - visualWidth
        }
        val pillTop = pad
        val pillBottom = pad + visualHeight
        val centerY = pillTop + visualHeight / 2f

        drawCapsule(canvas, pillLeft, pillTop, pillRight, pillBottom, colors)
        drawTimerRing(canvas, w, centerY, t, colors, data)

        val buttonT = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (buttonT > 0f) {
            val alpha = (buttonT * 255f).roundToInt().coerceIn(0, 255)
            val playCx = if (dockLeft) playOffset else w - playOffset
            val skipCx = if (dockLeft) skipOffset else w - skipOffset
            val scale = 0.62f + 0.38f * buttonT
            drawPlayPause(canvas, playCx, centerY, colors, data.running, scale, alpha,
                pressedHit == Hit.PLAY)
            drawSkip(canvas, skipCx, centerY, colors, scale, alpha, pressedHit == Hit.SKIP)
        }
    }

    private fun drawCapsule(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        colors: BubbleStyle
    ) {
        val radius = (bottom - top) / 2f
        // A flat, clean chat head over any wallpaper — no outline or shadow.
        bgPaint.color = colors.background
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, bgPaint)
    }

    private fun drawTimerRing(
        canvas: Canvas,
        viewWidth: Float,
        centerY: Float,
        t: Float,
        colors: BubbleStyle,
        content: BubbleData
    ) {
        val cx = if (dockLeft) ringOffset else viewWidth - ringOffset
        // Leave a little pocket inside the ink rim for the wavy ring to
        // ripple in and out of without touching the capsule outline.
        val radius = lerp(dp(22.8f), dp(17f), t)
        val stroke = lerp(dp(4.8f), dp(4.2f), t)
        val maxAmplitude = lerp(dp(1.35f), dp(0.95f), t)
        val amplitude = maxAmplitude * waveAmount
        val progress = content.progress.coerceIn(0f, 1f)
        val sweep = 360f * progress

        trackPaint.strokeWidth = stroke
        trackPaint.color = withAlpha(colors.content, 0.22f)
        if (amplitude > 0.03f) {
            // A loose seven-wave squiggle anchored at twelve o'clock, matching
            // the focus stage's ring: the wave doesn't crawl, the draining
            // arc trims it. Fewer waves than the huge stage ring keep it airy
            // at bubble size.
            wavyArcPath(ringTrackPath, cx, centerY, radius, amplitude, 360f)
            canvas.drawPath(ringTrackPath, trackPaint)
            if (progress > 0.0005f) {
                ringPaint.strokeWidth = stroke
                ringPaint.color = colors.ring
                wavyArcPath(ringArcPath, cx, centerY, radius, amplitude, sweep)
                canvas.drawPath(ringArcPath, ringPaint)
            }
        } else {
            canvas.drawCircle(cx, centerY, radius, trackPaint)
            if (progress > 0.001f) {
                ringPaint.strokeWidth = stroke
                ringPaint.color = colors.ring
                arcRect.set(cx - radius, centerY - radius, cx + radius, centerY + radius)
                canvas.drawArc(arcRect, -90f, sweep, false, ringPaint)
            }
        }

        val maxTextSize = lerp(sp(13.5f), sp(11.5f), t)
        val innerWidth = ((radius - stroke / 2f) * 2f - dp(4.5f) - maxAmplitude * 2f).coerceAtLeast(dp(8f))
        textPaint.textSize = maxTextSize
        val measured = textPaint.measureText(content.text)
        if (measured > innerWidth) {
            textPaint.textSize = max(sp(7.5f), maxTextSize * innerWidth / measured)
        }
        textPaint.color = colors.content
        val metrics = textPaint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(content.text, cx, baseline, textPaint)
    }

    /** Same parametric wave as the focus stage's [LiveWavyRing]. */
    private fun wavyArcPath(
        path: Path,
        cx: Float,
        cy: Float,
        radius: Float,
        amplitude: Float,
        sweepDegrees: Float
    ) {
        path.reset()
        if (sweepDegrees <= 0f) return
        val steps = (sweepDegrees * 0.7f).roundToInt().coerceAtLeast(3)
        for (index in 0..steps) {
            val arcDegrees = sweepDegrees * index / steps
            val theta = Math.toRadians(-90.0 + arcDegrees)
            val ripple = (sin(arcDegrees * Math.PI / 180.0 * WAVES) * amplitude).toFloat()
            val r = radius + ripple
            val x = cx + (r * cos(theta)).toFloat()
            val y = cy + (r * sin(theta)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }

    private fun drawPlayPause(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        colors: BubbleStyle,
        running: Boolean,
        scale: Float,
        alpha: Int,
        pressed: Boolean
    ) {
        val pressedScale = if (pressed) 0.9f else 1f
        val radius = buttonRadius * scale * pressedScale
        buttonPaint.color = colors.primaryButton
        buttonPaint.alpha = alpha
        canvas.drawCircle(cx, cy, radius, buttonPaint)

        val s = scale * pressedScale
        iconPaint.color = colors.onPrimaryButton
        iconPaint.alpha = alpha
        iconPaint.style = Paint.Style.FILL
        if (running) {
            val barWidth = dp(4.5f) * s
            val barHeight = dp(15f) * s
            val gap = dp(4.8f) * s
            val corner = dp(1.8f) * s
            val top = cy - barHeight / 2f
            val bottom = cy + barHeight / 2f
            canvas.drawRoundRect(
                cx - gap / 2f - barWidth, top, cx - gap / 2f, bottom,
                corner, corner, iconPaint
            )
            canvas.drawRoundRect(
                cx + gap / 2f, top, cx + gap / 2f + barWidth, bottom,
                corner, corner, iconPaint
            )
        } else {
            val left = cx - dp(4.2f) * s
            val right = cx + dp(6.8f) * s
            val half = dp(7f) * s
            iconPath.reset()
            iconPath.moveTo(left, cy - half)
            iconPath.lineTo(right, cy)
            iconPath.lineTo(left, cy + half)
            iconPath.close()
            canvas.drawPath(iconPath, iconPaint)
            // A round-joined stroke of the same colour softens the triangle's
            // corners so it matches the hand-cut controls in the app.
            iconPaint.style = Paint.Style.STROKE
            iconPaint.strokeWidth = dp(2.4f) * s
            canvas.drawPath(iconPath, iconPaint)
        }
    }

    private fun drawSkip(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        colors: BubbleStyle,
        scale: Float,
        alpha: Int,
        pressed: Boolean
    ) {
        val pressedScale = if (pressed) 0.9f else 1f
        val s = scale * pressedScale
        val radius = buttonRadius * s
        val opacity = if (pressed) 0.28f else 0.17f
        buttonPaint.color = colors.content
        buttonPaint.alpha = (alpha * opacity).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius, buttonPaint)

        iconPaint.color = colors.content
        iconPaint.alpha = alpha
        iconPaint.style = Paint.Style.FILL
        val half = dp(6.4f) * s
        iconPath.reset()
        iconPath.moveTo(cx - dp(6.3f) * s, cy - half)
        iconPath.lineTo(cx + dp(3.2f) * s, cy)
        iconPath.lineTo(cx - dp(6.3f) * s, cy + half)
        iconPath.close()
        canvas.drawPath(iconPath, iconPaint)
        iconPaint.style = Paint.Style.STROKE
        iconPaint.strokeWidth = dp(2.1f) * s
        canvas.drawPath(iconPath, iconPaint)

        iconPaint.style = Paint.Style.FILL
        val barLeft = cx + dp(4.7f) * s
        val barRight = cx + dp(7.5f) * s
        val radiusBar = dp(1.3f) * s
        canvas.drawRoundRect(
            barLeft, cy - half, barRight, cy + half,
            radiusBar, radiusBar, iconPaint
        )
    }

    private fun styleFor(value: BubbleData): BubbleStyle {
        val palette = value.theme
        if (palette.panadoro) {
            return when {
                !value.running -> BubbleStyle(
                    background = COLOR_ORANGE,
                    content = COLOR_INK,
                    ring = COLOR_INK,
                    primaryButton = COLOR_RED_DARK,
                    onPrimaryButton = COLOR_CREAM
                )
                value.breakPhase -> BubbleStyle(
                    background = COLOR_GREEN,
                    content = COLOR_INK,
                    ring = COLOR_INK,
                    primaryButton = COLOR_GREEN_DARK,
                    onPrimaryButton = COLOR_CREAM
                )
                else -> BubbleStyle(
                    background = COLOR_RED,
                    content = COLOR_CREAM,
                    ring = COLOR_CREAM,
                    primaryButton = COLOR_RED_DARK,
                    onPrimaryButton = COLOR_CREAM
                )
            }
        }
        // Classic System / Light / Dark themes mirror the focus stage: the
        // bubble takes the active tag's container colour as its fill and the
        // tag's accent as its progress squiggle. Breaks use the theme's
        // tertiary pair, pauses use the neutral field, so all three states
        // read differently while still belonging to the current theme.
        val accent = resolveAccent(palette, value.tagAccent, value.tagColor)
        return when {
            !value.running -> BubbleStyle(
                background = palette.field,
                content = palette.onSurface,
                ring = accent.accent,
                primaryButton = accent.accent,
                onPrimaryButton = accent.onAccent
            )
            value.breakPhase -> BubbleStyle(
                background = palette.tertiaryContainer,
                content = palette.onTertiaryContainer,
                ring = palette.tertiary,
                primaryButton = palette.tertiary,
                onPrimaryButton = palette.onTertiary
            )
            else -> BubbleStyle(
                background = accent.container,
                content = accent.onContainer,
                ring = accent.accent,
                primaryButton = accent.accent,
                onPrimaryButton = accent.onAccent
            )
        }
    }

    private fun resolveAccent(
        palette: BubbleThemePalette,
        accentName: String,
        customColor: String
    ): AccentTriple {
        parseHex(customColor)?.let { custom ->
            val container = blend(palette.surfaceContainerLow, custom, 0.24f)
            return AccentTriple(
                accent = custom,
                container = container,
                onContainer = mostReadable(container, palette.onSurface, custom),
                onAccent = mostReadable(custom, 0xFFFFFFFF.toInt(), 0xFF17130F.toInt())
            )
        }
        return when (accentName) {
            "secondary" -> AccentTriple(
                palette.secondary, palette.secondaryContainer,
                palette.onSecondaryContainer, palette.onSecondary
            )
            "tertiary" -> AccentTriple(
                palette.tertiary, palette.tertiaryContainer,
                palette.onTertiaryContainer, palette.onTertiary
            )
            "success" -> AccentTriple(
                palette.success, palette.successContainer,
                palette.onSuccessContainer, palette.onSuccess
            )
            "error" -> AccentTriple(
                palette.error, palette.errorContainer,
                palette.onErrorContainer, palette.onError
            )
            "outline" -> AccentTriple(
                palette.onSurfaceVariant, palette.field,
                palette.onSurface, palette.surface
            )
            else -> AccentTriple(
                palette.primary, palette.primaryContainer,
                palette.onPrimaryContainer, palette.onPrimary
            )
        }
    }

    private fun parseHex(value: String): Int? {
        val text = value.trim()
        if (!text.startsWith("#")) return null
        val hex = text.substring(1)
        if (hex.length != 6 && hex.length != 8) return null
        return runCatching { Color.parseColor(text) }.getOrNull()
    }

    private fun mostReadable(background: Int, vararg candidates: Int): Int =
        candidates.maxByOrNull { ColorUtils.calculateContrast(it, background) } ?: candidates.first()

    private fun hitTest(x: Float, y: Float): Hit {
        val cy = pad + visualHeight / 2f
        val w = width.toFloat()
        val playCx = if (dockLeft) playOffset else w - playOffset
        if (hypot(x - playCx, y - cy) <= dp(24f)) return Hit.PLAY
        val skipCx = if (dockLeft) skipOffset else w - skipOffset
        if (hypot(x - skipCx, y - cy) <= dp(24f)) return Hit.SKIP
        val ringCx = if (dockLeft) ringOffset else w - ringOffset
        if (hypot(x - ringCx, y - cy) <= dp(26f)) return Hit.RING
        return Hit.NONE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_OUTSIDE) {
            if (expanded) {
                listener?.onCollapseRequested()
            } else if (!isCollapsing) {
                cancelPendingTap()
            }
            return true
        }
        // While the pill shrinks back to the bubble, swallow every touch in
        // that gesture. Starting a drag against the still-wide window made
        // the bubble jump left and slide back once the window snapped.
        if (isCollapsing) {
            if (action == MotionEvent.ACTION_DOWN) suppressGesture = true
            return true
        }
        if (suppressGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                suppressGesture = false
            }
            return true
        }
        return if (expanded) handleExpandedTouch(event) else handleCollapsedTouch(event)
    }

    private fun handleExpandedTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downHit = hitTest(event.x, event.y)
                pressedHit = downHit
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val over = hitTest(event.x, event.y)
                val next = if (over == downHit) downHit else Hit.NONE
                if (next != pressedHit) {
                    pressedHit = next
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val over = hitTest(event.x, event.y)
                val hit = if (over == downHit) downHit else Hit.NONE
                downHit = Hit.NONE
                pressedHit = Hit.NONE
                invalidate()
                when (hit) {
                    Hit.RING -> {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        listener?.onCollapseRequested()
                    }
                    Hit.PLAY -> {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        listener?.onToggleRequested()
                    }
                    Hit.SKIP -> {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        listener?.onSkipRequested()
                    }
                    Hit.NONE -> Unit
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                downHit = Hit.NONE
                pressedHit = Hit.NONE
                invalidate()
                return true
            }
        }
        return true
    }

    private fun handleCollapsedTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                collapsedDownRawX = event.rawX
                collapsedDownRawY = event.rawY
                dragging = false
                bubblePressed = true
                // A second tap close to the first (in time and place) opens
                // Panadoro; a lone tap expands the pill after the double-tap
                // window has passed.
                val now = SystemClock.uptimeMillis()
                val moved = hypot(
                    (event.rawX - lastTapX).toDouble(),
                    (event.rawY - lastTapY).toDouble()
                )
                secondTapCandidate = pendingSingleTap &&
                    now - lastTapUpTime <= doubleTapTimeout &&
                    moved <= doubleTapSlop
                cancelPendingTap()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                listener?.onBubbleTouchDown(event.rawX, event.rawY)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (!dragging) {
                    val moved = hypot(
                        (event.rawX - collapsedDownRawX).toDouble(),
                        (event.rawY - collapsedDownRawY).toDouble()
                    )
                    if (moved > touchSlop) {
                        dragging = true
                        secondTapCandidate = false
                        cancelPendingTap()
                        bubblePressed = false
                        invalidate()
                    }
                }
                if (dragging) listener?.onBubbleDrag(event.rawX, event.rawY)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val tracker = velocityTracker
                tracker?.addMovement(event)
                var velocityX = 0f
                if (tracker != null) {
                    tracker.computeCurrentVelocity(1000)
                    velocityX = tracker.xVelocity
                }
                recycleVelocity()
                val wasTap = !dragging
                dragging = false
                bubblePressed = false
                invalidate()
                if (wasTap) {
                    val now = SystemClock.uptimeMillis()
                    val isDoubleTap = secondTapCandidate && now - lastTapUpTime <= doubleTapTimeout + 80L
                    secondTapCandidate = false
                    if (isDoubleTap) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        cancelPendingTap()
                        listener?.onOpenAppRequested()
                    } else {
                        lastTapUpTime = now
                        lastTapX = collapsedDownRawX
                        lastTapY = collapsedDownRawY
                        pendingSingleTap = true
                        removeCallbacks(singleTapRunnable)
                        postDelayed(singleTapRunnable, doubleTapTimeout)
                    }
                } else {
                    cancelPendingTap()
                    listener?.onBubbleRelease(velocityX, wasTap = false)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasDragging = dragging
                recycleVelocity()
                dragging = false
                bubblePressed = false
                secondTapCandidate = false
                invalidate()
                if (wasDragging) listener?.onBubbleRelease(0f, wasTap = false)
                return true
            }
        }
        return true
    }

    private fun recycleVelocity() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
        )
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction

    private data class BubbleStyle(
        val background: Int,
        val content: Int,
        val ring: Int,
        val primaryButton: Int,
        val onPrimaryButton: Int
    )

    private data class AccentTriple(
        val accent: Int,
        val container: Int,
        val onContainer: Int,
        val onAccent: Int
    )

    private companion object {
        val COLOR_INK = 0xFF20120B.toInt()
        val COLOR_CREAM = 0xFFFFF0D8.toInt()
        val COLOR_RED = 0xFFEF4B33.toInt()
        val COLOR_RED_DARK = 0xFFA92A1A.toInt()
        val COLOR_ORANGE = 0xFFFFB43A.toInt()
        val COLOR_GREEN = 0xFF58B356.toInt()
        val COLOR_GREEN_DARK = 0xFF2C6B31.toInt()
        const val WAVES = 7.0

        fun loadTimeTypeface(context: Context): Typeface {
            val dynaPuff = runCatching {
                ResourcesCompat.getFont(context, R.font.dynapuff)
            }.getOrNull()
            return if (dynaPuff != null) {
                runCatching { Typeface.create(dynaPuff, Typeface.BOLD) }.getOrDefault(dynaPuff)
            } else {
                Typeface.create("sans-serif-rounded", Typeface.BOLD)
            }
        }
    }
}
