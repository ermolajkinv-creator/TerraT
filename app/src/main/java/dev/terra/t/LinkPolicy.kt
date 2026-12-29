package dev.terra.t

import java.net.URI
import java.net.URLDecoder

internal object LinkPolicy {
    private val tracking = setOf(
        "_r", "_t", "share_app_id", "share_link_id", "share_item_id", "share_iid",
        "share_author_id", "share_scene", "share_source", "social_share_type", "timestamp",
        "sender_device", "sender_web_id", "sec_uid", "user_id", "is_from_webapp",
        "is_copy_url", "checksum", "tt_from", "refer", "enter_from", "source", "ug_btm"
    )

    fun clean(value: String): String {
        if (value.length > 16384 || !value.startsWith("https://", true)) return value
        val url = URI(value)
        val host = url.host?.lowercase() ?: return value
        if ((host != "tiktok.com" && !host.endsWith(".tiktok.com")) || url.rawUserInfo != null) return value
        val query = url.rawQuery ?: return value
        val kept = query.split('&').filter {
            val name = URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase()
            !name.startsWith("utm_") && name !in tracking
        }.joinToString("&")
        if (kept == query) return value
        return value.substringBefore('?') + (if (kept.isEmpty()) "" else "?$kept") +
            (url.rawFragment?.let { "#$it" } ?: "")
    }

    private val cdn = listOf("tiktok.com", "tiktokcdn.com", "tiktokv.com", "tiktokcdn-us.com",
        "tiktokcdn-eu.com", "muscdn.com", "byteoversea.com", "ibytedtos.com", "byteicdn.com")

    fun media(value: String): Boolean {
        if (value.length !in 10..16384 || !value.startsWith("https://")) return false
        val uri = URI(value)
        val host = uri.host?.lowercase() ?: return false
        return uri.rawUserInfo == null && uri.port in listOf(-1, 443) &&
            cdn.any { host == it || host.endsWith(".$it") }
    }
}
