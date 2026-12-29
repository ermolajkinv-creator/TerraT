package dev.terra.t

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Inputs are selected locally. No remote URL or path is accepted from a plugin. */
object Plugins {
    private const val MAX_PLUGINS = 32
    private const val ENABLE = "tph.enabled."
    private const val TRUST = "tph.dex."
    private val cache = mutableMapOf<String, Cached>()
    private data class Cached(val modified: Long, val bytes: Long, val info: PluginInfo)
    private var loaded = false

    private inline fun <T> guarded(c: Context, task: String, fn: () -> T): T {
        try {
            return fn()
        } catch (e: Throwable) {
            Logbook.error(c, "TPH/$task", e)
            throw e
        }
    }

    private fun root(c: Context): File {
        val dir = File(c.filesDir, "terrat_plugins")
        check(dir.isDirectory || dir.mkdirs()) { "Нет доступа к каталогу плагинов" }
        return dir
    }

    private fun file(c: Context, id: String): File {
        Tph.checkId(id)
        return File(root(c), "$id.tph")
    }

    private fun archive(f: File): TphArchive {
        require(f.isFile && !Files.isSymbolicLink(f.toPath()) && f.length() <= Tph.MAX_BYTES)
        val a = Tph.parse(f.inputStream().use { Tph.read(it) })
        require(f.nameWithoutExtension == a.info.id)
        return a
    }

    private fun stored(c: Context) = root(c).listFiles()
        ?.filter { it.isFile && it.extension == "tph" }?.sortedBy { it.name } ?: emptyList()

    private fun enabled(c: Context, info: PluginInfo): Boolean =
        prefs(c).getString(ENABLE + info.id, "") == info.sha256 &&
            (!info.hasDex || prefs(c).getString(TRUST + info.id, "") == info.sha256)

    @Synchronized
    fun list(ctx: Context): List<PluginInfo> {
        return try {
            stored(ctx).take(MAX_PLUGINS).mapNotNull { f ->
                try {
                    val previous = cache[f.path]
                    val info = if (previous != null && f.lastModified() == previous.modified &&
                        f.length() == previous.bytes
                    ) previous.info else archive(f).info.also {
                        cache[f.path] = Cached(f.lastModified(), f.length(), it)
                    }
                    info.copy(enabled = enabled(ctx, info))
                } catch (e: Throwable) {
                    Logbook.error(ctx, "TPH/list", e)
                    null
                }
            }
        } catch (e: Throwable) {
            Logbook.error(ctx, "TPH/list", e)
            emptyList()
        }
    }

    @Synchronized
    fun importFile(ctx: Context, input: InputStream): PluginInfo = guarded(ctx, "import") {
        val bytes = Tph.read(input)
        val info = Tph.parse(bytes).info
        val dir = root(ctx)
        val dest = file(ctx, info.id)
        require(!dest.exists()) { "Этот id уже занят. Сначала удали старую версию." }
        require(stored(ctx).size < MAX_PLUGINS) { "Лимит плагинов — 32" }
        val tmp = File.createTempFile("import-", ".tmp", dir)
        try {
            FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
            check(prefs(ctx).edit().remove(ENABLE + info.id).remove(TRUST + info.id).commit())
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE)
            cache[dest.path] = Cached(dest.lastModified(), dest.length(), info)
        } finally {
            tmp.delete()
        }
        Logbook.info(ctx, "TPH + " + info.id)
        info
    }

    /** Call exclusively from the positive button of a dedicated executable-code warning. */
    @Synchronized
    fun allowDex(ctx: Context, id: String, sha256: String) = guarded(ctx, "trust") {
        val info = archive(file(ctx, id)).info
        require(info.hasDex && info.sha256 == sha256) { "Содержимое плагина изменилось" }
        check(prefs(ctx).edit().putString(TRUST + id, sha256).commit())
    }

    @Synchronized
    fun setEnabled(ctx: Context, id: String, enabled: Boolean) = guarded(ctx, "toggle") {
        val f = file(ctx, id)
        val settings = prefs(ctx)
        val change = settings.edit()
        if (enabled) {
            val info = archive(f).info
            require(!info.hasDex || settings.getString(TRUST + id, "") == info.sha256) {
                "Сначала подтверди доверие к коду patch.dex"
            }
            change.putString(ENABLE + id, info.sha256)
        } else change.remove(ENABLE + id).remove(TRUST + id)
        check(change.commit()) { "Не удалось записать настройки плагина" }
        Logbook.info(ctx, "TPH $id • " + if (enabled) "on" else "off")
    }

    @Synchronized
    fun delete(ctx: Context, id: String) = guarded(ctx, "delete") {
        val f = file(ctx, id)
        check(prefs(ctx).edit().remove(ENABLE + id).remove(TRUST + id).commit())
        cache.remove(f.path)
        check(!f.exists() || f.delete()) { "Не удалось удалить плагин" }
        Logbook.info(ctx, "TPH − $id")
    }

    @Suppress("DEPRECATION")
    private fun active(ctx: Context, action: (TphArchive) -> Unit) {
        try {
            val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
            for (file in stored(ctx).take(MAX_PLUGINS)) {
                if (!prefs(ctx).contains(ENABLE + file.nameWithoutExtension)) continue
                try {
                    val a = archive(file)
                    if (!enabled(ctx, a.info)) {
                        Logbook.info(ctx, "TPH • изменён файл " + a.info.id)
                    } else if (!a.matches(version)) {
                        Logbook.info(ctx, "TPH • другая версия приложения для " + a.info.id)
                    } else action(a)
                } catch (e: Throwable) {
                    Logbook.error(ctx, "TPH/read", e)
                }
            }
        } catch (e: Throwable) {
            Logbook.error(ctx, "TPH/load", e)
        }
    }

    @Synchronized
    fun load(ctx: Context, loader: ClassLoader) {
        if (loaded) return
        loaded = true
        active(ctx) { TphHooks.install(ctx, loader, it, root(ctx)) }
    }

    /** Offline UI preview. There is no Xposed dependency and no code execution on this path. */
    @Synchronized
    fun previewText(ctx: Context, defaultText: String): String {
        var result = defaultText
        active(ctx) { archive ->
            if (archive.dex == null) {
                val rule = archive.rules.find { it.owner == Tph.GREETING }
                if (rule != null) result = rule.value as String
            }
        }
        return result
    }
}
