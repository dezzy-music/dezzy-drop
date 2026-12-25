// RecognizeBubble.kt

package com.mochyy.mochymusic.recognition

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.floating.overlayType
import kotlin.math.hypot
import com.mochyy.mochymusic.i18n.appText

sealed interface BubbleUi {
    data object Listening : BubbleUi
    data object Searching : BubbleUi
    data class Message(val text: String) : BubbleUi
    data class Found(val historyId: Long, val title: String, val artist: String, val coverUrl: String?) : BubbleUi
}

// the floating circle shown over other apps while listening, and the match card after; only when the overlay permission was given
object RecognizeBubble {
    private const val FoundMs = 8_000L
    private const val MessageMs = 3_000L

    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { hide() }
    private var host: BubbleHost? = null

    fun canShow(context: Context): Boolean = Settings.canDrawOverlays(context)

    // [onCancel] runs when the bubble is dropped on the X
    fun show(context: Context, ui: BubbleUi, onCancel: () -> Unit = {}) {
        if (!canShow(context)) return
        handler.removeCallbacks(autoHide)
        val current = host ?: BubbleHost(context.applicationContext).also {
            if (!it.attach()) return
            host = it
        }
        current.onCancel = onCancel
        current.setUi(ui)
        when (ui) {
            is BubbleUi.Found -> handler.postDelayed(autoHide, FoundMs)
            is BubbleUi.Message -> handler.postDelayed(autoHide, MessageMs)
            else -> Unit
        }
    }

    fun hide() {
        handler.removeCallbacks(autoHide)
        host?.remove()
        host = null
    }
}

private class BubbleHost(private val context: Context) {
    var onCancel: () -> Unit = {}

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val screenWidth = context.resources.displayMetrics.widthPixels
    private val screenHeight = context.resources.displayMetrics.heightPixels
    private val owner = BubbleOwner()
    private val compose = ComposeView(context)
    private val target = CloseTarget(context)
    private val ui = mutableStateOf<BubbleUi>(BubbleUi.Listening)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var removed = false
    private var targetShown = false

    // zero means the person turned animations off in the system settings
    private val animate = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayType(),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = (16 * density).toInt()
        y = screenHeight / 4
        title = appText(R.string.txt_recognize_bubble)
    }

    private val targetParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayType(),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        y = (48 * density).toInt()
        title = appText(R.string.txt_recognize_bubble_close)
    }

    // the touch is taken here, not by the compose content, so a drag and a tap are told apart in one place
    private val root = object : FrameLayout(context) {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

        override fun performClick(): Boolean {
            super.performClick()
            val current = ui.value
            if (current is BubbleUi.Found) {
                runCatching { context.startActivity(RecognizeIntents.open(context, current.historyId)) }
                RecognizeBubble.hide()
            }
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) > slop) {
                        dragging = true
                        showTarget()
                    }
                    if (dragging) {
                        params.x = (startX + dx).toInt().coerceIn(0, (screenWidth - width).coerceAtLeast(0))
                        params.y = (startY + dy).toInt().coerceIn(0, (screenHeight - height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(this, params) }
                        target.active = overTarget()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        val dropped = overTarget()
                        hideTarget()
                        if (dropped) {
                            onCancel()
                            RecognizeBubble.hide()
                        }
                    } else {
                        performClick()
                    }
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    hideTarget()
                    dragging = false
                }
            }
            return true
        }
    }

    fun setUi(value: BubbleUi) {
        ui.value = value
        root.contentDescription = when (value) {
            is BubbleUi.Found -> context.getString(R.string.recognize_bubble_cd_found, value.title, value.artist)
            is BubbleUi.Message -> value.text
            BubbleUi.Searching -> context.getString(R.string.recognize_searching)
            BubbleUi.Listening -> context.getString(R.string.recognize_bubble_cd_listening)
        }
    }

    fun attach(): Boolean {
        root.isClickable = true
        root.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            // a card is wider than the circle: keep it from hanging off the right edge
            val maxX = (screenWidth - (right - left)).coerceAtLeast(0)
            if (!removed && params.x > maxX) {
                params.x = maxX
                runCatching { windowManager.updateViewLayout(root, params) }
            }
        }
        // the card and circle are described on the bubble itself, so their own text is not read twice
        compose.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        ViewCompat.addAccessibilityAction(root, context.getString(R.string.recognize_bubble_dismiss)) { _, _ ->
            onCancel()
            RecognizeBubble.hide()
            true
        }
        setUi(ui.value)
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setContent { BubbleContent(ui.value, animate) }
        root.addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        owner.start()
        return runCatching { windowManager.addView(root, params) }
            .onFailure { owner.destroy() }
            .isSuccess
    }

    fun remove() {
        if (removed) return
        removed = true
        hideTarget()
        runCatching { windowManager.removeView(root) }
        owner.destroy()
    }

    private fun showTarget() {
        if (targetShown) return
        targetShown = runCatching { windowManager.addView(target, targetParams) }.isSuccess
    }

    private fun hideTarget() {
        if (!targetShown) return
        targetShown = false
        target.active = false
        runCatching { windowManager.removeView(target) }
    }

    // the middle of the bubble is within reach of the middle of the X
    private fun overTarget(): Boolean {
        if (!targetShown || target.width == 0) return false
        val a = IntArray(2)
        val b = IntArray(2)
        root.getLocationOnScreen(a)
        target.getLocationOnScreen(b)
        val dx = (a[0] + root.width / 2f) - (b[0] + target.width / 2f)
        val dy = (a[1] + root.height / 2f) - (b[1] + target.height / 2f)
        return hypot(dx, dy) < 80 * density
    }
}

// the X at the bottom: grows and turns red when the bubble is over it
private class CloseTarget(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        strokeWidth = 3 * density
        strokeCap = Paint.Cap.ROUND
    }

    var active: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            scaleX = if (value) 1.25f else 1f
            scaleY = scaleX
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = (64 * density).toInt()
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = if (active) 0xFFE5484D.toInt() else 0xB3000000.toInt()
        val c = width / 2f
        canvas.drawCircle(c, c, c, fill)
        val r = 10 * density
        canvas.drawLine(c - r, c - r, c + r, c + r, stroke)
        canvas.drawLine(c - r, c + r, c + r, c - r, stroke)
    }
}

@Composable
private fun BubbleContent(ui: BubbleUi, animate: Boolean) {
    if (ui is BubbleUi.Found) {
        FoundCard(ui)
        return
    }
    val text = when (ui) {
        is BubbleUi.Message -> ui.text
        BubbleUi.Searching -> androidx.compose.ui.res.stringResource(R.string.recognize_searching)
        else -> androidx.compose.ui.res.stringResource(R.string.recognize_listening)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Orb(pulse = animate && ui !is BubbleUi.Message)
        Box(
            Modifier
                .background(Color(0xE61E1E1E), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(text, color = Color.White, fontSize = 14.sp)
        }
    }
}

// the 72 dp circle; the extra room around it is where the pulse grows into
@Composable
private fun Orb(pulse: Boolean) {
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        if (pulse) {
            val transition = rememberInfiniteTransition(label = "pulse")
            val scale by transition.animateFloat(1f, 1.3f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "scale")
            val alpha by transition.animateFloat(0.5f, 0f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "alpha")
            Box(
                Modifier
                    .size(72.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .background(Color(0xFFFFC2A3), CircleShape),
            )
        }
        Box(
            Modifier
                .size(72.dp)
                .background(Color(0xFFFFC2A3), CircleShape)
                .border(3.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_recognize), contentDescription = null, tint = Color(0xFF3A2218), modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun FoundCard(found: BubbleUi.Found) {
    Box(Modifier.padding(8.dp)) {
        Row(
            Modifier
                .widthIn(max = 320.dp)
                .background(Color(0xF21E1E1E), RoundedCornerShape(20.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = found.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF444444)),
            )
            Column(Modifier.widthIn(max = 220.dp)) {
                Text(found.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(found.artist, color = Color(0xFFDDDDDD), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.size(4.dp))
                Text(
                    androidx.compose.ui.res.stringResource(R.string.recognize_bubble_hint),
                    color = Color(0xFFFFC2A3),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

// the bubble's own lifecycle and saved state, since no activity owns the window it lives in
private class BubbleOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun start() {
        if (registry.currentState != Lifecycle.State.INITIALIZED) return
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.INITIALIZED || registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
