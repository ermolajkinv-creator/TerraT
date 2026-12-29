package dev.terra.t

import android.app.Activity
import android.content.Context
import android.view.MotionEvent
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** No target view, model or player is retained past the host screen's lifetime. */
object Feed {
    private val sessions = WeakHashMap<Activity, FeedScreen>()
    private val main = Handler(Looper.getMainLooper())
    private var player = WeakReference<Any>(null)

    internal fun activePlayer(): Any? = player.get()

    fun attach(a: Activity) {
        guard(a, "attach") {
            if (!a.isFinishing && !a.isDestroyed) sessions.getOrPut(a) { FeedScreen(a) }.refresh()
        }
    }

    fun detach(a: Activity) {
        guard(a, "detach") {
            sessions.remove(a)?.dispose()
            if (sessions.isEmpty()) player.clear()
        }
    }

    fun apply(a: Activity) = attach(a)

    internal inline fun <T> guard(c: Context, tag: String, fn: () -> T): T? {
        return try { fn() } catch (e: Throwable) {
            Logbook.error(c, "Feed/$tag", e)
            null
        }
    }

    private fun after(ctx: Context, method: Method, action: (Any, Array<Any?>, Any?) -> Any?) {
        guard(ctx, "install " + method.name) {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    guard(ctx, method.name) {
                        if (p.hasThrowable() || p.thisObject == null) return@guard
                        val value = p.result
                        val replacement = action(p.thisObject, p.args, value)
                        if (replacement !== value) p.result = replacement
                    }
                }
            })
        }
    }

    private fun methods(ctx: Context, loader: ClassLoader, name: String): List<Method> =
        guard(ctx, name) {
            Class.forName(name, false, loader).declaredMethods.filterNot {
                Modifier.isStatic(it.modifiers) || Modifier.isAbstract(it.modifiers) || it.isBridge
            }
        }.orEmpty()

    fun install(ctx: Context, loader: ClassLoader) {
        guard(ctx, "install") {
            val app = ctx.applicationContext ?: ctx
            val feeds = listOf(
                "com.ss.android.ugc.aweme.feed.model.FeedItemList",
                "com.ss.android.ugc.aweme.feed.model.FeedList"
            )
            var filters = 0
            for (name in feeds) {
                for (m in methods(app, loader, name)) {
                    if (m.name !in setOf("getItems", "getAwemeList", "getAwemes") ||
                        m.parameterCount != 0 || !List::class.java.isAssignableFrom(m.returnType) ||
                        !m.returnType.isAssignableFrom(ArrayList::class.java)) continue
                    after(app, m) { _, _, result ->
                        if (result is List<*>) filtered(app, result) else result
                    }
                    filters++
                }
            }
            // Only observe real playback starts, never create a second player or read its data source.
            var players = 0
            for (name in listOf(
                "com.ss.ttvideoengine.TTVideoEngine",
                "com.ss.ttvideoengine.TTVideoEngineImpl",
                MediaPlayer::class.java.name
            )) {
                for (m in methods(app, loader, name)) {
                    if (m.parameterCount != 0 || m.name !in setOf("start", "play", "resume")) continue
                    after(app, m) { instance, _, result ->
                        val candidate = WeakReference(instance)
                        main.post {
                            guard(app, "playback start") {
                                val engine = candidate.get() ?: return@guard
                                if (sessions.keys.any { it.hasWindowFocus() }) player = WeakReference(engine)
                            }
                        }
                        result
                    }
                    players++
                }
            }
            val dispatch = guard(app, "touch method") {
                Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            }
            if (dispatch != null) after(app, dispatch) { screen, args, result ->
                val event = args.firstOrNull() as? MotionEvent
                if (screen is Activity && event != null) {
                    HostMenu.touch(screen, event)
                    sessions[screen]?.onTouch(event)
                }
                result
            }
            Logbook.info(app, "Feed: $filters list methods, $players playback methods")
        }
    }

    private val modelMethods = WeakHashMap<Class<*>, Map<String, Method>>()

    private fun read(ctx: Context, item: Any, name: String): Any? = guard(ctx, "model.$name") {
        val klass = item.javaClass
        val methods = synchronized(modelMethods) {
            modelMethods.getOrPut(klass) {
                klass.methods.filter { it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) }
                    .associateBy { it.name }
            }
        }
        methods[name]?.invoke(item)
    }

    // Work on a copy: host-side pagination and the source list must not be mutated in place.
    private fun filtered(ctx: Context, items: List<*>): List<*> {
        val settings = prefs(ctx)
        val ads = settings.getBoolean("ads", false)
        val live = settings.getBoolean("live", false)
        val tokens = keywords(settings.getString("words", "").orEmpty())
        if (!ads && !live && tokens.isEmpty()) return items
        val kept = items.filterNotTo(ArrayList<Any?>()) { item ->
            if (item == null || !item.javaClass.simpleName.contains("Aweme")) false
            else (ads && (read(ctx, item, "isAd") == true || read(ctx, item, "isAdAweme") == true)) ||
                (live && (read(ctx, item, "isLive") == true || read(ctx, item, "isLiveStream") == true ||
                    read(ctx, item, "getAwemeType") == 101)) ||
                (tokens.isNotEmpty() && matches(read(ctx, item, "getDesc") as? String, tokens))
        }
        return if (kept.size == items.size) items else kept
    }

    internal fun keywords(input: String) = input.split(',', '\n', '\r').map { it.trim() }
        .filter { it.isNotEmpty() }.distinct().take(500)

    internal fun matches(text: String?, words: List<String>) =
        text != null && words.any { text.contains(it, ignoreCase = true) }
}
