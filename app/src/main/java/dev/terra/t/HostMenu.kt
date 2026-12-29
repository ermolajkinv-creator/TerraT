package dev.terra.t

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.AdapterView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** Host views belong to the activity. No app resources, global windows or replacement listeners. */
object HostMenu {
    private val sessions = WeakHashMap<Activity, WeakReference<Session>>()
    private val titles = setOf("настройки и конфиденциальность", "settings and privacy", "settings & privacy")
    private val options = setOf(
        "аккаунт", "управление аккаунтом", "конфиденциальность", "безопасность", "уведомления",
        "уведомления и активность", "безопасность и разрешения", "язык", "экранное время",
        "account", "manage account", "privacy", "security", "security & permissions",
        "security and permissions", "notifications", "language", "screen time"
    )
    private val home = setOf("главная", "home")
    private val profile = setOf("профиль", "profile", "me", "я")
    private const val FULL = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private inline fun safely(a: Activity, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Logbook.error(a, "TerraT.HostMenu", e)
        }
    }

    fun attach(a: Activity) = safely(a) {
        a.runOnUiThread {
            safely(a) {
                if (!a.isFinishing && !a.isDestroyed && sessions[a]?.get() == null) {
                    val session = Session(a)
                    sessions[a] = WeakReference(session)
                    session.start()
                }
            }
        }
    }

    fun detach(a: Activity) = safely(a) {
        a.runOnUiThread { safely(a) { sessions.remove(a)?.get()?.stop() } }
    }

    /** Observe the host's dispatch. Never change the MotionEvent or its return value. */
    fun touch(a: Activity, event: MotionEvent) = safely(a) { sessions[a]?.get()?.observe(event) }

    private class Session(val a: Activity) {
        private val root = a.window.decorView
        private val slop = ViewConfiguration.get(a).scaledTouchSlop
        private var closed = false
        private var queued = false
        private var row: View? = null
        private var sheet: Dialog? = null
        private val tabs = mutableListOf<View>()
        private var pressed: View? = null
        private var x = 0f
        private var y = 0f
        private fun dp(v: Int) = (v * a.resources.displayMetrics.density).roundToInt()

        // Activities often reuse their content for several tabs. Coalesce layout changes;
        // never modify the tree while the host is measuring or drawing it.
        private val rescan = Runnable {
            queued = false
            if (!closed && root.isAttachedToWindow) safely(a) { inspect() }
        }
        private val listener = ViewTreeObserver.OnGlobalLayoutListener {
            safely(a) {
                if (!closed && !queued) queued = root.postDelayed(rescan, 300L)
            }
        }

        fun start() {
            root.viewTreeObserver.addOnGlobalLayoutListener(listener)
            queued = root.post(rescan)
        }

        fun stop() {
            closed = true
            safely(a) { root.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
            root.removeCallbacks(rescan)
            cancel()
            tabs.clear()
            safely(a) { removeRow() }
            safely(a) { sheet?.dismiss() }
            sheet = null
        }

        private fun removeRow() {
            row?.let { (it.parent as? ViewGroup)?.removeView(it) }
            row = null
        }

        private fun label(v: View): String {
            val label = (v as? TextView)?.text?.takeIf { it.isNotBlank() } ?: v.contentDescription ?: return ""
            if (label.length !in 1..64) return ""
            return label.toString().trim().lowercase(Locale.ROOT)
        }

        private fun inspect() {
            if (root.width == 0 || root.height == 0) return
            val bounds = Rect()
            val todo = ArrayDeque<View>()
            val items = mutableListOf<View>()
            var title: View? = null
            tabs.clear()
            todo.add(root)
            var seen = 0
            while (todo.isNotEmpty() && seen++ < 650) {
                val v = todo.removeFirst()
                if (v === row || v.visibility != View.VISIBLE || v.alpha <= .02f || v is EditText) continue
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount.coerceAtMost(100)) todo.add(v.getChildAt(i))
                }
                val name = label(v)
                if (name.isEmpty()) continue
                val tab = name.substringBefore(',').trim()
                if (name !in titles && name !in options && tab !in home && tab !in profile) continue
                if (!v.getGlobalVisibleRect(bounds)) continue
                if (name in titles && bounds.centerY() < root.height * .24f) title = v
                if (name in options) items.add(v)
                if (bounds.centerY() >= root.height - dp(118) &&
                    ((tab in home && bounds.centerX() <= root.width * .26f) ||
                     (tab in profile && bounds.centerX() >= root.width * .74f))) {
                    tabs.add(v)
                }
            }
            val header = title
            if (header == null) {
                removeRow()
                return
            }
            tabs.clear()
            // Once the user scrolls past the first group, keep the same row in the scroll
            // content until the header disappears. Never rewrite a recycler's cached children.
            if (row?.isShown == true) return
            if (items.size < 2) return
            val parent = items.asSequence().mapNotNull { safeColumn(it) }
                .firstOrNull { list -> items.count { belongsTo(it, list) } >= 2 && !belongsTo(header, list) }
                ?: return
            removeRow()
            val colors = Palette.create(a)
            val button = action("TerraT   ›", colors, false) { Panel.show(a, false) }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(16), dp(12), dp(16), dp(12))
                contentDescription = "TerraT · Настройки"
            }
            parent.addView(button, 0, LinearLayout.LayoutParams(FULL, WRAP).apply {
                setMargins(dp(12), dp(6), dp(12), dp(6))
            })
            row = button
        }

        private fun belongsTo(item: View, container: ViewGroup): Boolean {
            var p = item.parent
            while (p is ViewGroup) {
                if (p === container) return true
                p = p.parent
            }
            return false
        }

        private fun safeColumn(item: View): LinearLayout? {
            var p = item.parent
            while (p is ViewGroup) {
                if (p is AdapterView<*> || p.javaClass.name.contains("RecyclerView")) return null
                val outer = p.parent
                if (p is LinearLayout && p.orientation == LinearLayout.VERTICAL && p.childCount >= 2 &&
                    p.width > root.width * .65f && p.layoutParams?.height == WRAP &&
                    (outer is ScrollView || outer?.javaClass?.simpleName == "NestedScrollView")) return p
                p = outer
            }
            return null
        }

        private fun hit(v: View): Boolean {
            val r = Rect()
            if (!v.isShown || !v.isAttachedToWindow || !v.getGlobalVisibleRect(r)) return false
            val left = r.centerX() - maxOf(dp(28), r.width() / 2)
            val right = r.centerX() + maxOf(dp(28), r.width() / 2)
            return x >= left && x <= right && y >= r.top - dp(30) && y <= r.bottom + dp(8)
        }

        private val hold = Runnable {
            safely(a) {
                val target = pressed
                pressed = null
                if (!closed && target != null && target in tabs && hit(target) && a.hasWindowFocus() &&
                    !a.isFinishing && !a.isDestroyed && sheet?.isShowing != true) quick()
            }
        }

        private fun cancel() {
            pressed = null
            root.removeCallbacks(hold)
        }

        fun observe(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                cancel()
                x = event.x
                y = event.y
                pressed = tabs.firstOrNull(::hit) ?: return
                root.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            } else if (pressed != null && (event.actionMasked != MotionEvent.ACTION_MOVE ||
                    event.pointerCount != 1 || abs(event.x - x) > slop || abs(event.y - y) > slop)) {
                cancel()
            }
        }

        private fun action(text: String, palette: Palette, active: Boolean, click: () -> Unit) =
            TextView(a).apply {
                this.text = text
                textSize = 15f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                setPadding(dp(6), dp(10), dp(6), dp(10))
                setTextColor(if (active) Color.WHITE else palette.accent)
                isFocusable = true
                isSelected = active
                val fill = GradientDrawable().apply {
                    cornerRadius = dp(24).toFloat()
                    setColor(if (active) palette.primary else palette.tone)
                }
                background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), fill, null)
                setOnClickListener { safely(a, click) }
            }

        private fun quick() {
            val dialog = Dialog(a)
            val colors = Palette.create(a)
            val store = prefs(a)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setGravity(Gravity.BOTTOM)
            }
            val card = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = GradientDrawable().apply {
                    setColor(colors.surface)
                    setStroke(dp(1).coerceAtLeast(1), colors.border)
                    cornerRadius = dp(24).toFloat()
                }
            }
            fun heading(label: String, size: Float) = TextView(a).apply {
                text = label
                textSize = size
                setTextColor(colors.ink)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(dp(6), dp(8), dp(6), dp(8))
            }
            card.addView(heading("TerraT", 22f), FULL, WRAP)
            fun setting(label: String, key: String) {
                val control = Switch(a).apply {
                    text = label
                    textSize = 16f
                    minimumHeight = dp(52)
                    setPadding(dp(6), 0, dp(6), 0)
                    setTextColor(colors.ink)
                    thumbTintList = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(colors.accent, colors.hint)
                    )
                    isChecked = store.getBoolean(key, false)
                    setOnCheckedChangeListener { _, checked ->
                        safely(a) {
                            store.edit().putBoolean(key, checked).apply()
                            Feed.apply(a)
                        }
                    }
                }
                card.addView(control, FULL, WRAP)
            }
            setting("Чистый экран", "clear")
            setting("Автопрокрутка", "auto")
            card.addView(heading("Скорость", 15f), FULL, WRAP)
            val choices = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            card.addView(choices, FULL, WRAP)
            fun drawSpeed() {
                choices.removeAllViews()
                val current = store.getString("speed", "1.0")
                for (group in listOf("0.5", "1.0", "1.25", "1.5", "2.0", "3.0").chunked(3)) {
                    val line = LinearLayout(a)
                    group.forEach { speed ->
                        val button = action(speed.replace('.', ',') + "×", colors, current == speed) {
                            store.edit().putString("speed", speed).apply()
                            Feed.apply(a)
                            drawSpeed()
                        }
                        line.addView(button, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                            setMargins(dp(3), dp(3), dp(3), dp(3))
                        })
                    }
                    choices.addView(line, FULL, WRAP)
                }
            }
            drawSpeed()
            card.addView(action("Все настройки TerraT", colors, true) {
                dialog.dismiss()
                Panel.show(a, false)
            }, LinearLayout.LayoutParams(FULL, WRAP).apply { topMargin = dp(12) })
            dialog.setContentView(ScrollView(a).apply {
                setPadding(dp(10), dp(10), dp(10), dp(10))
                addView(card, FULL, WRAP)
            })
            dialog.setCanceledOnTouchOutside(true)
            dialog.setOnDismissListener { if (sheet === dialog) sheet = null }
            dialog.show()
            sheet = dialog
            dialog.window?.setLayout(root.width.coerceAtMost(dp(512)), WRAP)
        }
    }
}
