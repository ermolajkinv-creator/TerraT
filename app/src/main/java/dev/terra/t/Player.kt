package dev.terra.t

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Named TTVideoEngine methods vary. Ignore unknown signatures and unsupported units. */
private class Playback(private val ctx: Context, obj: Any) {
    private val reference = WeakReference(obj)
    private val methods = Feed.guard(ctx, "player methods") { obj.javaClass.methods.toList() }.orEmpty()
    private fun find(names: List<String>, type: Class<*>? = null): Method? =
        Feed.guard(ctx, "player lookup") {
            val accepted = type?.let { arrayOf(it) } ?: emptyArray<Class<*>>()
            names.firstNotNullOfOrNull { name ->
                methods.firstOrNull { it.name == name && it.parameterTypes.contentEquals(accepted) }
            }
        }
    private val length = find(listOf("getDuration"))
    private val position = find(listOf("getCurrentPlaybackTime", "getCurrentPosition"))
    private val seek = find(listOf("seekTo", "seekToMillis"), Int::class.javaPrimitiveType)
        ?: find(listOf("seekTo", "seekToMillis"), Long::class.javaPrimitiveType)
    private val floatSetter = find(listOf("setPlaybackSpeed", "setSpeed"), Float::class.javaPrimitiveType)
    private val paramSetter = find(listOf("setPlaybackParams"), PlaybackParams::class.java)
    private val paramGetter = find(listOf("getPlaybackParams"))
    private var original: Float? = null
    private var requested = 1f
    private var failed = false

    fun owns(obj: Any?) = obj != null && obj === reference.get()
    fun canSeek() = seek != null
    fun seek(percent: Int) {
        val target = reference.get() ?: return
        val method = seek ?: return
        val total = duration()
        if (total <= 0) return
        Feed.guard(ctx, "seek") {
            val ms = total.toLong() * percent.coerceIn(0, 1000) / 1000L
            if (method.parameterTypes[0] == Long::class.javaPrimitiveType) method.invoke(target, ms)
            else method.invoke(target, ms.toInt())
        }
    }
    fun duration() = value(length)
    fun current() = value(position)
    private fun value(m: Method?): Int {
        val target = reference.get() ?: return -1
        if (failed || m == null) return -1
        val result = Feed.guard(ctx, "player read") { (m.invoke(target) as? Number)?.toInt() }
        if (result == null) failed = true // released engines must not flood the event log
        return result ?: -1
    }
    fun speed(rate: Float) {
        if (requested == rate) return
        requested = rate
        val target = reference.get() ?: return
        Feed.guard(ctx, "rate") {
            // Changing playbackParams on a paused MediaPlayer would restart playback.
            if (target is MediaPlayer && !target.isPlaying) {
                requested = 1f
                return@guard
            }
            val change = if (paramSetter != null && floatSetter == null) {
                val params = paramGetter?.invoke(target) as? PlaybackParams ?: PlaybackParams().allowDefaults()
                if (original == null) original = params.speed
                val desired = if (rate == 1f) original ?: 1f else rate
                paramSetter.invoke(target, params.setSpeed(desired))
                true
            } else if (floatSetter != null) {
                floatSetter.invoke(target, rate)
                true
            } else false
            if (!change) Logbook.info(ctx, "No supported playback speed setter")
        }
    }
}

internal class FeedScreen(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = prefs(activity)
    private val decor get() = activity.window.decorView as? ViewGroup
    private val density get() = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val hidden = WeakHashMap<View, Int>()
    private val colors = WeakHashMap<View, ColorDrawable>()
    private val ids = HashMap<Int, String>()
    private var overlay: FrameLayout? = null
    private var slider: SeekBar? = null
    private var reveal: TextView? = null
    private var engine: Playback? = null
    private var dragging = false
    private var held = false
    private var lastPosition = -1
    private var lastDuration = -1
    private var lastNext = 0L
    private var lastScan = 0L
    private var video = WeakReference<View>(null)
    private var pager = WeakReference<View>(null)
    private var copyFields = emptyList<WeakReference<TextView>>()
    private var speed = 1f
    private fun enabled(key: String) = prefs.getBoolean(key, false)

    private val update = object : Runnable {
        override fun run() {
            Feed.guard(activity, "tick") {
                if (activity.isFinishing || activity.isDestroyed || decor == null) return@guard
                val focused = activity.hasWindowFocus()
                if (focused && SystemClock.uptimeMillis() - lastScan >= 750L) scan()
                val onFeed = focused && video.get()?.isShown == true
                overlay?.visibility = if (onFeed) View.VISIBLE else View.GONE
                if (onFeed) tickPlayer() else {
                    endGesture()
                    engine?.speed(1f)
                    lastPosition = -1
                }
                main.postDelayed(this, if (onFeed && (enabled("seek") || enabled("auto"))) 240L else 750L)
            }
        }
    }

    fun refresh() {
        main.removeCallbacks(update)
        endGesture()
        lastScan = 0L
        speed = prefs.getString("speed", "1.0")?.toFloatOrNull()
            ?.takeIf { it in listOf(.5f, 1f, 1.25f, 1.5f, 2f, 3f) } ?: 1f
        if (speed == 1f && listOf("ads", "blackTik", "seek", "hold", "clear", "auto", "copy").none(::enabled)) {
            dispose()
            return
        }
        main.post(update)
    }

    fun dispose() {
        main.removeCallbacks(update)
        endGesture()
        engine?.speed(1f)
        engine = null
        lastPosition = -1
        lastDuration = -1
        dragging = false
        video.clear()
        pager.clear()
        copyFields = emptyList()
        restore(emptySet(), emptySet())
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
        reveal = null
        slider = null
    }

    private fun tickPlayer() {
        val obj = Feed.activePlayer()
        if (engine?.owns(obj) != true && (engine != null || obj != null)) {
            engine?.speed(1f)
            engine = obj?.let { Playback(activity.applicationContext, it) }
            lastPosition = -1
            lastDuration = -1
        }
        val p = engine
        p?.speed(if (held) 2f else speed)
        val seek = enabled("seek")
        val auto = enabled("auto")
        if (p == null || (!seek && !auto)) {
            slider?.visibility = View.GONE
            return
        }
        val duration = p.duration()
        val ms = p.current()
        val valid = duration > 0 && ms >= 0
        val show = valid && seek && p.canSeek()
        slider?.visibility = if (show) View.VISIBLE else View.GONE
        if (dragging || !valid) {
            lastPosition = -1
            return
        }
        if (show) slider?.progress = (ms.toLong() * 1000 / duration).toInt().coerceIn(0, 1000)
        // Count only an observed transition across the end. Swipes and manual seeks reset state.
        if (auto && lastDuration == duration && lastPosition >= 0 && duration >= 500) {
            val looped = lastPosition >= duration - min(600, duration / 3) && ms < min(500, duration / 3)
            val ended = ms >= duration && lastPosition < duration
            if (looped || ended) next()
        }
        lastPosition = ms
        lastDuration = duration
    }

    private fun next() {
        val container = pager.get() ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastNext < 1200 || !container.isShown || !activity.hasWindowFocus()) return
        lastNext = now
        Feed.guard(activity, "next") {
            if (container.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
                return@guard
            val api = container.javaClass.methods
            val current = api.firstOrNull { it.name == "getCurrentItem" && it.parameterCount == 0 }
                ?.invoke(container) as? Int ?: return@guard
            val set = api.firstOrNull { it.name == "setCurrentItem" &&
                it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)) }
            set?.invoke(container, current + 1, true)
        }
    }

    private fun controls() {
        if (overlay != null) return
        val container = FrameLayout(activity).apply { isClickable = false }
        val bar = SeekBar(activity).apply {
            max = 1000
            contentDescription = "TerraT · Перемотка"
            visibility = View.GONE
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
                override fun onProgressChanged(bar: SeekBar, position: Int, byUser: Boolean) {
                    if (byUser && !dragging) Feed.guard(activity, "seek change") { engine?.seek(position) }
                }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    dragging = false
                    lastPosition = -1
                    Feed.guard(activity, "seek end") { engine?.seek(bar.progress) }
                }
            })
        }
        val restore = TextView(activity).apply {
            text = "Показать интерфейс"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(16), 0, dp(16), 0)
            background = GradientDrawable().apply {
                setColor(0xB0222226.toInt())
                cornerRadius = dp(24).toFloat()
            }
            setOnClickListener {
                Feed.guard(activity, "reveal") {
                    prefs.edit().putBoolean("clear", false).apply()
                    refresh()
                }
            }
        }
        container.addView(bar, FrameLayout.LayoutParams(-1, dp(42), Gravity.BOTTOM).apply {
            bottomMargin = dp(54)
            setMargins(dp(10), 0, dp(10), bottomMargin)
        })
        container.addView(restore, FrameLayout.LayoutParams(-2, dp(46), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(70)
        })
        activity.addContentView(container, ViewGroup.LayoutParams(-1, -1))
        overlay = container
        reveal = restore
        slider = bar
    }

    private fun title(v: View): String {
        val id = v.id
        val resource = if (id <= 0) "" else ids.getOrPut(id) {
            try { v.resources.getResourceEntryName(id) } catch (_: android.content.res.Resources.NotFoundException) {
                "" // runtime-generated view ID
            }
        }
        return (resource + " " + v.javaClass.simpleName).lowercase()
    }

    private fun String.hasAny(vararg keys: String) = keys.any { contains(it) }

    private fun scan() {
        lastScan = SystemClock.uptimeMillis()
        val root = decor ?: return
        val black = enabled("blackTik")
        val ads = enabled("ads")
        val copy = enabled("copy")
        val clear = enabled("clear")
        val toHide = hashSetOf<View>()
        val chrome = hashSetOf<View>()
        val dark = hashSetOf<View>()
        val fields = mutableListOf<WeakReference<TextView>>()
        var surface: View? = null
        var carousel: View? = null
        val region = Rect()
        var visits = 0

        fun visit(v: View, page: Boolean, parentPager: View?) {
            if (++visits > 850 || v === overlay || v.visibility == View.GONE ||
                (v.visibility == View.INVISIBLE && v !in hidden)) return
            val name = title(v)
            val active = page || name.hasAny("comment", "setting", "profile", "chat", "inbox", "message", "direct_msg")
            val possiblePager = if (name.hasAny("verticalviewpager", "verticalpager", "feed_pager", "feedviewpager", "feedpager")) v else parentPager
            if (black && active && v.background is ColorDrawable && v !== root) {
                val color = (v.background as ColorDrawable).color
                val max = max(Color.red(color), max(Color.green(color), Color.blue(color)))
                val min = min(Color.red(color), min(Color.green(color), Color.blue(color)))
                if ((Color.alpha(color) == 255 && max in 1..60 && max - min <= 9) ||
                    (v in colors && color == Color.BLACK)) dark.add(v)
            }
            if (ads && name.hasAny("promo_banner", "ad_banner", "promobanner", "adbanner", "sponsored_banner"))
                toHide.add(v)
            val description = name.hasAny("video_desc", "feed_desc", "aweme_desc", "videodesc", "feeddesc", "desc_text", "video_caption", "description_text")
            val comment = name.hasAny("comment_text", "comment_content", "commentcontent", "commenttext")
            if (copy && v is TextView && v !is EditText && (description || comment) && !v.text.isNullOrBlank() && v.isShown)
                fields.add(WeakReference(v))
            if (clear && (description || name.hasAny("like_button", "digg_button", "digg_layout", "feed_avatar", "avatar_layout", "diggview", "feedlike", "avatarview", "iv_avatar")))
                chrome.add(v)
            if ((v is TextureView || v is SurfaceView || name.hasAny("video_player", "feedplayer", "player_root", "playerview")) &&
                v.getGlobalVisibleRect(region) && region.width() > root.width * .55f && region.height() > root.height * .35f &&
                !active && (possiblePager != null || activity.javaClass.simpleName.lowercase().hasAny("main", "feed", "detail", "video"))) {
                surface = v
                carousel = possiblePager
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                if (visits > 850) break
                val child = v.getChildAt(i) ?: continue
                visit(child, active, possiblePager)
            }
        }

        val page = activity.javaClass.simpleName.lowercase().hasAny("comment", "setting", "profile", "chat", "inbox", "message")
        visit(root, page, null)
        copyFields = fields
        if (video.get() !== surface) {
            endGesture()
            lastPosition = -1
        }
        video = WeakReference(surface)
        pager = WeakReference(carousel)
        if (surface != null) toHide.addAll(chrome)
        restore(toHide, dark)
        for (v in toHide) {
            if (v !in hidden) hidden[v] = v.visibility
            // Preserve layout space, but do not leave invisible clickable controls behind.
            v.visibility = View.INVISIBLE
        }
        for (v in dark) {
            val bg = v.background as? ColorDrawable ?: continue
            if (bg.color != Color.BLACK) {
                colors[v] = bg
                v.background = ColorDrawable(Color.BLACK)
            }
        }
        if (surface != null && (clear || enabled("seek"))) controls()
        reveal?.visibility = if (clear) View.VISIBLE else View.GONE
    }

    private fun restore(keep: Set<View>, dark: Set<View>) {
        hidden.keys.toList().forEach { v ->
            if (v !in keep) hidden.remove(v)?.let { if (v.visibility == View.INVISIBLE) v.visibility = it }
        }
        colors.keys.toList().forEach { v ->
            if (v !in dark) colors.remove(v)?.let {
                if ((v.background as? ColorDrawable)?.color == Color.BLACK) v.background = it
            }
        }
    }

    private var x = 0f
    private var y = 0f
    private var gesture: Runnable? = null
    private fun endGesture() {
        gesture?.let { main.removeCallbacks(it) }
        gesture = null
        if (held) engine?.speed(speed)
        held = false
    }

    private fun inside(v: View?): Boolean {
        val area = Rect()
        return v != null && v.isShown && v.getGlobalVisibleRect(area) && area.contains(x.toInt(), y.toInt())
    }

    // Observe the event only. Never swallow or inject a touch into TikTok.
    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                endGesture()
                if (!activity.hasWindowFocus()) return
                x = event.rawX
                y = event.rawY
                if (inside(slider) || inside(reveal)) return
                val field = copyFields.firstOrNull { inside(it.get()) }
                if (field == null && (!enabled("hold") || !inside(video.get()))) return
                val task = Runnable {
                    Feed.guard(activity, "long press") {
                        if (!activity.hasWindowFocus()) return@guard
                        val tv = field?.get()
                        if (tv != null && enabled("copy") && inside(tv)) {
                            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("TerraT", tv.text.toString()))
                            Toast.makeText(activity, "Скопировано", Toast.LENGTH_SHORT).show()
                        } else if (field == null && enabled("hold") && inside(video.get())) {
                            held = true
                            engine?.speed(2f)
                        }
                    }
                }
                gesture = task
                main.postDelayed(task, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val limit = ViewConfiguration.get(activity).scaledTouchSlop
                if (abs(x - event.rawX) > limit || abs(y - event.rawY) > limit) {
                    lastPosition = -1
                    endGesture()
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN -> endGesture()
        }
    }
}
