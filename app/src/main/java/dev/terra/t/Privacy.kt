package dev.terra.t

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

internal object Privacy {
    private val regionHeaders = setOf("x-tt-store-region", "x-tt-region", "x-region", "x-country-code")
    private val busy = ThreadLocal<Boolean>()

    fun install(ctx: Context, loader: ClassLoader) {
        val store = prefs(ctx)
        fun region() = store.getString("region", null)?.takeIf { it.length == 2 }
        fun updateHeader(p: Call) {
            val header = p.args.getOrNull(0) as? String ?: return
            if (header.lowercase() !in regionHeaders) return
            val code = region() ?: return
            p.args[1] = if (header.startsWith("x-tt-", true)) code.lowercase() else code
        }
        for (api in listOf(TelephonyManager::class.java, Locale::class.java)) {
            val names = if (api == Locale::class.java) setOf("getCountry")
                else setOf("getSimCountryIso", "getNetworkCountryIso")
            for (method in Hooks.methods(ctx, loader, api.name) {
                it.name in names && it.parameterCount == 0 && it.returnType == String::class.java
            }) {
                Hooks.on(ctx, method) {
                    if (busy.get() == true) return@on
                    busy.set(true)
                    try {
                        region()?.let { code -> it.result = if (api == Locale::class.java) code else code.lowercase() }
                    } finally { busy.remove() }
                }
            }
        }
        // Modify only explicit regional fields. No cookies, authentication headers, or packet capture.
        val headerClass = "com.bytedance.retrofit2.client.Header"
        safely(ctx, headerClass) {
            val ctor = Class.forName(headerClass, false, loader)
                .getDeclaredConstructor(String::class.java, String::class.java)
            Hooks.on(ctx, ctor, true, ::updateHeader)
        }
        for (method in Hooks.methods(ctx, loader, "okhttp3.Request\$Builder") {
            it.name in setOf("header", "addHeader") && it.parameterTypes.contentEquals(
                arrayOf(String::class.java, String::class.java))
        }) Hooks.on(ctx, method, true, ::updateHeader)

        for (method in Hooks.methods(ctx, loader, ClipboardManager::class.java.name) {
            it.name == "setPrimaryClip" && it.parameterTypes.contentEquals(arrayOf(ClipData::class.java))
        }) Hooks.on(ctx, method, true) { p ->
            if (!store.getBoolean("cleanLink", false)) return@on
            val clip = p.args[0] as? ClipData ?: return@on
            if (clip.itemCount != 1) return@on
            val item = clip.getItemAt(0)
            if (item.uri != null || item.intent != null || item.htmlText != null) return@on
            val text = item.text?.toString() ?: return@on
            val cleaned = LinkPolicy.clean(text)
            if (cleaned != text) p.args[0] = ClipData.newPlainText(clip.description.label, cleaned).apply {
                description.extras = clip.description.extras
            }
        }

        // Best effort, scoped to void notifications. Never fake API success or suppress whole network requests.
        val candidates = listOf(
            Triple("com.bytedance.im.core.model.Conversation", "ghostDm", setOf("sendReadReceipt", "reportRead")),
            Triple("com.bytedance.im.core.client.IMClient", "ghostDm", setOf("sendReadReceipt", "sendMessageReadReceipt")),
            Triple("com.ss.android.ugc.aweme.profile.viewmodel.ProfileViewModel", "ghostViews",
                setOf("reportProfileView", "recordProfileView")),
            Triple("com.ss.android.ugc.aweme.feed.viewmodel.FeedViewModel", "ghostViews",
                setOf("reportPostView", "recordPostView"))
        )
        val found = mutableMapOf("ghostDm" to 0, "ghostViews" to 0)
        for ((target, key, names) in candidates) {
            val matches = Hooks.methods(ctx, loader, target) { it.name in names && it.returnType == Void.TYPE }
            for (m in matches) Hooks.on(ctx, m, true) {
                if (store.getBoolean(key, false)) it.result = null
            }
            found[key] = found.getValue(key) + matches.size
        }
        Logbook.info(ctx, "Методы уведомлений · $found. Ноль означает, что перехват недоступен.")
    }
}
