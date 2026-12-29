package dev.terra.t

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

/** A child of the host window. No overlay permission and no reference to a background activity. */
object Badge {
    private val active = WeakHashMap<Activity, WeakReference<Handle>>()
    private var hidden = false

    private inline fun guard(a: Activity, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Logbook.error(a, "TerraT.badge", e)
        }
    }

    private fun onMain(a: Activity, block: () -> Unit) {
        guard(a) { a.runOnUiThread { guard(a, block) } }
    }

    fun attach(a: Activity) = onMain(a) {
        if (hidden || a.isDestroyed || a.isFinishing) return@onMain
        val root = a.window.decorView as? FrameLayout ?: error("No compatible decor view")
        val existing = active[a]?.get()
        if (existing?.parent === root) {
            existing.bringToFront()
            existing.reposition()
            return@onMain
        }
        existing?.remove()
        val handle = Handle(a, root)
        root.addView(handle, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.LEFT
        ))
        active[a] = WeakReference(handle)
        handle.start()
    }

    fun detach(a: Activity) = onMain(a) { active.remove(a)?.get()?.remove() }

    fun hide(a: Activity) = onMain(a) {
        hidden = true
        active.values.toList().forEach { ref -> guard(a) { ref.get()?.remove() } }
        active.clear()
        Toast.makeText(a, "Кнопка TerraT скрыта до перезапуска TikTok", Toast.LENGTH_SHORT).show()
    }

    fun recover(a: Activity) = onMain(a) {
        hidden = false
        attach(a)
    }

    private class Handle(private val host: Activity, private val root: FrameLayout) : FrameLayout(host) {
        private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
        private val range = Rect()
        private val origin = IntArray(2)
        private val slop = ViewConfiguration.get(host).scaledTouchSlop.toFloat()
        private val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            guard(host) { if (!dragging) reposition() }
        }
        private var downX = 0f
        private var downY = 0f
        private var initialX = 0f
        private var initialY = 0f
        private var dragging = false

        init {
            contentDescription = "TerraT. Нажми для настроек, перетащи для перемещения или удерживай, чтобы скрыть."
            val shape = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xe66553be.toInt(), 0xe6322958.toInt())).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1).coerceAtLeast(1), 0x66ffffff)
            }
            val label = TextView(host).apply {
                text = "TerraT"
                textSize = 14f
                includeFontPadding = false
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
                letterSpacing = .025f
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = RippleDrawable(ColorStateList.valueOf(0x44ffffff), shape, null)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isDuplicateParentStateEnabled = true
            }
            minimumHeight = dp(48)
            isFocusable = true
            elevation = dp(12).toFloat()
            addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener {
                guard(host) { if (isAttachedToWindow && !hidden) Panel.show(host, false) }
            }
            setOnLongClickListener {
                hide(host)
                true
            }
        }

        fun start() {
            root.addOnLayoutChangeListener(layout)
            addOnLayoutChangeListener(layout)
            post { guard(host) { reposition() } }
        }

        fun remove() {
            removeOnLayoutChangeListener(layout)
            root.removeOnLayoutChangeListener(layout)
            cancelLongPress()
            root.removeView(this)
        }

        private fun measureRange() {
            root.getLocationOnScreen(origin)
            root.getWindowVisibleDisplayFrame(range)
            range.offset(-origin[0], -origin[1])
            val edge = dp(8)
            val limitX = (root.width - width).coerceAtLeast(0)
            val limitY = (root.height - height).coerceAtLeast(0)
            range.left = (range.left + edge).coerceIn(0, limitX)
            range.top = (range.top + edge).coerceIn(0, limitY)
            range.right = (range.right - edge - width).coerceIn(range.left, limitX)
            range.bottom = (range.bottom - edge - height).coerceIn(range.top, limitY)
        }

        fun reposition() {
            if (width <= 0 || height <= 0 || parent !== root) return
            measureRange()
            val p = prefs(host)
            fun axis(key: String, default: Float): Float {
                val value = p.getFloat(key, default)
                return if (value.isFinite()) value.coerceIn(0f, 1f) else default
            }
            x = range.left + axis("badgeX", 1f) * range.width()
            y = range.top + axis("badgeY", .24f) * range.height()
        }

        private fun moveTo(px: Float, py: Float) {
            x = px.coerceIn(range.left.toFloat(), range.right.toFloat())
            y = py.coerceIn(range.top.toFloat(), range.bottom.toFloat())
        }

        private fun remember() {
            val edit = prefs(host).edit()
            if (range.width() > 0) edit.putFloat("badgeX", (x - range.left) / range.width())
            if (range.height() > 0) edit.putFloat("badgeY", (y - range.top) / range.height())
            edit.apply()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            try {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        measureRange()
                        dragging = false
                        downX = event.rawX
                        downY = event.rawY
                        initialX = x
                        initialY = y
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (!dragging && dx * dx + dy * dy > slop * slop) {
                            dragging = true
                            cancelLongPress()
                            isPressed = false
                        }
                        if (dragging) {
                            moveTo(initialX + dx, initialY + dy)
                            return true
                        }
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        if (dragging) {
                            dragging = false
                            if (event.actionMasked == MotionEvent.ACTION_UP) remember() else reposition()
                            return true
                        }
                    }
                }
                return super.onTouchEvent(event)
            } catch (e: Throwable) {
                dragging = false
                Logbook.error(host, "TerraT.drag", e)
                return false
            }
        }
    }
}
