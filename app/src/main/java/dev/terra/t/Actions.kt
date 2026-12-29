package dev.terra.t

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.InputStream
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.util.Locale
import java.util.WeakHashMap
import org.json.JSONObject
import org.json.JSONTokener

/** Explicit schema. Restoring settings can never grant plugin trust or replace the log. */
internal object Backup {
    private const val FORMAT = "TerraT/1"
    private val flags = setOf(
        "amoled", "blackTik", "clear", "ads", "live", "seek", "hold", "auto",
        "save", "ghostDm", "ghostViews", "cleanLink", "copy"
    )
    private val keys = flags + setOf("speed", "region", "words", "badgeX", "badgeY")
    private val speeds = setOf("0.5", "1.0", "1.25", "1.5", "2.0", "3.0")

    private fun checked(key: String, value: Any): Any {
        val valid = when (key) {
            in flags -> value is Boolean
            "speed" -> value is String && value in speeds
            "region" -> value is String && (value.isEmpty() || value in Locale.getISOCountries())
            "words" -> value is String && value.length <= 8192 &&
                value.none { it < ' ' && it !in "\r\n\t" } && Charsets.UTF_8.newEncoder().canEncode(value)
            "badgeX", "badgeY" -> value is Number && value.toDouble() in 0.0..1.0
            else -> false
        }
        require(valid) { "Неизвестный параметр или недопустимое значение" }
        return if (value is Number) value.toFloat() else value
    }

    fun encode(values: Map<String, *>): String {
        val json = JSONObject().put("format", FORMAT)
        for (key in keys) values[key]?.let { json.put(key, checked(key, it)) }
        return json.toString(2)
    }

    fun decode(input: InputStream): Map<String, Any> {
        val bytes = Tph.read(input, 64 * 1024)
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        require('\u0000' !in text)
        val parser = JSONTokener(text)
        val json = parser.nextValue() as? JSONObject ?: error("Нужен JSON TerraT")
        require(json.opt("format") == FORMAT && parser.nextClean().code == 0) { "Неизвестный формат" }
        return json.keys().asSequence().filter { it != "format" }.associateWith {
            checked(it, json.get(it))
        }
    }

    fun restore(ctx: Context, input: InputStream) {
        // Validate the entire file before touching even one preference.
        val updates = decode(input)
        val edit = prefs(ctx).edit()
        for (key in keys) {
            when (val value = updates[key]) {
                null -> edit.remove(key)
                is Boolean -> edit.putBoolean(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
            }
        }
        check(edit.commit()) { "Не удалось записать настройки" }
    }
}

object Actions {
    private data class Request(val command: String, val code: Int)
    // Only the activity that opened our picker can deliver its result. UI thread only.
    private val pending = WeakHashMap<Activity, Request>()

    fun run(a: Activity, command: String) {
        try {
            when (command) {
                "changed" -> if (a !is PreviewActivity) Feed.apply(a)
                "hide" -> if (a !is PreviewActivity) Badge.hide(a)
                "video", "audio" -> if (a !is PreviewActivity) Media.save(a, command == "audio")
                "plugin", "backup", "restore", "logs" -> open(a, command)
                else -> error("Неизвестная команда TerraT")
            }
        } catch (e: Throwable) {
            Logbook.error(a, "Actions.$command", e)
            toast(a, "Действие недоступно. Подробности в журнале TerraT.")
        }
    }

    private fun open(a: Activity, command: String) {
        if (pending.containsKey(a)) return
        val read = command == "plugin" || command == "restore"
        val intent = Intent(if (read) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = when {
            read -> "*/*" // .tph has no registered MIME type. Some providers also mislabel JSON.
            command == "logs" -> "text/plain"
            else -> "application/json"
        }
        if (command == "plugin") intent.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        if (!read) intent.putExtra(Intent.EXTRA_TITLE,
            if (command == "logs") "TerraT.log.txt" else "TerraT.json")
        val code = java.util.concurrent.ThreadLocalRandom.current().nextInt(0x4100, 0x7f00)
        pending[a] = Request(command, code)
        try {
            a.startActivityForResult(intent, code)
        } catch (e: Throwable) {
            pending.remove(a)
            throw e
        }
    }

    fun result(a: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        val request = pending[a] ?: return false
        if (request.code != requestCode) return false
        pending.remove(a)
        if (resultCode != Activity.RESULT_OK) return true
        try {
            val uri = requireNotNull(data?.data)
            require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
            val ctx = a.applicationContext
            val owner = WeakReference(a)
            Panel.worker.execute {
                val status = try {
                    exchange(ctx, request.command, uri)
                } catch (e: Throwable) {
                    Logbook.error(ctx, "Actions.${request.command}", e)
                    null
                }
                owner.get()?.let { host ->
                    host.runOnUiThread {
                        if (!host.isDestroyed && !host.isFinishing) {
                            if (status != null && request.command == "restore") run(host, "changed")
                            Panel.reload(host)
                            toast(host, status ?: "Не удалось обработать файл. Проверь журнал TerraT.")
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            Logbook.error(a, "Actions.result", e)
            toast(a, "Файл недоступен")
        }
        return true
    }

    private fun exchange(ctx: Context, command: String, uri: Uri): String {
        val resolver = ctx.contentResolver
        return when (command) {
            "plugin" -> {
                val p = checkNotNull(resolver.openInputStream(uri)).use { Plugins.importFile(ctx, it) }
                "Импортирован плагин «${p.name}». Включи его в списке."
            }
            "restore" -> {
                checkNotNull(resolver.openInputStream(uri)).use { Backup.restore(ctx, it) }
                "Настройки восстановлены"
            }
            "backup", "logs" -> {
                val text = if (command == "logs") Logbook.read(ctx) else Backup.encode(prefs(ctx).all)
                checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
                if (command == "logs") "Журнал сохранён" else "Настройки сохранены"
            }
            else -> error("Неизвестный формат файла")
        }
    }

    private fun toast(a: Activity, message: String) {
        try {
            Toast.makeText(a, message, Toast.LENGTH_LONG).show()
        } catch (e: Throwable) {
            Logbook.error(a, "Actions.toast", e)
        }
    }
}
