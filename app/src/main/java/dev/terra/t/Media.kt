package dev.terra.t

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.widget.Toast
import java.lang.ref.WeakReference

/** Captures the selected item only. Scrolling can prefetch unrelated Aweme.getVideo() values. */
internal object MediaHooks {
    private const val ITEM = "com.ss.android.ugc.aweme.feed.model.Aweme"

    fun install(ctx: Context, loader: ClassLoader) {
        val store = prefs(ctx)
        // For each target build check the selection callback in JADX. Map the selected holder's
        // Aweme getter and the three URL model getters below, not every request in the process.
        val holders = listOf("com.ss.android.ugc.aweme.feed.adapter.VideoViewHolder",
            "com.ss.android.ugc.aweme.feed.adapter.BaseFeedViewHolder",
            "com.ss.android.ugc.aweme.feed.adapter.FeedVideoViewHolder")
        var count = 0
        for (owner in holders) {
            for (method in Hooks.methods(ctx, loader, owner) {
                it.name in setOf("onViewHolderSelected", "onSelected", "onPageSelected")
            }) {
                Hooks.on(ctx, method) { p ->
                    Media.current = null
                    if (!store.getBoolean("save", false)) return@on
                    val item = p.args.firstOrNull { it?.javaClass?.name == ITEM }
                        ?: read(ctx, p.thisObject, "getAweme", "getCurrentAweme") ?: return@on
                    if (item.javaClass.name == ITEM) Media.current = WeakReference(item)
                }
                count++
            }
            for (m in Hooks.methods(ctx, loader, owner) { it.name == "onViewHolderUnSelected" }) {
                Hooks.on(ctx, m) { p ->
                    if (Media.current?.get() === read(ctx, p.thisObject, "getAweme", "getCurrentAweme"))
                        Media.current = null
                }
            }
        }
        // Local UI flag only. This cannot generate a download URL or grant server-side access.
        for (m in Hooks.methods(ctx, loader, ITEM) {
            it.name in setOf("isPreventDownload", "getPreventDownload") &&
                it.parameterCount == 0 && it.returnType == Boolean::class.javaPrimitiveType
        }) Hooks.on(ctx, m) { if (store.getBoolean("save", false)) it.result = false }
        Logbook.info(ctx, "Методы выбора ролика · $count")
    }

    private fun read(ctx: Context, obj: Any?, vararg names: String): Any? {
        if (obj == null) return null
        return safely(ctx, "Media/" + names.first()) {
            val methods = obj.javaClass.methods
            names.firstNotNullOfOrNull { name ->
                methods.firstOrNull { it.parameterCount == 0 && it.name == name }?.invoke(obj)
            }
        }
    }

    fun url(ctx: Context, item: Any, audio: Boolean): String? {
        // Example mappings for an unobfuscated model:
        // Aweme.getVideo() -> Video.getPlayAddr() -> UrlModel.getUrlList()
        // Aweme.getMusic() -> Music.getPlayUrl() -> UrlModel.getUrlList()
        // Use the ordinary playback URL, never re-sign, strip a watermark, or request DRM keys.
        val track = read(ctx, item, if (audio) "getMusic" else "getVideo")
        val address = if (audio) read(ctx, track, "getPlayUrl", "getPlayAddr")
            else read(ctx, track, "getPlayAddr")
        val urls = if (address is String) listOf(address) else
            read(ctx, address, "getUrlList", "getUrls") as? List<*> ?: return null
        return urls.filterIsInstance<String>().firstOrNull {
            safely(ctx, "Media/cdn") { LinkPolicy.media(it) } == true
        }
    }
}

internal object Media {
    @Volatile var current: WeakReference<Any>? = null

    fun save(a: Activity, audio: Boolean) {
        fun notify(text: String) = Toast.makeText(a, text, Toast.LENGTH_LONG).show()
        if (!prefs(a).getBoolean("save", false)) return notify("Включи сохранение и открой ролик заново.")
        val item = current?.get() ?: return notify("Не удалось определить ролик. Перелистни ленту или проверь журнал.")
        val url = MediaHooks.url(a, item, audio) ?: return notify("Нет доступной прямой ссылки для этого ролика.")
        val path = Uri.parse(url).path.orEmpty().lowercase()
        val mp3 = audio && (path.endsWith(".mp3") || ".mp3~" in path)
        val ext = if (!audio) "mp4" else if (mp3) "mp3" else "m4a"
        if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return notify("Потоковые плейлисты не поддерживаются.")
        AlertDialog.Builder(a).setTitle("TerraT · " + if (audio) "Аудио" else "Видео")
            .setMessage("Сохраняй только свои материалы или файлы с разрешением правообладателя. Продолжить?")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val ok = safely(a, "Media/download") {
                    check(prefs(a).getBoolean("save", false) && current?.get() === item)
                    val name = "TerraT-" + System.currentTimeMillis() + "-" + SystemClock.uptimeMillis() % 1000 + "." + ext
                    val request = DownloadManager.Request(Uri.parse(url)).setTitle(name)
                        .setMimeType(if (!audio) "video/mp4" else if (mp3) "audio/mpeg" else "audio/mp4")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "TerraT/$name")
                    check(a.getSystemService(DownloadManager::class.java).enqueue(request) >= 0)
                    true
                }
                notify(if (ok == true) "Добавлено в очередь загрузок" else "Загрузка недоступна. Проверь журнал.")
            }.show()
    }
}
