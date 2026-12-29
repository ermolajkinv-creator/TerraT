package dev.terra.t

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import java.util.ArrayDeque

fun prefs(ctx: Context): SharedPreferences =
    ctx.getSharedPreferences("terrat_prefs", Context.MODE_PRIVATE)

object Greeting {
    @JvmStatic fun text(): String = "TerraT · Готов к подключению плагинов"
}

object Logbook {
    private const val KEY = "log.entries"
    private const val LIMIT = 160
    private val early = ArrayDeque<String>()
    private val urls = Regex("(?i)(?:https?|content|file)://\\S+")
    private val last = LinkedHashMap<String, Long>()
    private val logging = ThreadLocal<Boolean>()

    // Exceptions can contain signed URLs, chat text and file paths. Keep only the class and code location.
    fun error(ctx: Context?, tag: String, t: Throwable) {
        try {
            val site = t.stackTrace.firstOrNull { it.className.startsWith("dev.terra.t.") }
            val key = tag.take(100) + " · " + t.javaClass.simpleName + (site?.let { " · ${it.fileName}:${it.lineNumber}" } ?: "")
            append(ctx, key, true)
        } catch (_: Throwable) { Log.w("TerraT", "Cannot record error") }
    }

    fun info(ctx: Context?, text: String) = append(ctx, text, false)

    @Synchronized private fun append(ctx: Context?, text: String, throttle: Boolean) {
        if (logging.get() == true) return
        logging.set(true)
        try {
            val safe = urls.replace(text.take(260), "[URL]").replace('\n', ' ').replace('\r', ' ')
            val now = SystemClock.elapsedRealtime()
            if (throttle && now - (last[safe] ?: -60000L) < 60000) return
            last[safe] = now
            if (last.size > LIMIT) last.remove(last.keys.first())
            val line = "${System.currentTimeMillis() / 1000} · $safe"
            if (ctx == null) {
                if (early.size == 24) early.removeFirst()
                early.add(line)
            } else {
                val store = prefs(ctx)
                val lines = store.getString(KEY, "").orEmpty().lines().filter(String::isNotBlank) + early + line
                store.edit().putString(KEY, lines.takeLast(LIMIT).joinToString("\n")).apply()
                early.clear()
            }
        } catch (_: Throwable) {
            Log.w("TerraT", "Private log unavailable")
        } finally { logging.remove() }
    }

    @Synchronized fun read(ctx: Context): String =
        try { prefs(ctx).getString(KEY, "").orEmpty() }
        catch (e: Throwable) { error(null, "log.read", e); "" }

    @Synchronized fun clear(ctx: Context) {
        try {
            early.clear()
            last.clear()
            prefs(ctx).edit().remove(KEY).apply()
        } catch (e: Throwable) { error(null, "log.clear", e) }
    }
}

internal inline fun <T> safely(ctx: Context?, tag: String, action: () -> T): T? =
    try { action() } catch (e: Throwable) { Logbook.error(ctx, tag, e); null }
