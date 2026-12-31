package com.bydmate.app.ui.overlay

import com.bydmate.app.ui.components.BotMood
import com.bydmate.app.ui.components.BotFace
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bydmate.app.R
import com.bydmate.app.ui.theme.BYDMateOverlayTheme
import com.bydmate.app.ui.theme.BydTheme
import com.bydmate.app.voice.SpeakerSeat
import com.bydmate.app.util.appLocalizedContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Persistent "Слушаю"/"Думаю" pill shown for the whole lifetime of a continuous voice session
 * (Wave B). Unlike [OverlayNotificationManager] this has no auto-dismiss and no ringtone; its text
 * updates in place via [textState] instead of tearing the window down and rebuilding it.
 *
 * v2 (Wave D2): the pill sits below the DiLink status bar and is draggable; a second window below
 * it shows the running dialog ("Ты: …" / "Агент: …"). Both windows share one x/y position, which is
 * persisted across sessions.
 *
 * v3 (Wave F): both windows are anchored at TOP|START instead of TOP|CENTER_HORIZONTAL, so x is an
 * absolute left-edge offset that does not shift when the pill's content width changes.
 */
object ListeningOverlay {

    private const val TAG = "ListeningOverlay"
    // Distance from the top edge to the pill; below the DiLink status bar so the pill is not clipped.
    internal const val TOP_MARGIN_DP = 56
    // Gap between the pill window and the dialog window below it.
    internal const val PILL_OFFSET_DP = 62
    // The dialog block grows with the answer up to this share of the screen height; beyond that
    // it would cover the road view behind the overlay.
    private const val DIALOG_MAX_HEIGHT_FRACTION = 0.5f
    private const val REAR_TOP_FRACTION = 0.4f
    private const val SEAT_SIDE_MARGIN_DP = 32
    // SharedPreferences the persisted orb position lives in (shared with the voice feature).
    private const val PREFS_NAME = "voice"
    private const val KEY_ORB_X_ABS = "orb_x_abs"
    private const val KEY_ORB_Y = "orb_y"
    // Sentinel for "no saved y yet": fall back to TOP_MARGIN_DP. 0 is a legitimate saved value, so
    // it cannot be the default.
    private const val ORB_Y_UNSET = -1
    // Sentinel for "no saved x yet". Int.MIN_VALUE can never be a legitimate saved left-edge offset.
    private const val ORB_X_UNSET = Int.MIN_VALUE

    private val textState = MutableStateFlow("")
    private val heardState = MutableStateFlow<String?>(null)   // "Ты: …" row text (no label)
    private val answerState = MutableStateFlow<String?>(null)  // "Агент: …" row text (no label)
    // The "Ты:" / "Агент:" captions in the app language; set at attach and by [relocale].
    private val labelsState = MutableStateFlow("" to "")
    // The pill text that means "thinking", in the app language: turns the bot into its thinking look.
    private val thinkingState = MutableStateFlow("")

    // The Assistant tab shows the same session itself, large: the pill would only cover its menu.
    private val screenShowsSession = MutableStateFlow(false)

    /** What was said and answered, for the Assistant tab. */
    val heard: StateFlow<String?> = heardState.asStateFlow()
    val answer: StateFlow<String?> = answerState.asStateFlow()

    fun setScreenShowsSession(shown: Boolean) {
        screenShowsSession.value = shown
    }

    // Test-visible reads of the dialog state; the flows themselves stay private so only the three
    // mutators below can change them.
    internal val heardText: String? get() = heardState.value
    internal val answerText: String? get() = answerState.value
    internal val dialogLabels: Pair<String, String> get() = labelsState.value

    /** Re-reads the dialog captions in the app language (the application context keeps the system
     *  one). Called at every attach and after a language switch; harmless when not shown. */
    fun relocale(context: Context) {
        val lc = context.appLocalizedContext()
        labelsState.value = lc.getString(R.string.orb_you) to lc.getString(R.string.orb_agent)
        thinkingState.value = lc.getString(R.string.voice_thinking)
    }

    /** Shows the recognized user phrase and clears any previous answer. No-op-safe when not shown --
     *  it only mutates state the dialog window observes, so calling it before [show] is harmless. */
    fun showHeard(text: String) {
        answerState.value = null
        heardState.value = text
    }

    /** Shows the agent's answer under the last heard phrase. No-op-safe when not shown. */
    fun showAnswer(text: String) {
        answerState.value = text
    }

    /** Clears both dialog rows (the block collapses to nothing). No-op-safe when not shown. */
    fun clearDialog() {
        heardState.value = null
        answerState.value = null
    }

    /** Whatever is needed to tear a shown window down again. Kept behind an interface (rather than
     *  raw WindowManager/ComposeView fields) so [hide]'s deferred cleanup can capture a fully
     *  self-contained snapshot -- see [hide] -- and so this object is exercisable from a JVM unit
     *  test without a real Android view/window (ListeningOverlayTest fakes this). */
    internal interface OverlayHandle {
        fun destroy()

        /** Moves the window to the side of whoever is speaking. Main thread only. */
        fun moveTo(seat: SpeakerSeat) = Unit
    }

    private class RealOverlayHandle(
        private val wm: WindowManager,
        private val view: ComposeView,
        private val owner: OverlayLifecycleOwner,
    ) : OverlayHandle {
        override fun destroy() {
            try {
                wm.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "hide failed: ${e.message}")
            }
            owner.onDestroy()
        }
    }

    /** Wraps the pill and dialog handles so [hide]'s single-handle logic tears both windows down. */
    internal class CompositeOverlayHandle(
        private val handles: List<OverlayHandle>,
        private val onMove: (SpeakerSeat) -> Unit = {},
    ) : OverlayHandle {
        override fun moveTo(seat: SpeakerSeat) = onMove(seat)

        override fun destroy() {
            handles.forEach { it.destroy() }
        }
    }

    // The currently shown window, or null if none. Volatile: show() commits this on the main
    // thread (see show()'s withContext(Dispatchers.Main)) while hide() may run on any thread (the
    // continuous voice session's own coroutine dispatcher) -- a plain var would not guarantee hide()'s
    // synchronous null-out below is visible to a show() racing in on a different thread.
    @Volatile private var active: OverlayHandle? = null

    // Test seam: whether SYSTEM_ALERT_WINDOW is granted. Defaults to the real Settings check;
    // ListeningOverlayTest overrides this so attachWindow actually runs without a real Context.
    internal var permissionCheck: (Context) -> Boolean = { context -> canShow(context) }

    // Test seam: builds and attaches the real window in production. Tests substitute a fake that
    // returns a lightweight OverlayHandle without ever touching WindowManager/ComposeView, so this
    // object is JVM-testable without an Android runtime. Any exception here propagates out of
    // show()'s try block, which must not have committed `active` yet -- attachWindow only returns
    // once the window is actually attached (addView succeeds), so a thrown exception can never
    // leave a half-built handle behind.
    internal var attachWindow: (Context, String) -> OverlayHandle = { context, initial -> realAttach(context, initial) }

    // Test seam: how hide()'s deferred teardown is scheduled. WindowManager.removeView must run on
    // the thread that owns the window, so production posts to the main looper; tests inject a
    // synchronous (or manually-fired) poster so no real Looper is needed.
    internal var poster: (Runnable) -> Unit = { r -> Handler(Looper.getMainLooper()).post(r) }

    fun canShow(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** True while the pill overlay is attached (a live voice session or another announcement owns it). */
    fun isShowing(): Boolean = active != null

    /** No-op if already shown -- a continuous session must never stack a second window. */
    suspend fun show(context: Context, initial: String) {
        if (active != null) return // cheap fast path; not authoritative, see recheck below
        if (!permissionCheck(context)) {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW not granted -- cannot show overlay")
            return
        }
        withContext(Dispatchers.Main) {
            // Authoritative guard: two concurrent show() calls can both pass the check above
            // before either reaches this block (it runs on the caller's thread, before the
            // dispatch to Main). Rechecking here means both the check and the `active = ...`
            // commit run on the main thread, so they serialize and only one call can attach.
            if (active != null) return@withContext
            try {
                textState.value = initial
                // Commit `active` only after attachWindow returns successfully -- if it throws
                // (e.g. addView failure), `active` is never assigned and stays null, so the next
                // show() retries instead of silently no-op'ing forever.
                active = attachWindow(context, initial)
            } catch (e: Exception) {
                Log.e(TAG, "show failed: ${e.message}")
            }
        }
    }

    /** Updates the pill's text in place; a no-op (Compose just never observes it) if not shown. */
    fun update(text: String) {
        textState.value = text
    }

    /** Tears the window down. Safe to call when not showing. Captures the current handle into a
     *  local and clears [active] synchronously so a show() racing in right after hide() builds a
     *  genuinely new window instead of no-op'ing against a handle that is about to be destroyed;
     *  the deferred destroy() below only ever touches the captured local [handle], never the
     *  [active] field, so it can never tear down that newer window. */
    fun hide() {
        val handle = active ?: return
        active = null
        poster(Runnable { handle.destroy() })
    }

    /** Moves a shown pill to [seat]'s side of the screen; the place it was dragged to stays saved. */
    fun moveTo(seat: SpeakerSeat) {
        val handle = active ?: return
        poster(Runnable { if (active === handle) handle.moveTo(seat) })
    }

    /** Distance from the seat's own screen edge and from the top. Rear seats sit halfway down, which
     *  leaves room under them for the answer ([DIALOG_MAX_HEIGHT_FRACTION] of the screen at most). */
    internal fun seatOffset(seat: SpeakerSeat, screenHeightPx: Int, density: Float): Pair<Int, Int> {
        val top = (TOP_MARGIN_DP * density).toInt()
        val rear = (screenHeightPx * REAR_TOP_FRACTION).toInt()
        return (SEAT_SIDE_MARGIN_DP * density).toInt() to if (seat.isFront) top else maxOf(top, rear)
    }

    /** LEFT/RIGHT, not START/END: the seats do not swap sides in a right-to-left language. The
     *  right side is held by its right edge, so the answer grows into the screen. */
    private fun placeAt(
        seat: SpeakerSeat,
        offset: Pair<Int, Int>,
        pill: WindowManager.LayoutParams,
        dialog: WindowManager.LayoutParams,
        dialogBelowPx: Int,
    ) {
        for (params in listOf(pill, dialog)) {
            params.gravity = Gravity.TOP or if (seat.isLeft) Gravity.LEFT else Gravity.RIGHT
            params.x = offset.first
            params.y = offset.second
        }
        dialog.y += dialogBelowPx
    }

    /** A window anchored to the right edge has x growing leftwards. */
    private fun dragStep(gravity: Int, dx: Int): Int =
        if (gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.RIGHT) -dx else dx

    private fun overlayType(): Int =
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun realAttach(context: Context, initial: String): OverlayHandle {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pillOffsetPx = (PILL_OFFSET_DP * density).toInt()

        val screenW = context.resources.displayMetrics.widthPixels
        val savedX = prefs.getInt(KEY_ORB_X_ABS, ORB_X_UNSET)
        // Rough centered estimate until the first layout pass reports the real pill width below.
        val startX = if (savedX == ORB_X_UNSET) screenW / 2 - (90 * density).toInt() else savedX
        val savedY = prefs.getInt(KEY_ORB_Y, ORB_Y_UNSET)
        val startY = if (savedY == ORB_Y_UNSET) (TOP_MARGIN_DP * density).toInt() else savedY

        relocale(context)

        // Pill window: touchable so it can be dragged; NOT_TOUCH_MODAL lets touches outside the pill
        // still reach whatever is behind the overlay.
        val pillParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        // Dialog window: NOT_TOUCHABLE so touches pass straight through the text; it just follows the
        // pill's x and sits a fixed gap below it.
        val dialogParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY + pillOffsetPx
        }

        val pillOwner = OverlayLifecycleOwner().also { it.onCreate() }
        val dialogOwner = OverlayLifecycleOwner().also { it.onCreate() }
        val pillView = ComposeView(context)
        val dialogView = ComposeView(context)
        // Set once the pill follows a speaker: its place is then the seat's, not the driver's own.
        var seatPlaced = false

        // Default centering after the first layout pass (only when there is no saved position).
        if (savedX == ORB_X_UNSET) {
            pillView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    v: View, l: Int, t: Int, r: Int, b: Int,
                    ol: Int, ot: Int, orr: Int, ob: Int,
                ) {
                    if (v.width == 0) return
                    v.removeOnLayoutChangeListener(this)
                    if (seatPlaced) return
                    pillParams.x = (screenW - v.width) / 2
                    dialogParams.x = pillParams.x
                    runCatching {
                        wm.updateViewLayout(pillView, pillParams)
                        wm.updateViewLayout(dialogView, dialogParams)
                    }
                }
            })
        }

        // Gravity is TOP|START, so x is an absolute offset from the left edge. With the old
        // TOP|CENTER_HORIZONTAL anchor a WRAP_CONTENT window re-centered itself whenever its
        // content width changed, so the pill/dialog visibly jumped when the "Ты:/Агент:" text
        // appeared (field defect APK 336). A start anchor keeps the left edge fixed instead.
        val onDrag: (Int, Int) -> Unit = { dx, dy ->
            pillParams.x += dragStep(pillParams.gravity, dx)
            pillParams.y += dy
            dialogParams.x = pillParams.x
            dialogParams.y = pillParams.y + pillOffsetPx
            try {
                wm.updateViewLayout(pillView, pillParams)
                wm.updateViewLayout(dialogView, dialogParams)
            } catch (e: Exception) {
                Log.w(TAG, "drag updateViewLayout failed: ${e.message}")
            }
        }
        // Persist only on drag end (not per frame) to avoid a SharedPreferences write every gesture tick.
        val onDragEnd: () -> Unit = {
            if (!seatPlaced) {
                prefs.edit()
                    .putInt(KEY_ORB_X_ABS, pillParams.x)
                    .putInt(KEY_ORB_Y, pillParams.y)
                    .apply()
            }
        }
        val onMove: (SpeakerSeat) -> Unit = { seat ->
            seatPlaced = true
            placeAt(seat, seatOffset(seat, context.resources.displayMetrics.heightPixels, density),
                pillParams, dialogParams, pillOffsetPx)
            try {
                wm.updateViewLayout(pillView, pillParams)
                wm.updateViewLayout(dialogView, dialogParams)
            } catch (e: Exception) {
                Log.w(TAG, "seat updateViewLayout failed: ${e.message}")
            }
        }

        pillView.apply {
            // Dispose tied to view detach, not the external OverlayLifecycleOwner.
            // Prevents attach-vs-onDestroy race: DisposeOnViewTreeLifecycleDestroyed registers
            // on the owner asynchronously (next traversal), so a rapid show→hide could destroy
            // the lifecycle before attach observes it → IllegalStateException at DESTROYED.
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setViewTreeLifecycleOwner(pillOwner)
            setViewTreeSavedStateRegistryOwner(pillOwner)
            setContent {
                BYDMateOverlayTheme(context = context, applyFontScale = false) {
                    PillContent(onDrag, onDragEnd)
                }
            }
        }
        dialogView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setViewTreeLifecycleOwner(dialogOwner)
            setViewTreeSavedStateRegistryOwner(dialogOwner)
            setContent {
                BYDMateOverlayTheme(context = context, applyFontScale = true) {
                    DialogContent()
                }
            }
        }

        wm.addView(pillView, pillParams)
        wm.addView(dialogView, dialogParams)

        return CompositeOverlayHandle(
            listOf(
                RealOverlayHandle(wm, pillView, pillOwner),
                RealOverlayHandle(wm, dialogView, dialogOwner),
            ),
            onMove,
        )
    }

    /** The bot shows the state: wide eyes while listening, eyes that wander while thinking. */
    @Composable
    private fun PillContent(onDrag: (Int, Int) -> Unit, onDragEnd: () -> Unit) {
        val colors = BydTheme.colors
        val text by textState.collectAsState()
        val thinkingLabel by thinkingState.collectAsState()
        if (screenShowsSession.collectAsState().value) return
        val shape = RoundedCornerShape(28.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(colors.cardSurface, shape)
                .border(1.5.dp, Brush.linearGradient(listOf(colors.accent, colors.accentBlue)), shape)
                .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { onDragEnd() },
                    ) { _, drag -> onDrag(drag.x.toInt(), drag.y.toInt()) }
                },
        ) {
            BotFace(if (text == thinkingLabel) BotMood.THINKING else BotMood.LISTENING, Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Text(text = text, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
        }
    }

    @Composable
    private fun DialogContent() {
        val colors = BydTheme.colors
        val heard by heardState.collectAsState()
        val answer by answerState.collectAsState()
        if (screenShowsSession.collectAsState().value) return
        if (heard != null || answer != null) {
            // The dialog window is WRAP_CONTENT and NOT_TOUCHABLE, so there is nothing to scroll:
            // the block simply grows with the answer until it would cover half the screen.
            val maxHeight = (LocalConfiguration.current.screenHeightDp * DIALOG_MAX_HEIGHT_FRACTION).dp
            val shape = RoundedCornerShape(20.dp)
            val entered = remember { Animatable(0f) }
            LaunchedEffect(Unit) { entered.animateTo(1f, tween(DIALOG_ENTER_MS)) }
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .graphicsLayer {
                        alpha = entered.value
                        translationY = (entered.value - 1f) * 12.dp.toPx()
                    }
                    .widthIn(max = 520.dp)
                    .heightIn(max = maxHeight)
                    .background(colors.cardSurface.copy(alpha = 0.96f), shape)
                    .border(1.dp, colors.cardBorder, shape)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                val (youLabel, agentLabel) = labelsState.collectAsState().value
                heard?.let { DialogRow(youLabel, it, size = 14, weight = FontWeight.Normal, color = colors.textSecondary) }
                answer?.let { DialogRow(agentLabel, it, size = 18, weight = FontWeight.Medium, color = colors.textPrimary) }
            }
        }
    }

    /** What was said is small, the answer is large: only the answer has to be read at a glance. The
     *  caption is spoken by accessibility services instead of taking room on the screen. */
    @Composable
    private fun DialogRow(label: String, text: String, size: Int, weight: FontWeight, color: Color) {
        // No line cap: a long answer must be readable in full for a driver with TTS off.
        // Ellipsis still applies at the height bound of the block above.
        Text(
            text = text,
            fontSize = size.sp,
            lineHeight = (size * 1.35f).sp,
            fontWeight = weight,
            color = color,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
            modifier = Modifier.semantics { contentDescription = "$label $text" },
        )
    }

    private const val DIALOG_ENTER_MS = 180
}
